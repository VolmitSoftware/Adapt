package art.arcane.adapt.util.common.io;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptConfig.SqlSettings.Mode;
import art.arcane.adapt.AdaptEnvironment;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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
 * {@code <storage>/store}; a different selection is converted, read back and compared before it is committed, then the
 * old file store is moved to {@code archive/<store>-<time>/}. A MySQL source is never touched. A MySQL target keeps
 * every row whose profile was active at least as recently as the converted copy; a row it replaces is saved to
 * {@code archive/mysql-<time>-replaced/}. Any failure leaves the source and the marker as they were, and defaults loaded
 * in place of an unreadable adapt.toml never convert anything.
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
    run(config, storage, new Network(MySqlDialect.INSTANCE, () -> MySqlDialect.INSTANCE.open(config)));
  }

  static void run(AdaptConfig config, Path storage, Network network) {
    Objects.requireNonNull(config, "config");
    Objects.requireNonNull(storage, "storage");
    Mode selected = config.getSql().getMode();
    Path marker = storage.resolve(MARKER);
    try {
      Mode current = readMarker(marker);
      if (current == null) {
        current = Mode.JSON;
      }
      if (current != selected) {
        convert(config, storage, network, current, selected);
      }
      writeMarker(marker, selected);
    } catch (IOException | SQLException | RuntimeException failure) {
      throw new IllegalStateException("Player data was not converted to " + selected + "; the "
          + "previous store is unchanged and Adapt will not start: " + failure.getMessage(), failure);
    }
  }

  private static void convert(AdaptConfig config, Path storage, Network network, Mode from, Mode to)
      throws IOException, SQLException {
    Store source = store(config, storage, network, from);
    if (!source.present()) {
      return;
    }
    if (config.isFallback()) {
      throw new IOException("adapt.toml could not be read, so these are default settings and the " + source.name()
          + " store was not converted; fix adapt.toml and restart");
    }
    refusePending(storage.resolve(PLAYERS));
    Store target = store(config, storage, network, to);
    String stamp = LocalDateTime.now().format(STAMP);
    Path archive = storage.resolve(ARCHIVE);
    Map<UUID, String> profiles = source.read();
    Path replaced = archive.resolve(target.name() + "-" + stamp + "-replaced");
    boolean created = false;
    Outcome outcome;
    try {
      if (target.present() && target.archivable()) {
        target.archive(replaced);
      }
      created = target.archivable();
      outcome = target.write(profiles, replaced);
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
    int converted = profiles.size() - outcome.kept().size();
    if (!outcome.kept().isEmpty()) {
      AdaptEnvironment.warn("Kept the " + target.name() + " profile of " + outcome.kept().size() + " players because it "
          + "is not older than the " + source.name() + " copy: " + outcome.kept());
    }
    if (outcome.replaced() > 0) {
      AdaptEnvironment.warn("Replaced " + outcome.replaced() + " older " + target.name() + " profiles; the replaced rows "
          + "are in " + ARCHIVE + "/" + replaced.getFileName());
    }
    if (source.archivable()) {
      source.archive(archive.resolve(source.name() + "-" + stamp));
      AdaptEnvironment.info("Converted " + converted + " player profiles from " + source.name() + " to "
          + target.name() + "; archived the " + source.name() + " store in " + ARCHIVE + "/"
          + source.name() + "-" + stamp);
    } else {
      AdaptEnvironment.info("Converted " + converted + " player profiles from " + source.name() + " to "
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

  /** Records {@code mode} as the store in use unless {@code storage} already names one. */
  public static void recordStore(Path storage, Mode mode) throws IOException {
    Path marker = storage.resolve(MARKER);
    if (readMarker(marker) == null) {
      writeMarker(marker, mode);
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

  private static Store store(AdaptConfig config, Path storage, Network network, Mode mode) {
    return switch (mode) {
      case JSON -> new JsonStore(storage.resolve(PLAYERS));
      case SQLITE -> {
        Path file = SqliteDialect.databaseFile(storage, config.getSql().getFile());
        AdaptConfig.SqlSettings.JournalMode journal = config.getSql().getJournalMode();
        yield new SqlStore(mode, SqliteDialect.INSTANCE, () -> SqliteDialect.open(file, journal), file);
      }
      case MYSQL -> new SqlStore(mode, network.dialect(), network.opener(), null);
    };
  }

  /** The shared database a MYSQL selection reads and writes. */
  record Network(SqlDialect dialect, Opener opener) {
  }

  interface Opener {
    Connection open() throws SQLException;
  }

  private interface Store {
    String name();

    boolean present() throws IOException;

    /** Whether the store is local files that can be moved into the archive. */
    boolean archivable();

    Map<UUID, String> read() throws IOException, SQLException;

    /**
     * Writes {@code profiles} and reads every written one back before keeping it. A profile already present with a
     * different value is replaced only when the new copy is more recent; the old one is saved in {@code replaced}.
     */
    Outcome write(Map<UUID, String> profiles, Path replaced) throws IOException, SQLException;

    void archive(Path into) throws IOException;

    /** Removes what a failed conversion wrote into a store this run created. */
    void discard() throws IOException;
  }

  private record Outcome(List<UUID> kept, int replaced) {
  }

  /** When a profile was last in use: its newest login or logout time, or the minimum when unreadable. */
  private static long lastActive(String profile) {
    try {
      JsonObject root = JsonParser.parseString(profile).getAsJsonObject();
      return Math.max(time(root, "lastLogin"), time(root, "lastLogout"));
    } catch (RuntimeException unreadable) {
      return Long.MIN_VALUE;
    }
  }

  private static long time(JsonObject root, String key) {
    JsonElement value = root.get(key);
    return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()
        ? value.getAsLong() : Long.MIN_VALUE;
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
    public Outcome write(Map<UUID, String> profiles, Path replaced) throws IOException {
      Files.createDirectories(folder);
      for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
        Files.writeString(folder.resolve(profile.getKey() + JSON_SUFFIX), profile.getValue(), StandardCharsets.UTF_8);
      }
      for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
        Path file = folder.resolve(profile.getKey() + JSON_SUFFIX);
        if (!profile.getValue().equals(Files.readString(file, StandardCharsets.UTF_8))) {
          throw new IOException("Profile " + profile.getKey() + " did not read back from " + name());
        }
      }
      return new Outcome(List.of(), 0);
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

  private record SqlStore(Mode mode, SqlDialect dialect, Opener opener, Path file) implements Store {
    private static final String READ = "SELECT UUID, DATA FROM " + SqlDialect.TABLE_NAME;
    private static final String SELECT_ONE = "SELECT DATA FROM " + SqlDialect.TABLE_NAME + " WHERE UUID=?";
    private static final String INSERT = "INSERT INTO " + SqlDialect.TABLE_NAME + " (UUID, DATA) VALUES(?, ?)";
    private static final String UPDATE = "UPDATE " + SqlDialect.TABLE_NAME + " SET DATA=? WHERE UUID=?";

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
    public Outcome write(Map<UUID, String> profiles, Path replaced) throws IOException, SQLException {
      try (Connection connection = open()) {
        connection.setAutoCommit(false);
        try (PreparedStatement select = connection.prepareStatement(SELECT_ONE + dialect.lockClause());
             PreparedStatement insert = connection.prepareStatement(INSERT);
             PreparedStatement update = connection.prepareStatement(UPDATE);
             PreparedStatement fence = connection.prepareStatement(dialect.ensureFence())) {
          List<UUID> kept = new ArrayList<>();
          List<UUID> written = new ArrayList<>();
          int replacedRows = 0;
          for (Map.Entry<UUID, String> profile : profiles.entrySet()) {
            String id = profile.getKey().toString();
            String existing = data(select, id);
            if (existing == null) {
              insert.setString(1, id);
              insert.setString(2, profile.getValue());
              insert.addBatch();
              written.add(profile.getKey());
            } else if (!existing.equals(profile.getValue())) {
              if (lastActive(profile.getValue()) <= lastActive(existing)) {
                kept.add(profile.getKey());
                continue;
              }
              Files.createDirectories(replaced);
              Files.writeString(replaced.resolve(id + JSON_SUFFIX), existing, StandardCharsets.UTF_8);
              update.setString(1, profile.getValue());
              update.setString(2, id);
              update.addBatch();
              written.add(profile.getKey());
              replacedRows++;
            }
            fence.setString(1, id);
            fence.addBatch();
          }
          insert.executeBatch();
          update.executeBatch();
          fence.executeBatch();
          for (UUID id : written) {
            if (!profiles.get(id).equals(data(select, id.toString()))) {
              throw new IOException("Profile " + id + " did not read back from " + name());
            }
          }
          connection.commit();
          return new Outcome(List.copyOf(kept), replacedRows);
        } catch (IOException | SQLException | RuntimeException failure) {
          connection.rollback();
          throw failure;
        }
      }
    }

    private static String data(PreparedStatement select, String id) throws SQLException {
      select.setString(1, id);
      try (ResultSet row = select.executeQuery()) {
        return row.next() ? row.getString("DATA") : null;
      }
    }

    private Connection open() throws SQLException {
      Connection connection = opener.open();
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
