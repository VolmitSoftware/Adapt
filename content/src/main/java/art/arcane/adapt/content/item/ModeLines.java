package art.arcane.adapt.content.item;

import art.arcane.adapt.api.text.TextFormat;

import java.util.List;

/** The tooltip lines of an item that switches between modes: every mode listed, the current one lit. */
final class ModeLines {
  static final String BULLET = "• ";

  private ModeLines() {
  }

  static void add(List<String> lore, List<String> modes, int current) {
    for (int index = 0; index < modes.size(); index++) {
      lore.add(index == current
          ? TextFormat.GOLD + BULLET + TextFormat.WHITE + modes.get(index)
          : TextFormat.DARK_GRAY + BULLET + modes.get(index));
    }
  }
}
