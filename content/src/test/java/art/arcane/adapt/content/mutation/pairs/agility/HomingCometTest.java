package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Kinetics, third ability: Homing Comet bends a Comet dive onto the nearest creature below. */
class HomingCometTest {
  private static final double TOP = SignatureBench.Y + 20D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theDiveSteersTowardTheCreatureBelow() {
    learn(1);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    startDive(0.5D, 0.5D);

    dive(4);

    assertThat(bench.player.velocity().x()).isGreaterThan(0D);
    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void steeringIsCappedPerTick() {
    learn(3);
    AgilityMob.at(bench, "zombie", 6.5D, 0.5D);
    startDive(0.5D, 0.5D);

    dive(5);

    double sideways = Math.hypot(bench.player.velocity().x(), bench.player.velocity().z());
    assertThat(sideways).isCloseTo(0.25D, within(1.0E-6D));
  }

  @Test
  void aCreatureOutsideTheConeIsNotLocked() {
    learn(1);
    AgilityMob.at(bench, "zombie", 15.5D, 0.5D);
    startDive(0.5D, 0.5D);

    dive(5);

    assertThat(bench.player.velocity().x()).isZero();
  }

  @Test
  void theTopLevelReachesWiderThanTheFirst() {
    learn(1);
    AgilityMob.at(bench, "zombie", 8.5D, 0.5D);
    startDive(0.5D, 0.5D);
    dive(5);
    assertThat(bench.player.velocity().x()).isZero();

    stop();
    start();
    learn(3);
    AgilityMob.at(bench, "zombie", 8.5D, 0.5D);
    startDive(0.5D, 0.5D);
    dive(5);

    assertThat(bench.player.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void aPlayerIsLockedOnlyInsideTwoBlocks() {
    learn(3);
    FakePlayer near = bench.world.add(new FakePlayer("Near", new Loc(bench.world, 3.5D, SignatureBench.Y, 0.5D)));
    bench.platform.host().track(near);
    startDive(0.5D, 0.5D);

    dive(4);

    assertThat(bench.player.velocity().x()).isZero();

    near.moveTo(new Loc(bench.world, 1.5D, SignatureBench.Y, 0.5D));
    dive(4);

    assertThat(bench.player.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void ownPetsAndVillagersAreNotLocked() {
    learn(3);
    AgilityMob wolf = AgilityMob.at(bench, "wolf", 2.5D, 0.5D);
    wolf.setTameOwner(bench.player.uuid());
    AgilityMob.at(bench, "villager", 1.5D, 0.5D);
    AgilityMob.at(bench, "zombie", -9.5D, 0.5D);
    startDive(0.5D, 0.5D);

    dive(5);

    assertThat(bench.player.velocity().x()).isLessThan(0D);
  }

  @Test
  void aDiveWithoutAMaceIsLeftAlone() {
    learn(3);
    AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    startDive(0.5D, 0.5D);
    bench.player.holding(FakeItem.empty());

    dive(4);

    assertThat(bench.player.velocity().x()).isZero();
  }

  @Test
  void landingEndsTheLock() {
    learn(3);
    AgilityMob.at(bench, "zombie", 3.5D, 0.5D);
    startDive(0.5D, 0.5D);
    dive(4);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    bench.player.setOnGround(false);
    bench.player.setVelocity(Vec3.ZERO);

    AgilityParents.move(bench);

    assertThat(bench.player.velocity().x()).isZero();
  }

  private void startDive(double x, double z) {
    bench.player.holding(FakeItem.of("mace"));
    bench.player.setOnGround(false);
    bench.player.setSneaking(true);
    bench.player.moveTo(new Loc(bench.world, x, TOP, z));
    bench.player.setVelocity(Vec3.ZERO);
  }

  private void dive(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      Loc from = bench.player.location();
      Loc to = from.add(0D, -0.5D, 0D);
      bench.player.moveTo(to);
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
      Vec3 now = bench.player.velocity();
      if (now.y() == 0D) {
        bench.player.setVelocity(new Vec3(now.x(), -0.5D, now.z()));
      }
    }
  }

  private void learn(int level) {
    bench.ability("agility", "kinetics", AbilitySlot.THIRD, level);
    bench.upgrade("kinetics", Comet.class, 1);
  }
}
