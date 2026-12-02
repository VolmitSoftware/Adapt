package art.arcane.adapt.content.item;

import art.arcane.adapt.api.text.TextFormat;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ModeLinesTest {
  @Test
  void listsEveryModeAndLightsOnlyTheCurrentOne() {
    List<String> lore = new ArrayList<>();
    ModeLines.add(lore, List.of("Container mode: 27 slots", "Bundle mode: 27 stacks"), 1);

    assertThat(lore).containsExactly(
        TextFormat.DARK_GRAY + ModeLines.BULLET + "Container mode: 27 slots",
        TextFormat.GOLD + ModeLines.BULLET + TextFormat.WHITE + "Bundle mode: 27 stacks");
  }
}
