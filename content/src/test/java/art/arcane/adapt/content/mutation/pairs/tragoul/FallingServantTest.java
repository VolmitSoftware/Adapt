package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Kinetics, third ability: Falling Servant drops a servant ahead and shares the landing strike. */
class FallingServantTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillKinetics.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedMidFallLandsAheadAndSharesTheStrike() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "kinetics", AbilitySlot.THIRD, FallingServant.class)).isNotNull();
    falling();

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servant.location().blockZ()).isEqualTo(3);
    assertThat(servant.location().blockY()).isEqualTo(SignatureBench.Y - 5);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, -12.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y - 5, 3.5D);
    bench.kit.hit(bench.player, struck, 10D, false);
    assertThat(near.damageTaken()).isPositive();
    bench.kit.hit(bench.player, struck, 10D, false);
    assertThat(near.damageTaken()).isLessThan(10D);
  }

  @Test
  void aServantRaisedOnTheGroundRisesAtYourFeet() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 6, 3), FakeBlockState.of("stone"));

    ServantTestRaise.ServantTestMob servant = servants.raise();

    assertThat(servant.location().blockZ()).isZero();
  }

  private void falling() {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 6, 3), FakeBlockState.of("stone"));
    bench.player.setOnGround(false);
    bench.player.setFallDistance(6F);
  }
}
