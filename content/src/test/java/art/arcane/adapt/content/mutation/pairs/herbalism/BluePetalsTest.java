package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Enchanting, third ability: Blue Petals drops lapis from flowers. */
class BluePetalsTest {
  private static final Id LAPIS = Id.minecraft("lapis_lazuli");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFlowerBrokenWithHerbalistsLuckDropsLapis() {
    BluePetals petals = learn(1);
    petals.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    breakFlower("poppy");

    assertThat(bench.count(LAPIS)).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void cornflowersRollTwiceTheChance() {
    BluePetals petals = learn(1);
    petals.getConfig().chanceByLevel = new double[]{0.5D, 0.5D, 0.5D};

    for (int i = 0; i < 20; i++) {
      breakFlower("cornflower");
    }

    assertThat(bench.count(LAPIS)).isEqualTo(20);
  }

  @Test
  void grassAndUnluckyPlayersGetNoLapis() {
    bench.ability("herbalism", "enchanting", AbilitySlot.THIRD, 3);
    bench.handler("herbalism", "enchanting", AbilitySlot.THIRD, BluePetals.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};

    breakFlower("poppy");
    learnLuck();
    breakFlower("short_grass");

    assertThat(bench.count(LAPIS)).isZero();
  }

  private BluePetals learn(int level) {
    bench.ability("herbalism", "enchanting", AbilitySlot.THIRD, level);
    learnLuck();
    return bench.handler("herbalism", "enchanting", AbilitySlot.THIRD, BluePetals.class);
  }

  private void learnLuck() {
    bench.upgrade("herbalism", HarvestMoon.class, 1);
  }

  private void breakFlower(String type) {
    BlockRef block = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.adapt.post(new BlockDropItemEvent(bench.player, block, FakeBlockState.of(type), List.of()));
  }
}
