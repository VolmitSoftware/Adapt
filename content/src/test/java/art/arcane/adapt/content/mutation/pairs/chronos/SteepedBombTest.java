package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Brewing, second ability: potions thrown into your Frozen Moment field steep it and pulse. */
class SteepedBombTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id HARMING = Id.minecraft("instant_damage");
  private static final Id HEALING = Id.minecraft("instant_health");
  private static final double CENTER_X = 2.5D;
  /** Frozen Moment's radius at level 1. */
  private static final double RADIUS = 8.5D;
  private static final double RIM = CENTER_X + RADIUS + 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void upToTheCapOfDistinctPotionsSteep() {
    learn(1);
    field();
    FakeProjectile first = bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);
    FakeProjectile second = bottle("splash_potion", SLOWNESS, 0, RIM, bench.player);
    FakeProjectile third = bottle("splash_potion", POISON, 0, RIM, bench.player);

    bench.advance(3);

    assertThat(first.isValid()).isFalse();
    assertThat(second.isValid()).isFalse();
    assertThat(third.isValid()).isTrue();
  }

  @Test
  void theTopLevelSteepsFourPotions() {
    learn(3);
    field();
    List<FakeProjectile> bottles = new ArrayList<>();
    for (Id effect : List.of(WEAKNESS, SLOWNESS, POISON, Id.minecraft("hunger"))) {
      bottles.add(bottle("splash_potion", effect, 0, RIM, bench.player));
    }

    bench.advance(3);

    assertThat(bottles).allMatch((FakeProjectile bottle) -> !bottle.isValid());
  }

  @Test
  void aDuplicatePotionAddsNothing() {
    learn(3);
    field();
    bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);
    bench.advance(3);

    FakeProjectile again = bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);
    bench.advance(3);

    assertThat(again.isValid()).isTrue();
  }

  @Test
  void eachPulseDosesEveryPinnedMob() {
    learn(1);
    FakeLiving one = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving two = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 2.5D);
    field();
    bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);

    bench.advance(3);

    assertThat(one.effect(WEAKNESS)).isNotNull();
    assertThat(two.effect(WEAKNESS)).isNotNull();
  }

  @Test
  void aMobEnteringLateIsDosed() {
    learn(1);
    field();
    bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);
    bench.advance(3);
    FakeLiving late = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 0.5D);

    bench.advance(41);

    assertThat(late.effect(WEAKNESS)).isNotNull();
  }

  @Test
  void amplifierIsOneAboveThePotion() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    field();
    bottle("splash_potion", SLOWNESS, 1, RIM, bench.player);

    bench.advance(3);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(zombie.effect(SLOWNESS).durationTicks()).isGreaterThan(500);
  }

  @Test
  void agedPotionsDoNotGainAgain() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    field();
    FakeProjectile bottle = bottle("splash_potion", SLOWNESS, 2, RIM, bench.player);
    bottle.item().data().set(AgedProof.AGED, (byte) 1);

    bench.advance(3);

    assertThat(zombie.effect(SLOWNESS).amplifier()).isEqualTo(2);
  }

  @Test
  void harmingPulsesStopAtTheInstantCap() {
    learn(1);
    FakeLiving pillager = mob("pillager", 3.5D);
    field();
    bottle("splash_potion", HARMING, 0, RIM, bench.player);

    bench.advance(3);
    double afterOne = pillager.health();
    bench.advance(160);

    assertThat(afterOne).isCloseTo(17D, within(1.0E-6D));
    assertThat(pillager.health()).isCloseTo(11D, within(1.0E-6D));
  }

  @Test
  void healingHurtsUndeadAndSparesTheLiving() {
    learn(3);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    FakeLiving pillager = mob("pillager", 4.5D);
    field();
    bottle("splash_potion", HEALING, 0, RIM, bench.player);

    bench.advance(3);

    assertThat(zombie.health()).isCloseTo(14D, within(1.0E-6D));
    assertThat(pillager.health()).isEqualTo(20D);
  }

  @Test
  void playersAreNeverDosed() {
    learn(1);
    field();
    FakePlayer other = bench.platform.player("Other", 4.5D, SignatureBench.Y, 0.5D);
    bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);

    bench.advance(45);

    assertThat(other.effect(WEAKNESS)).isNull();
  }

  @Test
  void aHelpfulPotionHoldsOnYouOneStrengthHigher() {
    learn(3);
    field();
    bottle("splash_potion", SPEED, 0, RIM, bench.player);

    bench.advance(3);

    assertThat(bench.player.effect(SPEED)).isNotNull();
    assertThat(bench.player.effect(SPEED).amplifier()).isEqualTo(1);
  }

  @Test
  void anotherPlayersBottleIsNeitherUsedNorRemoved() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    field();
    EntityRef other = bench.platform.player("Other", 30.5D, SignatureBench.Y, 0.5D);
    FakeProjectile bottle = bottle("splash_potion", WEAKNESS, 0, RIM, other);

    bench.advance(3);

    assertThat(zombie.effect(WEAKNESS)).isNull();
    assertThat(bottle.isValid()).isTrue();
  }

  @Test
  void aBottleWellOutsideTheRimDoesNothing() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    field();
    FakeProjectile bottle = bottle("splash_potion", WEAKNESS, 0, CENTER_X + RADIUS + 2D, bench.player);

    bench.advance(3);

    assertThat(zombie.effect(WEAKNESS)).isNull();
    assertThat(bottle.isValid()).isTrue();
  }

  @Test
  void eachPulseSweepsARingOfThePotionsColour() {
    learn(1);
    MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    field();
    List<AdaptEffectEvent> catches = cues(SteepedBomb.CATCH);
    List<AdaptEffectEvent> pulses = cues(SteepedBomb.PULSE);
    bottle("splash_potion", WEAKNESS, 0, RIM, bench.player);

    bench.advance(43);

    assertThat(catches).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.location().x()).isCloseTo(RIM, within(1.0E-9D));
      assertThat(event.args().vector("direction", Vec3.ZERO).x()).isCloseTo(-1.0D, within(1.0E-9D));
    });
    assertThat(pulses).hasSize(2);
    assertThat(pulses.get(0).args().color("color", Rgb.of(0)))
        .isEqualTo(SteepedBomb.colour(null, List.of(EffectInstance.of(WEAKNESS, 600, 0))));
  }

  private List<AdaptEffectEvent> cues(Id cue) {
    List<AdaptEffectEvent> found = new ArrayList<>();
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && cue.equals(event.cue())) {
        found.add(event);
      }
    });
    return found;
  }

  private void learn(int level) {
    bench.ability("chronos", "brewing", AbilitySlot.SECOND, level);
    bench.handler("chronos", "brewing", AbilitySlot.SECOND, SteepedBomb.class);
  }

  private void field() {
    StasisBench.cast(bench, CENTER_X, SignatureBench.Y, 0.5D);
  }

  private FakeLiving mob(String type, double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return bench.world.add(mob);
  }

  /** A thrown bottle held still where the field stopped it: no velocity, and its age no longer advances. */
  private FakeProjectile bottle(String type, Id effect, int amplifier, double x, EntityRef shooter) {
    FakeProjectile bottle = bench.world.add(new FakeProjectile(Id.minecraft(type), new Loc(bench.world, x, SignatureBench.Y, 0.5D)));
    bottle.setShooter(shooter);
    bottle.setItem(potion(type, effect, amplifier));
    bottle.setGravity(false);
    bottle.setVelocity(Vec3.ZERO);
    return bottle;
  }

  private static FakeItem potion(String type, Id effect, int amplifier) {
    FakeItem potion = FakeItem.of(type);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, 600, amplifier))));
    return potion;
  }
}
