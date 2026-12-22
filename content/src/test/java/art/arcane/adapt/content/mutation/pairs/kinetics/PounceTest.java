package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Hunter, second ability: Pounce. */
class PounceTest {
  private static final double HIT = 6D;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aBracedJumpLeapsOntoTheCreatureAtLevelOne() {
    learn(1);
    FakeLiving prey = k.zombie(0.5D, 10.5D);
    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      pounce();

      assertThat(k.bench.player.velocity().z()).isPositive();
      assertThat(k.bench.player.velocity().y()).isPositive();
      assertThat(FallGuard.launched(k.bench.player)).isTrue();
      assertThat(spy.named("pounce")).anyMatch((KineticsCueSpy.Sent sent) -> sent.args().integer("phase", -1) == 1);
    }
    assertThat(prey.isValid()).isTrue();
  }

  @Test
  void theLeapRangeGrowsWithTheLevel() {
    learn(1);
    k.zombie(0.5D, 17.5D);
    pounce();
    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void levelThreeReachesTwentyBlocks() {
    learn(3);
    k.zombie(0.5D, 17.5D);
    pounce();
    assertThat(k.bench.player.velocity().z()).isPositive();
  }

  @Test
  void aJumpBeforeTheBraceIsHeldLeapsNothing() {
    learn(3);
    k.zombie(0.5D, 8.5D);
    k.bench.player.setOnGround(true);
    k.brace();
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(3);
    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void theCooldownHoldsTheNextPounce() {
    learn(1);
    k.zombie(0.5D, 8.5D);
    pounce();
    land();
    k.bench.advance(2);
    k.bench.player.setVelocity(Vec3.ZERO);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, false));
    pounce();

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void aTargetThatDodgesFiveBlocksLeavesALandingWithoutFallDamage() {
    learn(2);
    FakeLiving prey = k.zombie(0.5D, 8.5D);
    pounce();
    prey.moveTo(prey.location().add(5D, 0D, 0D));
    k.bench.advance(3);
    land();

    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void aTargetThatDiesMidFlightLeavesALandingWithoutFallDamage() {
    learn(2);
    FakeLiving prey = k.zombie(0.5D, 8.5D);
    pounce();
    prey.setDead(true);
    k.bench.advance(3);
    land();

    assertThat(fall().isCancelled()).isTrue();
  }

  @Test
  void theGuardIsClearedAfterTheLanding() {
    learn(1);
    k.zombie(0.5D, 8.5D);
    pounce();
    land();
    fall();
    k.bench.advance(2);

    assertThat(FallGuard.launched(k.bench.player)).isFalse();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void withoutAPreAttackEventTheLandingHitGetsTheStoredHeightSmash() {
    learn(3);
    FakeLiving prey = k.zombie(0.5D, 8.5D);
    pounce();
    k.bench.player.setFallDistance(0F);
    EntityDamageByEntityEvent hit = k.bench.adapt.post(k.damage(prey, "player_attack", HIT));

    assertThat(hit.damage()).isCloseTo(HIT + MaceSmash.bonus(10D, 0), within(1.0E-6D));
  }

  @Test
  void thePreAttackEventRaisesTheFallToTheStoredHeight() {
    learn(2);
    FakeLiving prey = k.zombie(0.5D, 8.5D);
    pounce();
    k.bench.player.setFallDistance(1F);
    k.bench.adapt.post(new PrePlayerAttackEntityEvent(k.bench.player, prey, true));

    assertThat((double) k.bench.player.fallDistance()).isGreaterThanOrEqualTo(8D);
  }

  @Test
  void aCreatureBehindAWallIsNotPounced() {
    learn(3);
    k.zombie(0.5D, 8.5D);
    for (int y = 0; y < 3; y++) {
      k.bench.world.set(0, SignatureBench.Y + y, 4, "stone");
    }
    pounce();

    assertThat(k.bench.player.velocity().lengthSquared()).isZero();
  }

  private void learn(int level) {
    k.learn(AbilitySlot.SECOND, level, Pounce.class);
    k.bench.profile.getData().getSkillLine("kinetics")
        .setAdaptation(PairAbility.owned(KineticsHeavyFrame.ID, KineticsHeavyFrame.class), 1);
  }

  private void pounce() {
    k.bench.player.setOnGround(true);
    k.brace();
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
    k.bench.advance(11);
    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));
  }

  private void land() {
    Loc at = k.bench.player.location();
    k.bench.player.setOnGround(false);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, 1D, 0D)));
    k.bench.player.setOnGround(true);
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, -1D, 0D)));
  }

  private EntityDamageEvent fall() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, null));
  }
}
