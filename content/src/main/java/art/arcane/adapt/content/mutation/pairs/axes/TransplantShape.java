package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * One tree Transplant remembers: its logs and leaves as offsets from the lowest log, the way the player faced when it
 * was felled (quarter turns from south), and the leaves of each type banked from its own canopy. Stored as one line:
 * {@code facing;felledAt;bank;palette;cells}, with the block states in a palette so a 464-block tree stays small.
 */
record TransplantShape(int facing, long felledAt, Map<Id, Integer> bank, List<Cell> cells) {
  private static final String NONE = "-";

  record Cell(int dx, int dy, int dz, BlockStateRef state) {
    boolean leaf() {
      return ItemKinds.isLeaves(state.type());
    }
  }

  TransplantShape withBank(Map<Id, Integer> banked) {
    return new TransplantShape(facing, felledAt, Map.copyOf(banked), cells);
  }

  int banked(Id leaves) {
    return bank.getOrDefault(leaves, 0);
  }

  int height() {
    int top = 0;
    for (Cell cell : cells) {
      top = Math.max(top, cell.dy());
    }
    return top + 1;
  }

  /** The top of the trunk: the highest log straight above the base. */
  int trunk() {
    int top = 0;
    for (Cell cell : cells) {
      if (!cell.leaf() && cell.dx() == 0 && cell.dz() == 0) {
        top = Math.max(top, cell.dy());
      }
    }
    return top + 1;
  }

  /** The widest horizontal reach of any cell from the trunk. */
  double crown() {
    double widest = 0D;
    for (Cell cell : cells) {
      widest = Math.max(widest, Math.sqrt((double) cell.dx() * cell.dx() + (double) cell.dz() * cell.dz()));
    }
    return widest;
  }

  @Nullable Id logType() {
    for (Cell cell : cells) {
      if (!cell.leaf()) {
        return cell.state().type();
      }
    }
    return null;
  }

  @Nullable Id leafType() {
    for (Cell cell : cells) {
      if (cell.leaf()) {
        return cell.state().type();
      }
    }
    return null;
  }

  String encode() {
    Map<String, Integer> palette = new LinkedHashMap<>();
    StringBuilder body = new StringBuilder();
    for (Cell cell : cells) {
      int index = palette.computeIfAbsent(state(cell.state()), (String ignored) -> palette.size());
      if (!body.isEmpty()) {
        body.append(' ');
      }
      body.append(cell.dx()).append(',').append(cell.dy()).append(',').append(cell.dz()).append(',').append(index);
    }
    StringBuilder banked = new StringBuilder();
    for (Map.Entry<Id, Integer> entry : bank.entrySet()) {
      if (entry.getValue() <= 0) {
        continue;
      }
      if (!banked.isEmpty()) {
        banked.append(',');
      }
      banked.append(entry.getKey()).append('=').append(entry.getValue());
    }
    return facing + ";" + felledAt + ";" + (banked.isEmpty() ? NONE : banked) + ";" + String.join("|", palette.keySet())
        + ";" + body;
  }

  static @Nullable TransplantShape decode(String line) {
    String[] parts = line.split(";", -1);
    if (parts.length != 5) {
      return null;
    }
    try {
      int facing = Integer.parseInt(parts[0]);
      long felledAt = Long.parseLong(parts[1]);
      Map<Id, Integer> bank = new LinkedHashMap<>();
      if (!NONE.equals(parts[2])) {
        for (String entry : parts[2].split(",")) {
          int equals = entry.lastIndexOf('=');
          Id type = equals > 0 ? Id.tryParse(entry.substring(0, equals)) : null;
          if (type != null) {
            bank.put(type, Integer.parseInt(entry.substring(equals + 1)));
          }
        }
      }
      String[] names = parts[3].split("\\|");
      BlockStateRef[] palette = new BlockStateRef[names.length];
      for (int i = 0; i < names.length; i++) {
        palette[i] = parse(names[i]);
      }
      List<Cell> cells = new ArrayList<>();
      for (String entry : parts[4].split(" ")) {
        String[] at = entry.split(",");
        if (at.length != 4) {
          continue;
        }
        int index = Integer.parseInt(at[3]);
        if (index >= 0 && index < palette.length && palette[index] != null) {
          cells.add(new Cell(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]), palette[index]));
        }
      }
      return cells.isEmpty() ? null : new TransplantShape(facing, felledAt, Map.copyOf(bank), List.copyOf(cells));
    } catch (NumberFormatException malformed) {
      return null;
    }
  }

  private static String state(BlockStateRef state) {
    Map<String, String> properties = new TreeMap<>(state.properties());
    if (properties.isEmpty()) {
      return state.type().toString();
    }
    StringBuilder text = new StringBuilder(state.type().toString()).append('[');
    boolean first = true;
    for (Map.Entry<String, String> property : properties.entrySet()) {
      if (!first) {
        text.append(',');
      }
      text.append(property.getKey()).append('=').append(property.getValue());
      first = false;
    }
    return text.append(']').toString();
  }

  private static @Nullable BlockStateRef parse(String text) {
    int open = text.indexOf('[');
    Id type = Id.tryParse(open < 0 ? text : text.substring(0, open));
    BlockStateRef state = type == null ? null : AdaptApi.platform().host().items().blockState(type);
    if (state == null || open < 0 || !text.endsWith("]")) {
      return state;
    }
    for (String property : text.substring(open + 1, text.length() - 1).split(",")) {
      int equals = property.indexOf('=');
      if (equals <= 0) {
        continue;
      }
      try {
        state = state.with(property.substring(0, equals), property.substring(equals + 1));
      } catch (IllegalArgumentException unknown) {
        AdaptApi.log().verbose("Transplant skipped an unknown block property " + property);
      }
    }
    return state;
  }
}
