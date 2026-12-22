package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Herbalism leading Kinetics, second ability: Bulrush pays a charge's mob hits from food and throws aside what it hits. */
class BulrushTest {
  private static final double CHARGE = 0.3D;
  private static final double WALK = 0.08D;
  /** The bench clock is wall time; a long stride keeps the charge live across a slow first hit. */
  private static final long STRIDE_HELD = 60_000L;

  @TempDir
  Path data;

  private HerbalismKineticsBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismKineticsBench(data);
    pair.spear();
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void aChargeThrowsACreatureAsideAndHurtsIt() {
    pair.learn(AbilitySlot.SECOND, 1, Bulrush.class);
    FakeLiving zombie = pair.zombie(0.8D, 1.5D);
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      pair.run(CHARGE);

      assertThat(cues.sent(Bulrush.CUE)).isTrue();
    }

    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(zombie.health()).isCloseTo(20D - 4D, within(0.01D));
  }

  @Test
  void aHigherLevelThrowsFartherAndHitsHarder() {
    Bulrush rush = pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakeLiving zombie = pair.zombie(0.8D, 1.5D);

    pair.run(CHARGE);

    double force = rush.getConfig().shoveByLevel[2] * rush.getConfig().forcePerBlock;
    assertThat(zombie.velocity().x()).isCloseTo(force, within(0.01D));
    assertThat(zombie.health()).isCloseTo(20D - 8D, within(0.01D));
  }

  @Test
  void aWalkOrAnotherWeaponShovesNothing() {
    pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakeLiving zombie = pair.zombie(0.8D, 1.0D);

    pair.run(WALK);
    pair.sword();
    pair.run(CHARGE);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aCreatureIsShovedOnceInTheSpacingWindow() {
    Bulrush rush = pair.learn(AbilitySlot.SECOND, 1, Bulrush.class);
    rush.getConfig().shoveSpacingMillis = 150L;
    FakeLiving zombie = pair.zombie(0.8D, 1.5D);
    pair.run(CHARGE);
    zombie.moveTo(pair.bench.player.location().add(0.3D, 0D, 0.7D));

    pair.run(CHARGE);
    assertThat(zombie.health()).isCloseTo(16D, within(0.01D));

    pause(200L);
    zombie.moveTo(pair.bench.player.location().add(0.3D, 0D, 0.7D));
    pair.run(CHARGE);
    assertThat(zombie.health()).isCloseTo(12D, within(0.01D));
  }

  @Test
  void aPlayerRunIntoIsPushedOneAndAHalfBlocksWithNoDamage() {
    Bulrush rush = pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakePlayer rival = pair.other("Rival", 0.8D, 1.5D);
    double health = rival.health();

    pair.run(CHARGE);

    assertThat(rival.velocity().x()).isCloseTo(rush.getConfig().playerShove * rush.getConfig().forcePerBlock, within(0.01D));
    assertThat(rival.health()).isEqualTo(health);
  }

  @Test
  void aBossIsNotShoved() {
    pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakeLiving warden = pair.mob("warden", 0.8D, 1.5D, EntityTrait.MONSTER);

    pair.run(CHARGE);

    assertThat(warden.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(warden.health()).isEqualTo(20D);
  }

  @Test
  void nothingIsShovedWhileRidingOrGliding() {
    pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakeLiving zombie = pair.zombie(0.8D, 1.5D);
    pair.bench.player.setGliding(true);
    pair.run(CHARGE);
    pair.bench.player.setGliding(false);
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);

    FakeLiving horse = pair.mob("horse", 0.5D, -3D);
    horse.addPassenger(pair.bench.player);
    pair.run(CHARGE);

    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aChargeHasEveryMobHitPaidFromFoodWithNoKnockback() {
    Bulrush rush = pair.learn(AbilitySlot.SECOND, 1, Bulrush.class);
    rush.getConfig().strideMillis = STRIDE_HELD;
    FakeLiving zombie = pair.zombie(0.5D, -3D);
    pair.run(CHARGE);
    double before = pair.food();

    EntityDamageByEntityEvent hit = pair.struckBy(zombie, 6D);
    EntityKnockbackEvent knock = knockback(zombie);

    assertThat(hit.damage()).isCloseTo(0D, within(0.01D));
    assertThat(pair.food()).isLessThan(before);
    assertThat(knock.knockback()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void outsideAChargeIronStomachPaysOnlyItsShareAndKnockbackStays() {
    pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    FakeLiving zombie = pair.zombie(0.5D, -3D);
    pair.run(WALK);

    EntityDamageByEntityEvent hit = pair.struckBy(zombie, 6D);
    EntityKnockbackEvent knock = knockback(zombie);

    assertThat(hit.damage()).isGreaterThan(0.5D);
    assertThat(knock.knockback()).isNotEqualTo(Vec3.ZERO);
  }

  @Test
  void aPlayersHitDuringTheChargeIsNotFullyPaid() {
    Bulrush rush = pair.learn(AbilitySlot.SECOND, 3, Bulrush.class);
    rush.getConfig().strideMillis = STRIDE_HELD;
    FakePlayer rival = pair.other("Rival", 0.5D, -3D);
    pair.run(CHARGE);

    EntityDamageByEntityEvent hit = pair.bench.kit.hit(rival, pair.bench.player, 6D, false);

    assertThat(hit.damage()).isGreaterThan(0.5D);
  }

  private EntityKnockbackEvent knockback(FakeLiving from) {
    EntityKnockbackEvent knock = new EntityKnockbackEvent(pair.bench.player, EntityKnockbackEvent.Cause.ENTITY_ATTACK,
        new Vec3(0D, 0.2D, 0.4D));
    knock.setSources(from, from);
    return pair.bench.adapt.post(knock);
  }

  private static void pause(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
