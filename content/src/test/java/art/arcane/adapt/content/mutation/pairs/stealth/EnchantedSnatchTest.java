package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Enchanting, third ability: Enchanted Snatch pulls enchanted items from farther away. */
class EnchantedSnatchTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anEnchantedBookIsPulledFromPastItemSnatchsReach() {
    bench.ability("stealth", "enchanting", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "enchanting", AbilitySlot.THIRD, EnchantedSnatch.class)).isNotNull();
    FakeItemEntity book = PairTests.drop(bench, "enchanted_book", 1, 4D);
    book.item().setStoredEnchantment(Id.minecraft("mending"), 1);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("enchanted_book"), 1)).isTrue();
  }

  @Test
  void aPlainDropIsNotPulledFromThere() {
    bench.ability("stealth", "enchanting", AbilitySlot.THIRD, 3);
    PairTests.drop(bench, "stone", 1, 4D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(bench.player.inventory().contains(Id.minecraft("stone"), 1)).isFalse();
  }
}
