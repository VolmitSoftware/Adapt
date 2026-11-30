package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Excavation, first ability: Earth Clap tears clods from soft ground. */
class EarthClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private EarthClap learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "excavation", AbilitySlot.FIRST, EarthClap.class);
  }

  private void softGround() {
    for (int x = -1; x <= 1; x++) {
      for (int z = 0; z <= 4; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("dirt"));
      }
    }
  }

  @Test
  void aClapOnDirtTearsTwoClodsAtTheFirstLevel() {
    learn(1);
    softGround();

    moves.clap();

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(bench.count(Id.minecraft("dirt"))).isEqualTo(2);
  }

  @Test
  void theTopLevelTearsSixFullClods() {
    learn(3);
    softGround();

    moves.clap();

    assertThat(zombie.damageTaken()).isCloseTo(24D, within(1.0E-9D));
  }

  @Test
  void aClapOnStoneTearsNothing() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));

    moves.clap();

    assertThat(zombie.damageTaken()).isZero();
  }
}
