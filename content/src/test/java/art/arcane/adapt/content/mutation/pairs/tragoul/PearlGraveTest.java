package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Rift, second ability: Pearl Grave sends servants raised mid-throw to where the pearl lands. */
class PearlGraveTest {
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
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRift.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantRaisedWhileThePearlFliesRisesWhereItLands() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("tragoul", "rift", AbilitySlot.SECOND, PearlGrave.class)).isNotNull();
    FakeProjectile pearl = throwPearl();
    ServantTestRaise.ServantTestMob first = servants.raise();
    ServantTestRaise.ServantTestMob second = servants.raise();

    land(pearl);

    assertThat(first.location().blockX()).isEqualTo(10);
    assertThat(first.location().blockY()).isEqualTo(SignatureBench.Y);
    assertThat(second.location().blockX()).isZero();
  }

  @Test
  void theTopLevelCarriesTwoServants() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    FakeProjectile pearl = throwPearl();
    ServantTestRaise.ServantTestMob first = servants.raise();
    ServantTestRaise.ServantTestMob second = servants.raise();

    land(pearl);

    assertThat(first.location().blockX()).isEqualTo(10);
    assertThat(second.location().blockX()).isEqualTo(10);
  }

  @Test
  void aServantRaisedWithNoPearlInFlightStaysAtYourFeet() {
    bench.ability("tragoul", "rift", AbilitySlot.SECOND, 3);
    ServantTestRaise.ServantTestMob servant = servants.raise();
    FakeProjectile pearl = throwPearl();

    land(pearl);

    assertThat(servant.location().blockX()).isZero();
  }

  private FakeProjectile throwPearl() {
    FakeProjectile pearl = bench.world.add(new FakeProjectile(Id.minecraft("ender_pearl"),
        new Loc(bench.world, 0.5D, 62D, 0.5D)));
    pearl.setShooter(bench.player);
    bench.adapt.post(new ProjectileLaunchEvent(pearl));
    return pearl;
  }

  private void land(FakeProjectile pearl) {
    bench.world.set(new BlockPos(10, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
    bench.adapt.post(new ProjectileHitEvent(pearl, null, bench.world.blockAt(10, SignatureBench.Y - 1, 0), BlockFace.UP));
  }
}
