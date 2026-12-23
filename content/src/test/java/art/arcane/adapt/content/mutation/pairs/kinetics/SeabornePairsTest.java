package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Seaborne: Depth Charge, Water Skim and Thunder Smash. */
class SeabornePairsTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "seaborne", SkillSeaborne.class);
    k.holdMace();
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void depthChargeThrowsWiderUnderwater() {
    k.learn(AbilitySlot.FIRST, 3, DepthCharge.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.bench.player.setInWater(true);
    FakeLiving far = k.zombie(5.9D, 0.5D);

    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(far.velocity().x()).isGreaterThan(1D);
  }

  @Test
  void aDiveUnderwaterLandsTheSmashAndItsWiderBurst() {
    k.learn(AbilitySlot.FIRST, 3, DepthCharge.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    k.holdMace();
    k.bench.player.setInWater(true);
    k.bench.player.setSneaking(true);
    FakeLiving far = k.zombie(5.9D, 0.5D);
    Loc bottom = k.bench.player.location();
    for (int step = 5; step > 0; step--) {
      k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, bottom.add(0D, step, 0D), bottom.add(0D, step - 1D, 0D)));
    }

    k.bench.player.setFallDistance(0F);
    EntityAttemptSmashAttackEvent smash = k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player,
        k.zombie(1.5D, 0.5D), k.bench.player.inventory().mainHand(), false, UseResult.DEFAULT));
    k.bench.advance(2);

    assertThat(smash.smashes()).as("water keeps the fall distance at 0, so the dive has to carry the smash").isTrue();
    assertThat(far.velocity().x()).isGreaterThan(1D);
  }

  @Test
  void depthChargeNeedsWater() {
    k.learn(AbilitySlot.FIRST, 3, DepthCharge.class);
    k.bench.upgrade("kinetics", Comet.class, 1);
    FakeLiving far = k.zombie(5.9D, 0.5D);

    k.smash(k.zombie(1.5D, 0.5D), 4F);

    assertThat(far.velocity().x()).isLessThan(1D);
  }

  @Test
  void waterSkimHoldsASprinterOnTheSurface() {
    k.learn(AbilitySlot.SECOND, 1, WaterSkim.class);
    k.bench.world.set(0, Y - 1, 0, "water");
    k.bench.player.moveTo(k.bench.player.location().add(0D, -1D / 9D, 0D));
    k.bench.player.setSprinting(true);

    move();

    assertThat(k.bench.player.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void waterSkimCarriesTheSprintersOwnStrideThoughTheServerHoldsNoWalkingVelocity() {
    k.learn(AbilitySlot.SECOND, 1, WaterSkim.class);
    k.bench.world.set(0, Y - 1, 0, "water");
    k.bench.player.setSprinting(true);
    k.bench.player.setVelocity(new Vec3(0D, 0D, 0D));
    k.bench.player.setMovement(new Vec3(0.3D, 0D, 0D));

    move();

    assertThat(k.bench.player.velocity().x()).isGreaterThan(0.3D);
  }

  @Test
  void waterSkimNeedsASprint() {
    k.learn(AbilitySlot.SECOND, 1, WaterSkim.class);
    k.bench.world.set(0, Y - 1, 0, "water");

    move();

    assertThat(k.bench.player.velocity().y()).isZero();
  }

  @Test
  void thunderSmashStrikesTheTargetInTheRain() {
    k.learn(AbilitySlot.THIRD, 1, ThunderSmash.class);
    k.bench.upgrade("seaborne", Maelstrom.class, 1);
    k.bench.world.weather(true, false).rainFalls(true);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(6D);
  }

  @Test
  void thunderSmashNeedsRainOrWater() {
    k.learn(AbilitySlot.THIRD, 1, ThunderSmash.class);
    k.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving zombie = k.zombie(1.5D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void move() {
    Loc from = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, from, from.add(0.2D, 0D, 0D)));
  }
}
