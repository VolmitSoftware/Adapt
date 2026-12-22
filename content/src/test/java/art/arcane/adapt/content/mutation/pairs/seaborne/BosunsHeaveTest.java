package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.mutation.pairs.FallGuard;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Seaborne leading Golemancy, third ability: Bosun's Heave has your iron golem hurl you in a Riptide spin. */
class BosunsHeaveTest {
  private static final double AIR_DRAG = 0.91D;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillGolemancy.class, "golemancy");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void sneakClickingYourIronGolemWithATridentThrowsYouAlongYourLookAfterTheWindup() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 1.5D, 0.5D);
      stand(-90F, 0F);

      assertThat(click(golem).isCancelled()).isTrue();
      sea.bench.advance(7);
      assertThat(sea.bench.player.velocity().length()).isZero();
      sea.bench.advance(1);

      assertThat(sea.bench.player.velocity().x()).isCloseTo(12D * (1D - AIR_DRAG), within(1.0E-6D));
      assertThat(sea.bench.player.velocity().y()).isZero();
      assertThat(sea.bench.player.riptides()).hasSize(1);
      assertThat(sea.bench.ready(handler())).isFalse();
    }
  }

  @Test
  void theThrowGrowsWithTheLevelAndWetnessAndStopsSixtyDegreesUp() {
    learn(3);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 1.5D, 0.5D);
      stand(-90F, -85F);
      sea.inWater(false);

      click(golem);
      sea.bench.advance(8);

      double speed = sea.bench.player.velocity().length();
      assertThat(speed).isCloseTo(24D * 1.25D * (1D - AIR_DRAG), within(1.0E-6D));
      assertThat(sea.bench.player.velocity().y() / speed).isCloseTo(Math.sin(Math.toRadians(60D)), within(1.0E-6D));
    }
  }

  @Test
  void youTakeNoFallDamageFromTheThrowAndTheGuardEndsOnLanding() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 1.5D, 0.5D);
      stand(-90F, 0F);

      click(golem);
      sea.bench.advance(8);
      assertThat(FallGuard.launched(sea.bench.player)).isTrue();

      assertThat(fall().isCancelled()).isTrue();
      sea.bench.player.setOnGround(true);
      sea.bench.advance(4);
      assertThat(FallGuard.launched(sea.bench.player)).isFalse();
      assertThat(fall().isCancelled()).isFalse();
    }
  }

  @Test
  void theLandingRingHurtsHostileMobsAroundYouAndKnocksThemBack() {
    learn(1);
    sea.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 9D);
    FakeLiving close = sea.zombie(1.5D);
    FakeLiving far = sea.zombie(6D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -1.5D, 0.5D);
      stand(-90F, 0F);

      click(golem);
      sea.bench.advance(8);
      sea.bench.player.setOnGround(true);
      sea.bench.advance(5);

      assertThat(close.damageTaken()).isCloseTo(9D, within(1.0E-6D));
      assertThat(close.velocity().x()).isCloseTo(0.4D, within(1.0E-6D));
      assertThat(far.damageTaken()).isZero();
    }
  }

  @Test
  void aHigherLevelLandsHarder() {
    learn(3);
    sea.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakeLiving close = sea.zombie(1.5D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -1.5D, 0.5D);
      stand(-90F, 0F);

      click(golem);
      sea.bench.advance(8);
      sea.bench.player.setOnGround(true);
      sea.bench.advance(5);

      assertThat(close.damageTaken()).isCloseTo(12D, within(1.0E-6D));
    }
  }

  @Test
  void aCreatureTheFlightRunsIntoEndsItEarlyEvenInTheAir() {
    learn(1);
    sea.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 9D);
    FakeLiving mob = sea.zombie(0.5D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -1.5D, 0.5D);
      stand(-90F, 0F);
      sea.bench.player.setOnGround(false);

      click(golem);
      sea.bench.advance(8);
      sea.bench.advance(5);

      assertThat(mob.damageTaken()).isCloseTo(9D, within(1.0E-6D));
      assertThat(FallGuard.launched(sea.bench.player)).isTrue();
    }
  }

  @Test
  void aPlayerInTheRingTakesHalfDamageAndHalfTheKnockback() {
    learn(1);
    sea.bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 8D);
    FakePlayer rival = sea.bench.platform.player("Rival", 2.0D, SignatureBench.Y, 0.5D);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, -1.5D, 0.5D);
      stand(-90F, 0F);

      click(golem);
      sea.bench.advance(8);
      sea.bench.player.setOnGround(true);
      sea.bench.advance(5);

      assertThat(rival.damageTaken()).isCloseTo(4D, within(1.0E-6D));
      assertThat(rival.velocity().x()).isCloseTo(0.2D, within(1.0E-6D));
    }
  }

  @Test
  void anotherPlayersGolemACopperGolemAndASneaklessClickDoNothing() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob stranger = fleet.stranger(GolemBody.IRON, 1.5D, 0.5D);
      SeaMob copper = fleet.golem(GolemBody.COPPER, 2.5D, 0.5D);
      SeaMob own = fleet.golem(GolemBody.IRON, 3.5D, 0.5D);
      stand(-90F, 0F);

      assertThat(click(stranger).isCancelled()).isFalse();
      assertThat(click(copper).isCancelled()).isFalse();
      sea.bench.player.setSneaking(false);
      assertThat(click(own).isCancelled()).isFalse();
      sea.bench.advance(10);

      assertThat(sea.bench.player.velocity().length()).isZero();
      assertThat(sea.bench.ready(handler())).isTrue();
    }
  }

  @Test
  void noThrowWhileGlidingRidingOrWithoutATridentInHand() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 1.5D, 0.5D);
      stand(-90F, 0F);

      sea.bench.player.setGliding(true);
      assertThat(click(golem).isCancelled()).isFalse();
      sea.bench.player.setGliding(false);

      SeaMob boat = sea.bench.world.add(new SeaMob(Id.minecraft("boat"), new Loc(sea.bench.world, 0.5D, SignatureBench.Y, 0.5D)));
      boat.addPassenger(sea.bench.player);
      assertThat(click(golem).isCancelled()).isFalse();
      boat.eject();

      sea.bench.player.holding(FakeItem.of("stick"));
      assertThat(click(golem).isCancelled()).isFalse();
      sea.bench.advance(10);

      assertThat(sea.bench.player.velocity().length()).isZero();
      assertThat(sea.bench.ready(handler())).isTrue();
    }
  }

  @Test
  void theCooldownIsEnforcedAndShortensWithLevel() {
    learn(1);
    try (SeaGolemFleet fleet = new SeaGolemFleet(sea.bench)) {
      SeaMob golem = fleet.golem(GolemBody.IRON, 1.5D, 0.5D);
      stand(-90F, 0F);
      click(golem);
      sea.bench.advance(8);
      sea.bench.player.setVelocity(Vec3.ZERO);

      assertThat(click(golem).isCancelled()).isFalse();
      sea.bench.advance(10);

      assertThat(sea.bench.player.velocity().length()).isZero();
      assertThat(handler().cooldownMillis(1)).isEqualTo(12_000L);
      assertThat(handler().cooldownMillis(2)).isEqualTo(9_000L);
      assertThat(handler().cooldownMillis(3)).isEqualTo(6_000L);
    }
  }

  private PlayerInteractEntityEvent click(SeaMob golem) {
    return sea.bench.adapt.post(new PlayerInteractEntityEvent(sea.bench.player, golem, Hand.MAIN_HAND, Vec3.ZERO));
  }

  private EntityDamageEvent fall() {
    EntityDamageEvent event = new EntityDamageEvent(sea.bench.player, DamageCause.FALL, Id.minecraft("fall"), 6D, FinalDamage.IDENTITY);
    new FallGuard.Watch().on(event);
    return event;
  }

  private void stand(float yaw, float pitch) {
    sea.bench.player.holding(FakeItem.tool("trident", 250));
    sea.bench.player.setSneaking(true);
    sea.bench.player.setOnGround(false);
    sea.bench.player.teleport(sea.bench.player.location().withRotation(yaw, pitch), TeleportCause.PLUGIN);
  }

  private BosunsHeave handler() {
    return sea.bench.handler("seaborne", "golemancy", AbilitySlot.THIRD, BosunsHeave.class);
  }

  private void learn(int level) {
    sea.ability(AbilitySlot.THIRD, level, BosunsHeave.class);
  }
}
