package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import art.arcane.adapt.AdaptEnvironment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Moves every player profile into the store sql.mode selects before any player loads. The store last used is kept in
 * {@code <storage>/store}; a different selection is converted, read back and compared, then the old file store is
 * moved to {@code archive/<store>-<time>/}. A MySQL source is never touched. Any failure leaves the source and the
 * marker as they were.
 */
public final class StorageMigration {
  static final String MARKER = "store";
  static final String PLAYERS = "players";
  static final String ARCHIVE = "archive";
  private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT);
  private static final String JSON_SUFFIX = ".json";
  private static final String PENDING_MARK = ".pending-";
  private static final String[] SQLITE_SIDE_FILES = {"-wal", "-shm", "-journal"};

  private StorageMigration() {
  }

  /** Converts into the configured store when needed; throws when the server must not start. */
  public static void run(AdaptConfig config, Path storage) {
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(storage, "storage");
    Mode selected = config.getSql().getMode();
    Path marker = storage.resolve(MARKER);
    try {
      Mode current = readMarker(marker);
      if (current == null) {
        Mode legacy = AdaptConfig.SqlSettings.legacyMode();
        current = legacy == null ? Mode.JSON : legacy;
      }
      if (current != selected) {
        convert(config, storage, current, selected);
      }
      writeMarker(marker, selected);
    } catch (IOException | SQLException | RuntimeException failure) {
      throw new IllegalStateException("Player data was not converted to " + selected + "; the "
          + "previous store is unchanged and Adapt will not start: " + failure.getMessage(), failure);
    }
  }

  private static void convert(AdaptConfig config, Path storage, Mode from, Mode to) throws IOException, SQLException {
    Store source = store(config, storage, from);
    if (!source.present()) {
      return;
    }
    refusePending(storage.resolve(PLAYERS));
    Store target = store(config, storage, to);
    String stamp = LocalDateTime.now().format(STAMP);
    Path archive = storage.resolve(ARCHIVE);
    Map<UUID, String> profiles = source.read();
    boolean created = false;
    try {
      if (target.present() && target.archivable()) {
        target.archive(archive.resolve(target.name() + "-" + stamp + "-replaced"));
      }
      created = target.archivable();
      target.write(profiles);
      Map<UUID, String> written = target.read();
      for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
        if (!profile.getValue().equals(written.get(profile.getKey()))) {
          throw new IOException("Profile " + profile.getKey() + " did not read back from " + target.name());
        }
      }
    } catch (IOException | SQLException | RuntimeException failure) {
      if (created) {
        try {
          target.discard();
        } catch (IOException | RuntimeException cleanup) {
          failure.addSuppressed(cleanup);
        }
      }
      throw failure;
    }
    if (source.archivable()) {
      source.archive(archive.resolve(source.name() + "-" + stamp));
      AdaptEnvironment.info("Converted " + profiles.size() + " player profiles from " + source.name() + " to "
          + target.name() + "; archived the " + source.name() + " store in " + ARCHIVE + "/"
          + source.name() + "-" + stamp);
    } else {
      AdaptEnvironment.info("Converted " + profiles.size() + " player profiles from " + source.name() + " to "
          + target.name() + "; the " + source.name() + " tables were left in place");
    }
  }

  /**
   * Moves runtime data left in {@code legacy} into {@code storage}, entry by entry. An entry already present in
   * {@code storage} stays where it is and is reported; {@code legacy} is removed once empty.
   */
  public static void relocate(Path legacy, Path storage) throws IOException {
    if (!Files.isDirectory(legacy) || legacy.toAbsolutePath().normalize().equals(storage.toAbsolutePath().normalize())) {
      return;
    }
    Files.createDirectories(storage);
    int moved = 0;
    List<String> kept = new ArrayList<>();
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(legacy)) {
      for (Path entry : entries) {
        Path target = storage.resolve(entry.getFileName().toString());
        if (Files.exists(target)) {
          kept.add(entry.getFileName().toString());
          continue;
        }
        Files.move(entry, target);
        moved++;
      }
    }
    if (kept.isEmpty()) {
      Files.delete(legacy);
    }
    if (moved > 0 || !kept.isEmpty()) {
      AdaptEnvironment.info("Moved " + moved + " data entries from " + legacy + " to " + storage
          + (kept.isEmpty() ? "" : "; left " + String.join(", ", kept) + " in place because " + storage
          + " already has them"));
    }
  }

  /** A pending delete or SQL recovery file belongs to the old store; it must be resolved before converting. */
  private static void refusePending(Path players) throws IOException {
    if (!Files.isDirectory(players)) {
      return;
    }
    List<String> pending = new ArrayList<>();
    try (DirectoryStream<Path> files = Files.newDirectoryStream(players)) {
      for (Path file : files) {
        if (file.getFileName().toString().contains(PENDING_MARK)) {
          pending.add(file.getFileName().toString());
        }
      }
    }
    if (!pending.isEmpty()) {
      throw new IOException("unresolved pending files in " + players + ": " + String.join(", ", pending));
    }
  }

  static Mode readMarker(Path marker) throws IOException {
    if (!Files.isRegularFile(marker)) {
      return null;
    }
    String text = Files.readString(marker, StandardCharsets.UTF_8).trim();
    try {
      return Mode.valueOf(text.toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException unknown) {
      throw new IOException("unknown store '" + text + "' in " + marker);
    }
  }

  private static void writeMarker(Path marker, Mode mode) throws IOException {
    if (mode == readMarker(marker)) {
      return;
    }
    Files.createDirectories(marker.getParent());
    Path temporary = marker.resolveSibling(MARKER + ".tmp");
    Files.writeString(temporary, mode.name() + "\n", StandardCharsets.UTF_8);
    Files.move(temporary, marker, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
  }

  private static Store store(AdaptConfig config, Path storage, Mode mode) {
    return switch (mode) {
      case JSON -> new JsonStore(storage.resolve(PLAYERS));
      case SQLITE -> new SqlStore(config, mode,
          SqliteDialect.databaseFile(storage, config.getSql().getFile()));
      case MYSQL -> new SqlStore(config, mode, null);
    };
  }

  private interface Store {
    String name();

    boolean present() throws IOException;

    /** Whether the store is local files that can be moved into the archive. */
    boolean archivable();

    Map<UUID, String> read() throws IOException, SQLException;

    void write(Map<UUID, String> profiles) throws IOException, SQLException;

    void archive(Path into) throws IOException;

    /** Removes what a failed conversion wrote into a store this run created. */
    void discard() throws IOException;
  }

  private record JsonStore(Path folder) implements Store {
    @Override
    public String name() {
      return "json";
    }

    @Override
    public boolean present() throws IOException {
      if (!Files.isDirectory(folder)) {
        return false;
      }
      try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
        return files.iterator().hasNext();
      }
    }

    @Override
    public boolean archivable() {
      return true;
    }

    @Override
    public Map<UUID, String> read() throws IOException {
      Map<UUID, String> profiles = new TreeMap<>();
      if (!Files.isDirectory(folder)) {
        return profiles;
      }
      try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*" + JSON_SUFFIX)) {
        for (Path file : files) {
          String name = file.getFileName().toString();
          UUID id = parse(name.substring(0, name.length() - JSON_SUFFIX.length()));
          if (id != null && Files.isRegularFile(file)) {
            profiles.put(id, Files.readString(file, StandardCharsets.UTF_8));
          }
        }
      }
      return profiles;
    }

    @Override
    public void write(Map<UUID, String> profiles) throws IOException {
      Files.createDirectories(folder);
      for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
        Files.writeString(folder.resolve(profile.getKey() + JSON_SUFFIX), profile.getValue(), StandardCharsets.UTF_8);
      }
    }

    @Override
    public void archive(Path into) throws IOException {
      Files.createDirectories(into);
      Files.move(folder, into.resolve(PLAYERS));
    }

    @Override
    public void discard() throws IOException {
      deleteTree(folder);
    }

    private static UUID parse(String text) {
      try {
        return UUID.fromString(text);
      } catch (IllegalArgumentException notAProfile) {
        return null;
      }
    }
  }

  private record SqlStore(AdaptConfig config, Mode mode, Path file) implements Store {
    private static final String READ = "SELECT UUID, DATA FROM " + SqlDialect.TABLE_NAME;

    @Override
    public String name() {
      return mode.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean present() {
      return file == null || Files.isRegularFile(file);
    }

    @Override
    public boolean archivable() {
      return file != null;
    }

    @Override
    public Map<UUID, String> read() throws SQLException {
      Map<UUID, String> profiles = new TreeMap<>();
      try (Connection connection = open(); Statement statement = connection.createStatement();
           ResultSet rows = statement.executeQuery(READ)) {
        while (rows.next()) {
          profiles.put(UUID.fromString(rows.getString("UUID").trim()), rows.getString("DATA"));
        }
      }
      return profiles;
    }

    @Override
    public void write(Map<UUID, String> profiles) throws SQLException {
      SqlDialect dialect = SqlDialect.of(mode);
      try (Connection connection = open()) {
        connection.setAutoCommit(false);
        try (PreparedStatement upsert = connection.prepareStatement(dialect.upsertData());
             PreparedStatement fence = connection.prepareStatement(dialect.ensureFence())) {
          for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
            String id = profile.getKey().toString();
            upsert.setString(1, id);
            upsert.setString(2, profile.getValue());
            upsert.setString(3, profile.getValue());
            upsert.addBatch();
            fence.setString(1, id);
            fence.addBatch();
          }
          upsert.executeBatch();
          fence.executeBatch();
          connection.commit();
        } catch (SQLException failure) {
          connection.rollback();
          throw failure;
        }
      }
    }

    private Connection open() throws SQLException {
      SqlDialect dialect = SqlDialect.of(mode);
      Connection connection = file == null
          ? dialect.open(config)
          : SqliteDialect.open(file, config.getSql().getJournalMode());
      try (Statement statement = connection.createStatement()) {
        statement.executeUpdate(dialect.createDataTable());
        statement.executeUpdate(dialect.createFenceTable());
        dialect.verifyTables(statement);
        return connection;
      } catch (SQLException failure) {
        connection.close();
        throw failure;
      }
    }

    @Override
    public void archive(Path into) throws IOException {
      Files.createDirectories(into);
      for (Path part : parts()) {
        if (Files.exists(part)) {
          Files.move(part, into.resolve(part.getFileName()));
        }
      }
    }

    @Override
    public void discard() throws IOException {
      for (Path part : parts()) {
        Files.deleteIfExists(part);
      }
    }

    private List<Path> parts() {
      List<Path> parts = new ArrayList<>();
      parts.add(file);
      for (String suffix : SQLITE_SIDE_FILES) {
        parts.add(file.resolveSibling(file.getFileName() + suffix));
      }
      return parts;
    }
  }

  private static void deleteTree(Path root) throws IOException {
    if (!Files.exists(root)) {
      return;
    }
    if (Files.isDirectory(root)) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(root)) {
        for (Path child : children) {
          deleteTree(child);
        }
      }
    }
    Files.delete(root);
  }
}
