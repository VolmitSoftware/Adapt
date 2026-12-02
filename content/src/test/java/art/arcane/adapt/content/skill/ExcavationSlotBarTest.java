package art.arcane.adapt.content.skill;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExcavationSlotBarTest {
  @Test
  void theBarShowsUsedBaseAndExtraRoom() {
    List<String> lines = ExcavationDeclarations.slotBar(new int[] {4, 3, 2});

    assertThat(lines).containsExactly("<dark_gray>[<green>■<green>■<green>■<gold>■<yellow>□<dark_gray>]");
  }

  @Test
  void aShortValueDrawsNothing() {
    assertThat(ExcavationDeclarations.slotBar(new int[] {1})).isEmpty();
  }
}
