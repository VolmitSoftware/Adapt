package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstoneRecovery;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Enchanting, second ability: Lore Compost turns off-hand enchanted gear into experience. */
class LoreCompostTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("composter").with("level", "0"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void enchantedGearInTheOffHandIsTakenForExperience() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 3));
    int before = bench.player.totalExperience();

    compost();

    assertThat(bench.player.inventory().offHand().isEmpty()).isTrue();
    assertThat(bench.player.totalExperience()).isGreaterThan(before);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelPaysMoreThanTheFirst() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 4));
    int before = bench.player.totalExperience();
    compost();
    int first = bench.player.totalExperience() - before;
    bench.kit.learn("herbalism", "enchanting", AbilitySlot.SECOND, 3);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250).enchant("sharpness", 4));
    bench.advance(100);
    before = bench.player.totalExperience();

    compost();

    assertThat(bench.player.totalExperience() - before).isGreaterThan(first);
  }

  @Test
  void plainGearStaysInTheHand() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_sword", 250));

    compost();

    assertThat(bench.player.inventory().offHand().isEmpty()).isFalse();
  }

  private void learn(int level) {
    bench.ability("herbalism", "enchanting", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "enchanting", AbilitySlot.SECOND, LoreCompost.class)).isNotNull();
    bench.upgrade("herbalism", HarvestMoon.class, 3);
    HerbalismG2Tests.learn(bench, "enchanting", EnchantingGrindstoneRecovery.ID, 3);
  }

  private void compost() {
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    BlockRef composter = bench.world.blockAt(2, SignatureBench.Y, 0);
    HerbalismG2Tests.click(bench, composter);
  }
}
