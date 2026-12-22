package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.MaceSmash;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Agility, first ability: Breakfall Quake turns a missed mace fall into a ground shockwave. */
class BreakfallQuakeTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "agility", SkillAgility.class);
    k.holdMace();
    k.ground("stone");
    k.bench.player.setOnGround(true);
    zombie = k.zombie(2.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aCrouchedMissedFallBurstsIntoTheRingAndTakesNoFallDamage() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();

    jump();
    fall(6F);
    crouch();
    EntityDamageEvent landing = land();
    k.bench.advance(1);

    double expected = MaceSmash.damage(6D, k.bench.player.inventory().mainHand()) * 0.5D;
    assertThat(landing.isCancelled()).isTrue();
    assertThat(before - zombie.health()).isCloseTo(expected, within(0.01D));
    assertThat(zombie.effect(BreakfallQuake.SLOWNESS)).isNotNull();
    assertThat(zombie.effect(BreakfallQuake.SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(zombie.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelTakesAWiderRingAndALargerShare() {
    k.learn(AbilitySlot.FIRST, 3, BreakfallQuake.class);
    FakeLiving far = k.zombie(4.9D, 0.5D);
    double before = zombie.health();
    double farBefore = far.health();

    jump();
    fall(4F);
    crouch();
    land();
    k.bench.advance(1);

    double expected = MaceSmash.damage(4D, k.bench.player.inventory().mainHand()) * 0.9D;
    assertThat(before - zombie.health()).isCloseTo(expected, within(0.01D));
    assertThat(far.health()).isLessThan(farBefore);
    assertThat(zombie.effect(BreakfallQuake.SLOWNESS).durationTicks()).isEqualTo(40);
  }

  @Test
  void theFallCountsAtMostSixteenBlocks() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();

    jump();
    fall(40F);
    crouch();
    land();
    k.bench.advance(1);

    double expected = MaceSmash.damage(16D, k.bench.player.inventory().mainHand()) * 0.5D;
    assertThat(before - zombie.health()).isCloseTo(expected, within(0.01D));
  }

  @Test
  void withoutTheCrouchTheFallLandsAsUsual() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();

    jump();
    fall(6F);
    EntityDamageEvent landing = land();
    k.bench.advance(1);

    assertThat(landing.isCancelled()).isFalse();
    assertThat(zombie.health()).isEqualTo(before);
  }

  @Test
  void aFallWhoseSmashConnectedDoesNotQuake() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    FakeLiving struck = k.zombie(0.5D, 1.5D);

    jump();
    fall(6F);
    k.bench.kit.hit(k.bench.player, struck, 8D, false);
    double before = zombie.health();
    crouch();
    land();
    k.bench.advance(1);

    assertThat(zombie.health()).isEqualTo(before);
  }

  @Test
  void aFallThatDidNotStartFromAJumpOrALaunchDoesNotCount() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();

    fall(6F);
    crouch();
    land();

    assertThat(zombie.health()).isEqualTo(before);
  }

  @Test
  void aWindChargeLaunchCountsAsTheFallsStart() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();
    FakeEntity charge = k.bench.world.add(new FakeEntity(Id.minecraft("wind_charge"), k.bench.player.location()));

    EntityKnockbackEvent wind = new EntityKnockbackEvent(k.bench.player, EntityKnockbackEvent.Cause.EXPLOSION, Vec3.UP);
    wind.setSources(charge, null);
    k.bench.adapt.post(wind);
    fall(6F);
    crouch();
    land();
    k.bench.advance(1);

    assertThat(zombie.health()).isLessThan(before);
  }

  @Test
  void aShortFallQuakesOnTheLandingMove() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    double before = zombie.health();

    jump();
    fall(2F);
    crouch();
    k.bench.player.setOnGround(true);
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, -0.2D, 0D)));
    k.bench.advance(1);

    assertThat(zombie.health()).isLessThan(before);
  }

  @Test
  void playersInTheRingTakeAtMostSixAndAreNotSlowed() {
    k.learn(AbilitySlot.FIRST, 3, BreakfallQuake.class);
    FakePlayer rival = k.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);
    double before = rival.health();

    assertThat(BreakfallQuake.ringDamage(30D, 0.9D, true, 6D)).isEqualTo(6D);
    assertThat(BreakfallQuake.ringDamage(30D, 0.9D, false, 6D)).isCloseTo(27D, within(1.0E-9D));

    jump();
    fall(12F);
    crouch();
    land();
    k.bench.advance(1);

    assertThat(before - rival.health()).isLessThanOrEqualTo(6D);
    assertThat(rival.effect(BreakfallQuake.SLOWNESS)).isNull();
  }

  @Test
  void theCooldownHoldsTheNextQuake() {
    BreakfallQuake ability = k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);

    jump();
    fall(6F);
    crouch();
    land();
    k.bench.advance(1);
    assertThat(k.bench.ready(ability)).isFalse();

    double before = zombie.health();
    k.bench.advance(5);
    k.bench.player.setOnGround(true);
    jump();
    fall(6F);
    crouch();
    land();
    k.bench.advance(1);

    assertThat(zombie.health()).isEqualTo(before);
  }

  @Test
  void noQuakeWithoutAMace() {
    k.learn(AbilitySlot.FIRST, 1, BreakfallQuake.class);
    k.holdSpear();
    double before = zombie.health();

    jump();
    fall(6F);
    crouch();
    land();

    assertThat(zombie.health()).isEqualTo(before);
  }

  private void jump() {
    k.bench.adapt.post(new PlayerJumpEvent(k.bench.player, k.bench.player.location()));
  }

  private void fall(float distance) {
    k.bench.player.setOnGround(false);
    k.bench.player.setFallDistance(distance);
    k.bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at, at.add(0D, -0.5D, 0D)));
  }

  /** Roll Landing's crouch, through the Untouchable upgrade that stands in for it in a mutated Agility. */
  private void crouch() {
    k.bench.upgrade("agility", Untouchable.class, 1);
    k.bench.player.setSneaking(true);
    k.bench.adapt.post(new PlayerToggleSneakEvent(k.bench.player, true));
  }

  private EntityDamageEvent land() {
    return k.bench.adapt.post(new EntityDamageEvent(k.bench.player, DamageCause.FALL, Id.minecraft("fall"), 3D,
        null));
  }
}
