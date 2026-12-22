package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.ServantTestRaise;
import art.arcane.adapt.content.minion.ServantOrder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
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
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Kinetics, third ability: a falling melee hit throws your nearest servant down beside the target. */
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
    // Ground beside the target, on the side facing the servants.
    bench.world.set(new BlockPos(2, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));
  }

  @Test
  void aFallingHitThrowsTheNearestServantBesideTheTargetAndSharesTheStrike() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("tragoul", "kinetics", AbilitySlot.THIRD, FallingServant.class)).isNotNull();
    ServantTestRaise.ServantTestMob servant = servants.servantAt(6.5D, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(3F);

    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(servant.location().blockX()).isEqualTo(2);
    assertThat(servant.location().blockY()).isEqualTo(SignatureBench.Y);
    assertThat(near.damageTaken()).isCloseTo(3D, within(1.0E-9D));
  }

  @Test
  void aGroundedHitDoesNothing() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(6.5D, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(0F);

    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(servant.location().blockX()).isEqualTo(6);
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aJumpCritOnFlatGroundIsNotADrop() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(6.5D, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(1.25F);

    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(servant.location().blockX()).isEqualTo(6);
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void noServantInReachDoesNothing() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(20.5D, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(3F);

    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(servant.location().blockX()).isEqualTo(20);
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void aServantHoldingAPostIsNotPulledOff() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 3);
    ServantTestRaise.ServantTestMob servant = servants.servantAt(6.5D, 0.5D);
    servants.pack.order(servant, ServantOrder.hold(new Loc(bench.world, 6.5D, SignatureBench.Y, 0.5D)));
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(3F);

    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(servant.location().blockX()).isEqualTo(6);
    assertThat(near.damageTaken()).isZero();
  }

  @Test
  void theCooldownBlocksASecondFallingHit() {
    bench.ability("tragoul", "kinetics", AbilitySlot.THIRD, 1);
    FallingServant falling = bench.handler("tragoul", "kinetics", AbilitySlot.THIRD, FallingServant.class);
    servants.servantAt(6.5D, 0.5D);
    FakeLiving struck = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    falling(3F);

    bench.kit.hit(bench.player, struck, 10D, false);
    double first = near.damageTaken();
    bench.kit.hit(bench.player, struck, 10D, false);

    assertThat(bench.ready(falling)).isFalse();
    assertThat(falling.cooldownMillis(1)).isEqualTo(18_000L);
    assertThat(near.damageTaken()).isEqualTo(first);
  }

  private void falling(float blocks) {
    // Away from the zombies, so only the servant's landing can reach the far one.
    bench.player.moveTo(new Loc(bench.world, -6.5D, SignatureBench.Y, 0.5D));
    bench.player.setOnGround(blocks <= 0F);
    bench.player.setFallDistance(blocks);
  }
}
