package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Nether, first ability: Withering Crater withers the pack around a smash and the ground it leaves. */
class WitheringCraterTest {
  private static final Id WITHER = Id.minecraft("wither");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "nether", SkillNether.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashWithersEveryCreatureInReachWithWitherTwo() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving near = k.zombie(4.5D, 0.5D);
    FakeLiving far = k.zombie(8D, 0.5D);

    k.smash(struck, 3F);

    EffectInstance hit = near.effect(WITHER);
    assertThat(struck.hasEffect(WITHER)).isTrue();
    assertThat(hit.amplifier()).isEqualTo(1);
    assertThat(hit.durationTicks()).isEqualTo(80);
    assertThat(far.hasEffect(WITHER)).isFalse();
  }

  @Test
  void theTopLevelReachesFartherAndWithersLonger() {
    k.learn(AbilitySlot.FIRST, 3, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving far = k.zombie(7D, 0.5D);

    k.smash(struck, 3F);

    assertThat(far.hasEffect(WITHER)).isTrue();
    assertThat(struck.effect(WITHER).durationTicks()).isEqualTo(120);
  }

  @Test
  void witherSkeletonsAreImmuneToTheSmashAndTheCrater() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving skeleton = k.bench.world.add(new FakeLiving(Id.minecraft("wither_skeleton"),
        new Loc(k.bench.world, 2.5D, Y, 0.5D)));

    k.smash(struck, 3F);
    k.bench.advance(20);

    assertThat(skeleton.hasEffect(WITHER)).isFalse();
    assertThat(struck.hasEffect(WITHER)).isTrue();
  }

  @Test
  void aPlayerGetsWitherOneForThreeSecondsOnly() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakePlayer other = k.bench.platform.player("Other", 2.5D, Y, 0.5D);

    k.smash(struck, 3F);

    assertThat(other.effect(WITHER).amplifier()).isZero();
    assertThat(other.effect(WITHER).durationTicks()).isEqualTo(60);
  }

  @Test
  void theCraterWithersCreaturesThatWalkInAndEachPlayerOnce() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving walker = k.zombie(9D, 0.5D);
    FakePlayer other = k.bench.platform.player("Other", 9D, Y, 2D);
    k.smash(struck, 3F);
    assertThat(walker.hasEffect(WITHER)).isFalse();

    walker.moveTo(new Loc(k.bench.world, 2D, Y, 0.5D));
    other.moveTo(new Loc(k.bench.world, 2D, Y, 1D));
    k.bench.advance(10);

    assertThat(walker.effect(WITHER).amplifier()).isEqualTo(1);
    assertThat(walker.effect(WITHER).durationTicks()).isEqualTo(60);
    assertThat(other.effect(WITHER).amplifier()).isZero();
    assertThat(other.effect(WITHER).durationTicks()).isEqualTo(40);
    other.removeEffect(WITHER);
    other.moveTo(new Loc(k.bench.world, 9D, Y, 2D));
    k.bench.advance(10);
    other.moveTo(new Loc(k.bench.world, 2D, Y, 1D));
    k.bench.advance(10);
    assertThat(other.hasEffect(WITHER)).as("a player is withered once per crater").isFalse();
  }

  @Test
  void theCraterEndsAfterItsTime() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving late = k.zombie(9D, 0.5D);
    k.smash(struck, 3F);

    k.bench.advance(70);
    late.moveTo(new Loc(k.bench.world, 2D, Y, 0.5D));
    k.bench.advance(10);

    assertThat(late.hasEffect(WITHER)).isFalse();
  }

  @Test
  void aNewSmashReplacesTheOldCrater() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving first = k.zombie(1.5D, 0.5D);
    FakeLiving second = k.zombie(-12.5D, 0.5D);
    FakeLiving late = k.zombie(9D, 0.5D);
    k.smash(first, 3F);
    k.smash(second, 3F);

    late.moveTo(new Loc(k.bench.world, 2D, Y, 0.5D));
    k.bench.advance(10);

    assertThat(late.hasEffect(WITHER)).isFalse();
  }

  @Test
  void aWitheringCreatureCannotHealButAPlayerStillCan() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving clear = k.zombie(9D, 0.5D);
    FakePlayer other = k.bench.platform.player("Other", 2.5D, Y, 0.5D);
    k.smash(struck, 3F);

    assertThat(heal(struck).isCancelled()).isTrue();
    assertThat(heal(clear).isCancelled()).isFalse();
    assertThat(heal(other).isCancelled()).isFalse();
  }

  @Test
  void yourMaceAndSpearHitHarderOnlyWhileTheCreatureWithers() {
    k.learn(AbilitySlot.FIRST, 1, WitheringCrater.class);
    FakeLiving struck = k.zombie(1.5D, 0.5D);
    FakeLiving clear = k.zombie(9D, 0.5D);
    k.smash(struck, 3F);

    double withering = k.bench.adapt.post(k.damage(struck, "player_attack", 10D)).damage();
    double unmarked = k.bench.adapt.post(k.damage(clear, "player_attack", 10D)).damage();
    struck.removeEffect(WITHER);
    double cured = k.bench.adapt.post(k.damage(struck, "player_attack", 10D)).damage();

    assertThat(withering).isCloseTo(12D, within(1.0E-9D));
    assertThat(unmarked).isCloseTo(10D, within(1.0E-9D));
    assertThat(cured).isCloseTo(10D, within(1.0E-9D));
  }

  private EntityRegainHealthEvent heal(art.arcane.adapt.platform.entity.EntityRef target) {
    return k.bench.adapt.post(new EntityRegainHealthEvent(target, 1D, EntityRegainHealthEvent.Reason.REGEN));
  }
}
