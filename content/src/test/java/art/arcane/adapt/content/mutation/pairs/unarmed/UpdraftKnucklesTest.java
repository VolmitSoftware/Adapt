package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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

/** Unarmed leading Agility, first ability: Updraft Knuckles holds an airborne brawler up on every punch. */
class UpdraftKnucklesTest {
  private static final Vec3 FALLING = new Vec3(0D, -0.5D, 0D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;
  private FakeLiving zombie;
  private final List<AdaptEffectEvent> cues = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAgility.class));
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y + 2D, 1.5D);
    zombie.setOnGround(false);
    zombie.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    bench.adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (event.type() == AdaptEffectEvent.Type.CUE && UpdraftKnuckles.CUE.equals(event.cue())) {
        cues.add(event);
      }
    });
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAirborneHitStopsTheFallCutsGravityAndLiftsTheMob() {
    learn(1);
    double gravity = bench.player.attributeValue(Attributes.GRAVITY);
    takeOff();
    bench.player.setVelocity(FALLING);

    punch(zombie);

    assertThat(bench.player.velocity().y()).isZero();
    assertThat(bench.player.attributeValue(Attributes.GRAVITY)).isCloseTo(gravity * 0.3D, within(1.0E-6D));
    assertThat(zombie.velocity().y()).isCloseTo(0.35D, within(1.0E-9D));
    assertThat(cues).hasSize(1);
    assertThat(cues.get(0).args().flag("lifted")).isTrue();
  }

  @Test
  void theGravityCutWearsOffAfterTheHangTicks() {
    learn(1);
    double gravity = bench.player.attributeValue(Attributes.GRAVITY);
    takeOff();

    punch(zombie);
    bench.advance(12);

    assertThat(bench.player.attributeValue(Attributes.GRAVITY)).isCloseTo(gravity, within(1.0E-9D));
  }

  @Test
  void aGroundHitDoesNothing() {
    learn(3);
    double gravity = bench.player.attributeValue(Attributes.GRAVITY);
    bench.player.setOnGround(true);
    move();
    bench.player.setVelocity(FALLING);

    punch(zombie);

    assertThat(bench.player.velocity().y()).isEqualTo(-0.5D);
    assertThat(bench.player.attributeValue(Attributes.GRAVITY)).isEqualTo(gravity);
    assertThat(zombie.velocity().y()).isZero();
    assertThat(cues).isEmpty();
  }

  @Test
  void aChargeComesBackEveryTwoHitsAndNeverPastFull() {
    learn(1);
    takeOff();
    int full = charges();
    dash();
    dash();
    assertThat(charges()).isEqualTo(full - 2);

    punch(zombie);
    assertThat(charges()).isEqualTo(full - 2);
    punch(zombie);
    assertThat(charges()).isEqualTo(full - 1);
    for (int hit = 0; hit < 6; hit++) {
      punch(zombie);
    }

    assertThat(charges()).isEqualTo(full);
  }

  @Test
  void theTopLevelRefundsEveryHitAndLiftsHigher() {
    learn(3);
    takeOff();
    int full = charges();
    dash();

    punch(zombie);

    assertThat(charges()).isEqualTo(full);
    assertThat(zombie.velocity().y()).isCloseTo(0.55D, within(1.0E-9D));
  }

  @Test
  void afterTheAirBudgetNothingHoldsLiftsOrRefunds() {
    learn(1);
    takeOff();
    int full = charges();
    dash();
    bench.advance(30);
    dash();
    bench.advance(30);
    bench.player.setVelocity(FALLING);

    punch(zombie);
    punch(zombie);

    assertThat(bench.player.velocity().y()).isEqualTo(-0.5D);
    assertThat(zombie.velocity().y()).isZero();
    assertThat(charges()).isEqualTo(full - 2);
    assertThat(cues).isEmpty();
  }

  @Test
  void landingStartsANewBudget() {
    learn(1);
    takeOff();
    bench.advance(60);
    land();
    takeOff();
    bench.player.setVelocity(FALLING);

    punch(zombie);

    assertThat(bench.player.velocity().y()).isZero();
  }

  @Test
  void aMobIsLiftedThreeTimesPerAirtime() {
    learn(3);
    takeOff();
    for (int hit = 0; hit < 3; hit++) {
      zombie.setVelocity(Vec3.ZERO);
      punch(zombie);
      assertThat(zombie.velocity().y()).isPositive();
    }
    zombie.setVelocity(Vec3.ZERO);

    punch(zombie);

    assertThat(zombie.velocity().y()).isZero();
    land();
    takeOff();
    punch(zombie);
    assertThat(zombie.velocity().y()).isPositive();
  }

  @Test
  void playersAndKnockbackImmuneMobsAreNeverLifted() {
    learn(3);
    FakePlayer other = bench.platform.player("Other", 0.5D, SignatureBench.Y + 2D, 1.5D);
    other.setOnGround(false);
    other.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    zombie.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 1D);
    takeOff();

    punch(other);
    punch(zombie);

    assertThat(other.velocity().y()).isZero();
    assertThat(zombie.velocity().y()).isZero();
  }

  @Test
  void glidingAndRidingGetNothing() {
    learn(3);
    takeOff();
    bench.player.setGliding(true);
    bench.player.setVelocity(FALLING);

    punch(zombie);

    assertThat(bench.player.velocity().y()).isEqualTo(-0.5D);
    assertThat(cues).isEmpty();
  }

  @Test
  void petsAndToolHitsGetNothing() {
    learn(3);
    takeOff();
    zombie.setTameOwner(bench.player.uuid());
    bench.player.setVelocity(FALLING);
    punch(zombie);
    zombie.setTameOwner(null);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    punch(zombie);

    assertThat(bench.player.velocity().y()).isEqualTo(-0.5D);
    assertThat(cues).isEmpty();
  }

  private void learn(int level) {
    bench.ability("unarmed", "agility", AbilitySlot.FIRST, level);
    skyrunner = bench.upgrade("agility", Skyrunner.class, 3);
  }

  private void punch(FakeLiving target) {
    bench.kit.hit(bench.player, target, 1D, false);
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private void dash() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private void takeOff() {
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void land() {
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }
}
