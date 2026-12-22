package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.data.Json;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;

/**
 * Echo Mason's recording: the player's hand placements in order, each relative to the first, with its state and when
 * it was placed, and which way the player faced when the recording began. Saved as one line per placement.
 */
final class MasonRecording {
  static final int MAX_BYTES = 2_048 * 112;
  private static final String HEADER = "echo-mason";

  private final int yawQuarter;
  private final long startedAt;
  private final List<Entry> entries = new ArrayList<>();
  private @Nullable UUID world;
  private int originX;
  private int originY;
  private int originZ;

  /** One placement: offset from the first block, milliseconds after the start, and the placed state. */
  record Entry(int dx, int dy, int dz, long millis, String state) {
  }

  private MasonRecording(int yawQuarter, long startedAt) {
    this.yawQuarter = yawQuarter;
    this.startedAt = startedAt;
  }

  static MasonRecording start(PlayerRef player, long now) {
    return new MasonRecording(Math.floorMod(Math.round(player.location().yaw() / 90F), 4), now);
  }

  int yawQuarter() {
    return yawQuarter;
  }

  int size() {
    return entries.size();
  }

  boolean isEmpty() {
    return entries.isEmpty();
  }

  /** Appends the placement; false at the cap or in another world than the first block. */
  boolean add(BlockRef block, long now, int cap) {
    if (entries.size() >= cap) {
      return false;
    }
    if (world == null) {
      world = block.world().uid();
      originX = block.x();
      originY = block.y();
      originZ = block.z();
    } else if (!world.equals(block.world().uid())) {
      return false;
    }
    entries.add(new Entry(block.x() - originX, block.y() - originY, block.z() - originZ, Math.max(0L, now - startedAt),
        encode(block.state())));
    return true;
  }

  /** The state as {@code type[name=value,...]}, read back by the pattern palette. */
  private static String encode(BlockStateRef state) {
    StringBuilder text = new StringBuilder(state.type().toString());
    Map<String, String> properties = state.properties();
    if (properties != null && !properties.isEmpty()) {
      StringJoiner joined = new StringJoiner(",", "[", "]");
      for (Map.Entry<String, String> property : properties.entrySet()) {
        joined.add(property.getKey() + "=" + property.getValue());
      }
      text.append(joined);
    }
    return text.toString();
  }

  long durationMillis() {
    return entries.isEmpty() ? 0L : entries.getLast().millis() - entries.getFirst().millis();
  }

  List<String> encode() {
    List<String> lines = new ArrayList<>(entries.size() + 1);
    lines.add(HEADER + ";" + yawQuarter);
    for (Entry entry : entries) {
      lines.add(entry.dx() + ";" + entry.dy() + ";" + entry.dz() + ";" + entry.millis() + ";" + entry.state());
    }
    return lines;
  }

  static @Nullable MasonRecording decode(@Nullable List<String> lines) {
    if (lines == null || lines.isEmpty() || !lines.getFirst().startsWith(HEADER + ";")) {
      return null;
    }
    try {
      MasonRecording recording = new MasonRecording(Integer.parseInt(lines.getFirst().substring(HEADER.length() + 1)), 0L);
      for (int index = 1; index < lines.size(); index++) {
        String[] parts = lines.get(index).split(";", 5);
        if (parts.length != 5) {
          return null;
        }
        recording.entries.add(new Entry(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]),
            Long.parseLong(parts[3]), parts[4]));
      }
      return recording;
    } catch (NumberFormatException unreadable) {
      return null;
    }
  }

  /** The last placement at each offset, in the order they were made. */
  private List<Entry> latest() {
    Map<String, Entry> byCell = new LinkedHashMap<>();
    for (Entry entry : entries) {
      String key = entry.dx() + "," + entry.dy() + "," + entry.dz();
      byCell.remove(key);
      byCell.put(key, entry);
    }
    return new ArrayList<>(byCell.values());
  }

  /** The recording as a Mason's Template pattern, so it turns and mirrors as a template does; null when empty. */
  @Nullable ArchitectPattern pattern() {
    List<Entry> cells = latest();
    if (cells.isEmpty()) {
      return null;
    }
    int minX = cells.stream().mapToInt(Entry::dx).min().orElse(0);
    int minY = cells.stream().mapToInt(Entry::dy).min().orElse(0);
    int minZ = cells.stream().mapToInt(Entry::dz).min().orElse(0);
    int width = cells.stream().mapToInt(Entry::dx).max().orElse(0) - minX + 1;
    int height = cells.stream().mapToInt(Entry::dy).max().orElse(0) - minY + 1;
    int depth = cells.stream().mapToInt(Entry::dz).max().orElse(0) - minZ + 1;
    List<Map<String, Object>> palette = new ArrayList<>();
    Map<String, Integer> paletteIndex = new LinkedHashMap<>();
    int[] grid = new int[width * height * depth];
    for (Entry entry : cells) {
      Integer index = paletteIndex.get(entry.state());
      if (index == null) {
        palette.add(paletteEntry(entry.state()));
        index = palette.size();
        paletteIndex.put(entry.state(), index);
      }
      grid[(((entry.dy() - minY) * depth) + (entry.dz() - minZ)) * width + (entry.dx() - minX)] = index;
    }
    List<Integer> flat = new ArrayList<>(grid.length);
    for (int cell : grid) {
      flat.add(cell);
    }
    Map<String, Object> json = new LinkedHashMap<>();
    json.put("width", width);
    json.put("height", height);
    json.put("depth", depth);
    json.put("palette", palette);
    json.put("cells", flat);
    ArchitectPattern pattern = Json.read(Json.write(json), ArchitectPattern.class);
    return pattern == null || !pattern.isValid() ? null : pattern;
  }

  /**
   * The pattern's placements at {@code anchor}, turned and mirrored, put back into the order they were recorded. The
   * pattern lays its cells bottom layer first; each cell's place in the recording sorts them back.
   */
  List<ArchitectPattern.Placement> ordered(ArchitectPattern pattern, BlockRef anchor, int turns, boolean mirror) {
    List<ArchitectPattern.Placement> placements = pattern.placements(anchor, turns, mirror);
    List<Entry> cells = latest();
    if (placements.size() != cells.size()) {
      return placements;
    }
    int minX = cells.stream().mapToInt(Entry::dx).min().orElse(0);
    int minY = cells.stream().mapToInt(Entry::dy).min().orElse(0);
    int minZ = cells.stream().mapToInt(Entry::dz).min().orElse(0);
    List<Entry> layered = new ArrayList<>(cells);
    layered.sort(Comparator.comparingInt((Entry entry) -> entry.dy() - minY).thenComparingInt((Entry entry) -> entry.dz() - minZ)
        .thenComparingInt((Entry entry) -> entry.dx() - minX));
    Map<Entry, Integer> rank = new LinkedHashMap<>();
    for (int index = 0; index < cells.size(); index++) {
      rank.put(cells.get(index), index);
    }
    ArchitectPattern.Placement[] ordered = new ArchitectPattern.Placement[placements.size()];
    for (int index = 0; index < layered.size(); index++) {
      ordered[rank.get(layered.get(index))] = placements.get(index);
    }
    return List.of(ordered);
  }

  private static Map<String, Object> paletteEntry(String state) {
    int open = state.indexOf('[');
    Map<String, Object> entry = new LinkedHashMap<>();
    entry.put("type", open < 0 ? state : state.substring(0, open));
    entry.put("living", true);
    Map<String, String> properties = new LinkedHashMap<>();
    if (open >= 0 && state.endsWith("]") && state.length() > open + 2) {
      for (String property : state.substring(open + 1, state.length() - 1).split(",")) {
        int equals = property.indexOf('=');
        if (equals > 0) {
          properties.put(property.substring(0, equals), property.substring(equals + 1));
        }
      }
    }
    entry.put("properties", properties);
    return entry;
  }
}
