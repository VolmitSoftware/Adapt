package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.EntityKnockbackEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Excavation leading Agility, third ability: Slide Slam fires Landshaper's slam along a Slipstream slide. */
class SlideSlamTest {
  private static final int Y = SignatureBench.Y;
  private static final long COOLDOWN = 10_000L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Landshaper landshaper;
  private Slipstream slipstream;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAgility.class));
    bench.player.holding(Ground.shovel());
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 24; z++) {
        bench.world.set(x, Y - 1, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "agility", AbilitySlot.THIRD, level, Map.of());
    landshaper = Ground.landshaper(bench);
    slipstream = bench.upgrade("agility", Slipstream.class, 1);
  }

  private void slide() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private PlayerInteractEvent click() {
    return Ground.sneakUse(bench, bench.world.blockAt(0, Y - 1, 0));
  }

  private FakeLiving zombie(double z) {
    return Ground.hostile(bench, landshaper, 0.5D, Y, z);
  }

  private boolean hurt(FakeLiving mob) {
    return mob.health() < mob.maxHealth();
  }

  @Test
  void aRightClickWhileSlidingSlamsWithoutEndingTheSlide() {
    learn(1);
    FakeLiving zombie = zombie(1.2D);
    slide();
    assertThat(slipstream.sliding(bench.player)).isTrue();

    PlayerInteractEvent use = click();
    bench.advance(1);

    assertThat(use.isCancelled()).isTrue();
    assertThat(hurt(zombie)).isTrue();
    assertThat(slipstream.sliding(bench.player)).isTrue();
    assertThat(Math.abs(zombie.velocity().x())).isGreaterThan(0.1D);
    assertThat(landshaper.slamRemaining(bench.player.uuid())).isPositive();
  }

  @Test
  void aRightClickWhileStandingSneakingIsANormalSlam() {
    learn(3);
    FakeLiving zombie = zombie(1.2D);
    bench.player.setSprinting(false);

    click();
    bench.advance(1);

    assertThat(hurt(zombie)).isTrue();
    assertThat(zombie.velocity().x()).isCloseTo(0D, within(1.0E-6D));
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void speedBonusScalesWithSpeedAboveWalkingAndCapsAtNine() {
    assertThat(SlideSlam.speedBonus(4.317D, 4.317D, 1.5D, 9D)).isZero();
    assertThat(SlideSlam.speedBonus(3D, 4.317D, 1.5D, 9D)).isZero();
    assertThat(SlideSlam.speedBonus(6.317D, 4.317D, 1.5D, 9D)).isCloseTo(3D, within(1.0E-9D));
    assertThat(SlideSlam.speedBonus(8.317D, 4.317D, 1.5D, 9D)).isCloseTo(6D, within(1.0E-9D));
    assertThat(SlideSlam.speedBonus(20D, 4.317D, 1.5D, 9D)).isEqualTo(9D);
  }

  @Test
  void aSlideAtTopSpeedAddsTheFullNineDamage() {
    learn(1);
    FakeLiving zombie = zombie(1.2D);
    double base = landshaper.slamDamage(bench.player);
    slide();
    bench.player.setVelocity(new Vec3(0D, 0D, 0.6D));
    click();
    bench.advance(1);

    assertThat(zombie.maxHealth() - zombie.health()).isCloseTo(base + 9D, within(1.0E-6D));
  }

  @Test
  void aSlowerSlideAddsLess() {
    learn(1);
    FakeLiving zombie = zombie(1.2D);
    double base = landshaper.slamDamage(bench.player);
    slide();
    bench.player.setVelocity(new Vec3(0D, 0D, 0.3D));
    click();
    bench.advance(1);

    double dealt = zombie.maxHealth() - zombie.health();
    assertThat(dealt).isGreaterThan(base).isLessThan(base + 9D);
  }

  @Test
  void eachCreatureHitTakesASecondAndAHalfOff() {
    learn(1);
    zombie(1.2D);
    slide();
    click();
    bench.advance(1);

    assertThat(landshaper.slamRemaining(bench.player.uuid())).isBetween(COOLDOWN - 1500L - 500L, COOLDOWN - 1500L);
  }

  @Test
  void aCrowdNeverCutsTheCooldownBelowThreeSeconds() {
    learn(1);
    for (int index = 0; index < 8; index++) {
      zombie(1.0D + index * 0.05D);
    }
    slide();
    click();
    bench.advance(1);

    assertThat(landshaper.slamRemaining(bench.player.uuid())).isBetween(2500L, 3000L);
  }

  @Test
  void farmedMobsDoNotCutTheCooldown() {
    learn(1);
    FakeLiving zombie = zombie(1.2D);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    slide();
    click();
    bench.advance(1);

    assertThat(hurt(zombie)).isTrue();
    assertThat(landshaper.slamRemaining(bench.player.uuid())).isGreaterThan(COOLDOWN - 1000L);
  }

  @Test
  void theCarryStopsAtAWall() {
    learn(3);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    bench.world.set(0, Y, 1, "stone");
    slide();
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(1));
    click();
    bench.advance(2);

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(skyrunner.getMidAirCharges(1));
  }

  @Test
  void theCarryStopsWhereAdmitPredictedRefuses() {
    learn(3);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    Protector claim = new ClaimAhead(0.9D);
    AdaptApi.protection().register(claim);
    try {
      slide();
      skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(1));
      click();
      bench.advance(2);

      assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(skyrunner.getMidAirCharges(1));
    } finally {
      AdaptApi.protection().unregister(claim);
    }
  }

  @Test
  void anOpenLineKeepsCarrying() {
    learn(3);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    slide();
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(1));
    click();
    bench.advance(5);

    assertThat(skyrunner.charges.get(bench.player.uuid())).isZero();
    assertThat(bench.player.velocity().z()).isPositive();
  }

  @Test
  void levelThreeRefillsSkyrunnerChargesAtTheEnd() {
    learn(3);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    slide();
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(1));
    click();
    bench.advance(80);

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(skyrunner.getMidAirCharges(1));
  }

  @Test
  void levelThreeKeepsSkyrunnerChargesAboveTheMaximum() {
    learn(3);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    int full = skyrunner.getMidAirCharges(1);
    slide();
    skyrunner.setCharges(bench.player, full + 2, full);
    click();
    bench.advance(80);

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(full + 2);
  }

  @Test
  void belowLevelThreeTheRideLeavesChargesAlone() {
    learn(2);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    slide();
    skyrunner.setCharges(bench.player, 0, skyrunner.getMidAirCharges(1));
    click();
    bench.advance(80);

    assertThat(skyrunner.charges.get(bench.player.uuid())).isZero();
  }

  @Test
  void levelOneSlidersStillTakeKnockback() {
    learn(1);
    slide();
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(bench.player,
        EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(0D, 0.4D, 0.4D)));

    assertThat(knock.isCancelled()).isFalse();
  }

  @Test
  void fromLevelTwoSlidersTakeNoKnockback() {
    learn(2);
    slide();
    EntityKnockbackEvent knock = bench.adapt.post(new EntityKnockbackEvent(bench.player,
        EntityKnockbackEvent.Cause.ENTITY_ATTACK, new Vec3(0D, 0.4D, 0.4D)));

    assertThat(knock.isCancelled()).isTrue();
  }

  @Test
  void noSlamWithoutLandshaper() {
    Ground.setUp(bench, "agility", AbilitySlot.THIRD, 3, Map.of());
    slipstream = bench.upgrade("agility", Slipstream.class, 1);
    List<FakeLiving> mobs = new ArrayList<>();
    mobs.add(Ground.hostile(bench, slipstream, 0.5D, Y, 1.2D));
    slide();

    PlayerInteractEvent use = click();
    bench.advance(2);

    assertThat(use.isCancelled()).isFalse();
    assertThat(hurt(mobs.get(0))).isFalse();
  }

  /** Refuses region and interaction checks past {@code z}, a claim on the slide's line. */
  private record ClaimAhead(double z) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return (check != ProtectionCheck.REGION && check != ProtectionCheck.INTERACT) || location == null
          || location.z() <= z;
    }
  }
}
