package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillRift;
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

/** Herbalism leading Rift, third ability: Chorus Luck drops ender pearls from chorus plants. */
class ChorusLuckTest {
  private static final Id PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChorusPlantCanDropAnEnderPearl() {
    learn(1).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    bench.upgrade("herbalism", HarvestMoon.class, 1);

    breakBlock("chorus_plant");

    assertThat(bench.count(PEARL)).isEqualTo(1);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelRollsTwentyPercent() {
    ChorusLuck luck = learn(3);

    assertThat(luck.getConfig().chanceByLevel[2]).isEqualTo(0.20D);
  }

  @Test
  void withoutHerbalistsLuckOrOnOtherBlocksNoPearlDrops() {
    learn(3).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    breakBlock("chorus_plant");
    bench.upgrade("herbalism", HarvestMoon.class, 1);

    breakBlock("end_stone");

    assertThat(bench.count(PEARL)).isZero();
  }

  private ChorusLuck learn(int level) {
    bench.ability("herbalism", "rift", AbilitySlot.THIRD, level);
    return bench.handler("herbalism", "rift", AbilitySlot.THIRD, ChorusLuck.class);
  }

  private void breakBlock(String type) {
    BlockRef block = bench.world.blockAt(2, SignatureBench.Y, 0);
    bench.adapt.post(new BlockDropItemEvent(bench.player, block, FakeBlockState.of(type), List.of()));
  }
}
