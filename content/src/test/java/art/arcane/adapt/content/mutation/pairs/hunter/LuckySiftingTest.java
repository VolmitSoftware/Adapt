package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Excavation, third ability: Lucky Sifting adds treasure rolls to sand after a lucky hit. */
class LuckySiftingTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void sandDugAfterALuckyHitSiftsTreasure() {
    sure(1);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(dig("sand")).isPositive();
  }

  @Test
  void theTopLevelSiftsGravelToo() {
    sure(3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(dig("gravel")).isPositive();
  }

  @Test
  void stoneSiftsNothing() {
    sure(3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(dig("stone")).isZero();
  }

  private void sure(int level) {
    hunter.learn(AbilitySlot.THIRD, level);
    hunter.bench.handler("hunter", "excavation", AbilitySlot.THIRD, LuckySifting.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
  }

  private int dig(String type) {
    int before = hunter.bench.world.items().size();
    BlockPos pos = new BlockPos(2, SignatureBench.Y, 2);
    hunter.bench.world.set(pos, FakeBlockState.of(type));
    hunter.bench.breakBlock(hunter.bench.world.blockAt(pos));
    return hunter.bench.world.items().size() - before;
  }
}
