package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Enchanting, second ability: Lapis Hone pays the ritual in lapis. */
class LapisHoneTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillEnchanting.class);
    swords.bench.player.setLevel(10);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void lapisPaysForTheRitualInsteadOfLevels() {
    swords.ability("enchanting", AbilitySlot.SECOND, 1);
    swords.bench.handler("swords", "enchanting", AbilitySlot.SECOND, LapisHone.class);
    SwordsWhetstoneRitual ritual = swords.ritual(1);
    swords.bench.player.setLevel(0);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("lapis_lazuli"), 6));

    swords.grind();

    assertThat(ritual.sharpened(swords.bench.player)).isTrue();
    assertThat(swords.bench.count(Id.minecraft("lapis_lazuli"))).isZero();
  }

  @Test
  void theTopLevelCostsOneLapisPerLevel() {
    swords.ability("enchanting", AbilitySlot.SECOND, 3);
    swords.ritual(1);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("lapis_lazuli"), 6));

    swords.grind();

    assertThat(swords.bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(4);
    assertThat(swords.bench.player.level()).isEqualTo(10);
  }

  @Test
  void tooLittleLapisLeavesTheRitualToLevels() {
    swords.ability("enchanting", AbilitySlot.SECOND, 1);
    swords.ritual(1);
    swords.bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("lapis_lazuli"), 2));

    swords.grind();

    assertThat(swords.bench.count(Id.minecraft("lapis_lazuli"))).isEqualTo(2);
    assertThat(swords.bench.player.level()).isEqualTo(8);
  }
}
