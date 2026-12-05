package art.arcane.adapt.client.view;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StatChangeTest {
  @Test
  void aNumberThatMovedShowsBeforeAndAfterInItsLine() {
    assertThat(StatChange.between(List.of("§a+ 4 §7x Speed on hit"), List.of("§a+ 5 §7x Speed on hit")))
        .containsExactly("§a+ 4 » 5§7x Speed on hit");
  }

  @Test
  void aLineThatReadsTheSameIsLeftOut() {
    assertThat(StatChange.between(List.of("§7Hits make you faster", "§a+ 20% §7Damage"),
        List.of("§7Hits make you faster", "§a+ 25% §7Damage"))).containsExactly("§a+ 20 » 25% §7Damage");
  }

  @Test
  void aLineTheLowerLevelLacksIsShownWhole() {
    assertThat(StatChange.between(List.of("§a+ 1 §7Jump"), List.of("§a+ 1 §7Jump", "§7Falls never hurt")))
        .containsExactly("§7Falls never hurt");
  }

  @Test
  void colourCodesAreNotNumbers() {
    assertThat(StatChange.between(List.of("§55 §7blocks"), List.of("§56 §7blocks"))).containsExactly("§55 » 6 §7blocks");
  }

  @Test
  void onlyTheNumbersThatMovedChange() {
    assertThat(StatChange.between(List.of("§72.5s every 10 hits"), List.of("§73s every 10 hits")))
        .containsExactly("§72.5 » 3s every 10 hits");
  }

  @Test
  void theLeadingBulletGoes() {
    assertThat(StatChange.between(List.of("§7* 4 §7x Hunger duration"), List.of("§7* 5 §7x Hunger duration")))
        .containsExactly("§74 » 5§7x Hunger duration");
  }

  @Test
  void twoLinesOfOneShapePairInOrder() {
    assertThat(StatChange.between(List.of("§7* 4 x A", "§7* 4 x B"), List.of("§7* 5 x A", "§7* 4 x B")))
        .containsExactly("§74 » 5x A");
  }

  @Test
  void aLoneTimesSignClosesUpToItsCount() {
    assertThat(StatChange.between(List.of("§7* 4 x Hunger duration", "§7Max x 2"), List.of("§7* 5 x Hunger duration", "§7Max x 3")))
        .containsExactly("§74 » 5x Hunger duration", "§7Max x 2 » 3");
  }
}
