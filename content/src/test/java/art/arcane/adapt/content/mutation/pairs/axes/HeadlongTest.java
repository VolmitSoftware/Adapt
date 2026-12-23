package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Agility, third ability: Headlong turns a dash at a creature into a full-charge arrival swing. */
class HeadlongTest {
  private static final double AXE_DAMAGE = 8D;

  @TempDir
  Path data;

  private AxesAgilityRig rig;

  @BeforeEach
  void start() {
    rig = new AxesAgilityRig(data);
    rig.player.setAttributeBase(Attributes.ATTACK_DAMAGE, AXE_DAMAGE);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aDashEndingWithinThreeBlocksOfACreatureInTheConeLandsOneHit() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    FakeLiving zombie = zombieAt(0.5D, 6.5D);

    rig.dash();
    closeIn();
    double first = zombie.damageTaken();
    rig.move(0.5D);

    assertThat(first).isCloseTo(AXE_DAMAGE * 1.2D, within(1.0E-6D));
    assertThat(zombie.damageTaken()).isEqualTo(first);
    assertThat(rig.player.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(AXE_DAMAGE, within(1.0E-9D));
  }

  @Test
  void theTopLevelArrivesHarder() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 3);
    FakeLiving zombie = zombieAt(0.5D, 6.5D);

    rig.dash();
    closeIn();

    assertThat(zombie.damageTaken()).isCloseTo(AXE_DAMAGE * 1.4D, within(1.0E-6D));
  }

  @Test
  void theArrivalHitsAtFullStrengthWhereTheServerCannotRefillTheSwing() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    rig.player.attackStrength(0.1F, false);
    FakeLiving zombie = zombieAt(0.5D, 6.5D);

    rig.dash();
    closeIn();

    assertThat(zombie.damageTaken()).isCloseTo(9D * 1.2D, within(1.0E-6D));
  }

  @Test
  void noHitWhenNoCreatureIsInTheCone() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    FakeLiving aside = zombieAt(2.5D, 5.5D);

    rig.dash();
    closeIn();

    assertThat(aside.damageTaken()).isZero();
  }

  @Test
  void aCreatureLeftBeyondReachTakesNoHit() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    FakeLiving zombie = zombieAt(0.5D, 9.5D);

    rig.dash();
    rig.move(1D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void anAxeKillInTheAirRefundsExactlyOneSkyrunnerChargeNeverAboveItsMaximum() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    Skyrunner sky = rig.skyrunner(1);
    sky.setCharges(rig.player, 0, 1);

    rig.axes.kill(zombieAt(0.5D, 2.5D));
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);

    rig.axes.bench.handler("axes", "agility", AbilitySlot.THIRD, Headlong.class).getConfig().refundIntervalMillisByLevel =
        new long[]{0L, 0L, 0L};
    rig.axes.kill(zombieAt(0.5D, 3.5D));
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);
  }

  @Test
  void aKillOnTheGroundRefundsNothing() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    Skyrunner sky = rig.skyrunner(1);
    sky.setCharges(rig.player, 0, 1);
    rig.player.setOnGround(true);

    rig.axes.kill(zombieAt(0.5D, 2.5D));

    assertThat(sky.charges.get(rig.player.uuid())).isZero();
  }

  @Test
  void theRefundRespectsItsInterval() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    Skyrunner sky = rig.skyrunner(1);
    sky.setCharges(rig.player, 0, 1);

    rig.axes.kill(zombieAt(0.5D, 2.5D));
    sky.setCharges(rig.player, 0, 1);
    rig.axes.kill(zombieAt(0.5D, 3.5D));

    assertThat(sky.charges.get(rig.player.uuid())).isZero();
  }

  @Test
  void aFarmedKillRefundsNothing() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    Skyrunner sky = rig.skyrunner(1);
    sky.setCharges(rig.player, 0, 1);
    FakeLiving farmed = zombieAt(0.5D, 2.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    rig.axes.kill(farmed);

    assertThat(sky.charges.get(rig.player.uuid())).isZero();
  }

  @Test
  void theArrivalHitHonoursPvpOff() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    FakePlayer rival = rig.axes.bench.platform.player("Rival", 0.5D, 61D, 6.5D);

    AxesAgilityRig.withoutPvp(() -> {
      rig.dash();
      closeIn();
    });

    assertThat(rival.damageTaken()).isZero();
  }

  @Test
  void aSneakingClickThrowsAndAPlainClickDashes() {
    rig.axes.bench.ability("axes", "agility", AbilitySlot.THIRD, 1);
    rig.axes.bench.upgrade("axes", Worldsplitter.class, 1);
    Skyrunner sky = rig.skyrunner(1);

    rig.click();
    assertThat(rig.thrownAxe()).isNull();
    assertThat(sky.charges.get(rig.player.uuid())).isZero();

    sky.setCharges(rig.player, 1, 1);
    rig.player.setSneaking(true);
    rig.click();
    assertThat(rig.thrownAxe()).isNotNull();
    assertThat(sky.charges.get(rig.player.uuid())).isEqualTo(1);
  }

  /** Two dash ticks toward +z that end three blocks short of z 6.5. */
  private void closeIn() {
    rig.move(1.5D);
    rig.move(1.5D);
  }

  private FakeLiving zombieAt(double x, double z) {
    return MutationKit.zombie(rig.axes.bench.world, x, 61D, z);
  }
}
