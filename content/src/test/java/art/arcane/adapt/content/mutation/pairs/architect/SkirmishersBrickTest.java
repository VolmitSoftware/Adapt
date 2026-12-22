package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Agility, second ability: Skirmisher's Brick multiplies running throws and refunds mid-air charges. */
class SkirmishersBrickTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private SkirmishersBrick learn(int level) {
    SkirmishersBrick brick = rig.learn(AbilitySlot.SECOND, level, SkirmishersBrick.class);
    rig.brickbat(5, "stone", 5);
    return brick;
  }

  /** Runs at Slipstream's top speed. */
  private void topSpeed() {
    Slipstream stream = rig.bench.upgrade("agility", Slipstream.class, 3);
    rig.bench.player.setSprinting(true);
    rig.bench.player.setOnGround(true);
    step();
    stream.raiseBonus(rig.bench.player.uuid(), stream.getMaximumSpeedBonus(3));
    step();
    assertThat(Slipstream.bonusShare(rig.bench.player)).isCloseTo(1D, within(1.0E-6D));
  }

  /** One run step; the run ramp drops a move posted in the same millisecond as the last. */
  private void step() {
    long start = System.currentTimeMillis();
    while (System.currentTimeMillis() <= start + 1L) {
      Thread.onSpinWait();
    }
    Loc from = rig.bench.player.location();
    Loc to = from.add(0D, 0D, 0.2D);
    rig.bench.player.moveTo(to);
    rig.bench.adapt.post(new PlayerMoveEvent(rig.bench.player, from, to));
  }

  /** A Brickbat block landing on {@code target} for {@code damage}, as a modded thrown block reports it. */
  private void land(FakeLiving target, double damage) {
    Thrown thrown = new Thrown() {
      @Override
      public EntityRef entity() {
        return target;
      }

      @Override
      public boolean active() {
        return false;
      }

      @Override
      public void recall() {
      }

      @Override
      public void remove() {
      }
    };
    BrickbatHits.moddedHit(rig.bench.player, new ThrownHit(thrown, target, null, target.location(), Vec3.ZERO), FakeItem.of("stone"));
    AbilityDamage.deal(target, damage, rig.bench.player);
  }

  @Test
  void theMultiplierIsOneAtWalkingSpeed() {
    learn(3);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    land(zombie, 4D);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void runningCutsTheThrowWaitAndWalkingKeepsIt() {
    learn(2);
    assertThat(ArchitectBrickbat.throwWait(rig.bench.player, 1_000L)).isEqualTo(1_000L);
    topSpeed();
    assertThat(ArchitectBrickbat.throwWait(rig.bench.player, 1_000L)).isEqualTo(500L);
  }

  @Test
  void theMultiplierAtTopSlipstreamMatchesTheLevel() {
    SkirmishersBrick brick = learn(1);
    topSpeed();
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    land(zombie, 4D);

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-6D));
    assertThat(brick.multiplier(rig.bench.player, 3, false)).isCloseTo(2.5D, within(1.0E-6D));
  }

  @Test
  void aMultipliedHitStopsAtTwentyFour() {
    learn(3);
    topSpeed();
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    land(zombie, 12D);

    assertThat(zombie.damageTaken()).isCloseTo(24D, within(1.0E-6D));
  }

  @Test
  void anAirborneHitRefundsOneCharge() {
    learn(1);
    Skyrunner skyrunner = rig.bench.upgrade("agility", Skyrunner.class, 3);
    rig.bench.player.setOnGround(false);
    skyrunner.setCharges(rig.bench.player, 0, skyrunner.getMidAirCharges(3));
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);

    land(zombie, 2D);

    assertThat(skyrunner.charges.get(rig.bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void refundsStopAtThreePerAirtime() {
    learn(1);
    Skyrunner skyrunner = rig.bench.upgrade("agility", Skyrunner.class, 3);
    int full = skyrunner.getMidAirCharges(3);
    rig.bench.player.setOnGround(false);
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    for (int hit = 0; hit < 3; hit++) {
      skyrunner.setCharges(rig.bench.player, 0, full);
      land(zombie, 1D);
      assertThat(skyrunner.charges.get(rig.bench.player.uuid())).isEqualTo(1);
    }
    skyrunner.setCharges(rig.bench.player, 0, full);

    land(zombie, 1D);

    assertThat(skyrunner.charges.get(rig.bench.player.uuid())).isZero();
  }

  @Test
  void aPlayerTargetIsCappedAtOneAndAHalf() {
    SkirmishersBrick brick = learn(3);
    topSpeed();

    assertThat(brick.multiplier(rig.bench.player, 3, true)).isCloseTo(1.5D, within(1.0E-6D));
    assertThat(brick.multiplier(rig.bench.player, 3, false)).isCloseTo(2.5D, within(1.0E-6D));
  }
}
