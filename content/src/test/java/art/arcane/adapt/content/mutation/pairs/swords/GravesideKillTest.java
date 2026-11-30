package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.BlockPos;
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

/** Swords leading Excavation, second ability: Graveside Kill opens a grave a shovel digs for treasure. */
class GravesideKillTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillExcavation.class));
    Kills.sword(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aKillOnDirtOpensAGraveThatAShovelDigsForTreasure() {
    GravesideKill ability = learn(1);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef grave = ground("dirt");
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    bench.breakBlock(grave);

    assertThat(bench.world.items()).isNotEmpty();
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aKillOnStoneOpensNoGrave() {
    GravesideKill ability = learn(3);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef stone = ground("stone");
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));
    bench.player.holding(FakeItem.tool("iron_shovel", 250));

    bench.breakBlock(stone);

    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aGraveNeedsAShovel() {
    GravesideKill ability = learn(3);
    ability.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    BlockRef grave = ground("sand");
    Kills.kill(bench, Kills.zombie(bench, 2.5D, 0.5D));

    bench.breakBlock(grave);

    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void theChanceRisesWithLevel() {
    GravesideKill ability = learn(1);

    assertThat(PairAbility.byLevel(ability.getConfig().chanceByLevel, 3)).isGreaterThan(PairAbility.byLevel(ability.getConfig().chanceByLevel, 1));
  }

  private GravesideKill learn(int level) {
    bench.ability("swords", "excavation", AbilitySlot.SECOND, level);
    return bench.handler("swords", "excavation", AbilitySlot.SECOND, GravesideKill.class);
  }

  private BlockRef ground(String type) {
    BlockPos pos = new BlockPos(2, SignatureBench.Y - 1, 0);
    bench.world.set(pos, FakeBlockState.of(type));
    return bench.world.blockAt(pos.x(), pos.y(), pos.z());
  }
}
