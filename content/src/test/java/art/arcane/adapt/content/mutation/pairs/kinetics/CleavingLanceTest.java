package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Axes, third ability: Cleaving Lance. */
class CleavingLanceTest {
  private static final double HIT = 8D;

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving primary;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "axes", SkillAxes.class);
    k.holdSpear();
    primary = k.zombie(0.5D, 2D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aRunningSpearHitCleavesTheCreatureBehindAndSundersIt() {
    k.learn(AbilitySlot.THIRD, 1, CleavingLance.class);
    FakeLiving behind = k.zombie(1.5D, 3D);

    charge();

    assertThat(behind.damageTaken()).isCloseTo(HIT * 0.5D, within(1.0E-6D));
    assertThat(AxeSunder.stacks(behind)).isEqualTo(1);
    assertThat(primary.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesDeeperAndSharesMore() {
    k.learn(AbilitySlot.THIRD, 3, CleavingLance.class);
    FakeLiving deep = k.zombie(0.5D, 4.8D);

    charge();

    assertThat(deep.damageTaken()).isCloseTo(HIT * 0.8D, within(1.0E-6D));
  }

  @Test
  void theFirstLevelDoesNotReachFiveBlocks() {
    k.learn(AbilitySlot.THIRD, 1, CleavingLance.class);
    FakeLiving deep = k.zombie(0.5D, 4.8D);

    charge();

    assertThat(deep.damageTaken()).isZero();
  }

  @Test
  void aStandingHitDoesNotCleave() {
    k.learn(AbilitySlot.THIRD, 3, CleavingLance.class);
    FakeLiving behind = k.zombie(1.5D, 3D);

    k.bench.kit.hit(k.bench.player, primary, HIT, false);
    k.bench.advance(1);

    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void theConeIsNinetyDegreesAndSkipsYourPets() {
    k.learn(AbilitySlot.THIRD, 3, CleavingLance.class);
    FakeLiving inside = k.zombie(2.3D, 2.6D);
    FakeLiving outside = k.zombie(3.0D, 2.4D);
    FakeLiving side = k.zombie(3.5D, 0.5D);
    FakeLiving pet = k.bench.world.add(new FakeLiving(Id.minecraft("wolf"), new Loc(k.bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    pet.trait(EntityTrait.TAMEABLE);
    pet.setTameOwner(k.bench.player.uuid());

    charge();

    assertThat(inside.damageTaken()).isPositive();
    assertThat(outside.damageTaken()).isZero();
    assertThat(side.damageTaken()).isZero();
    assertThat(pet.damageTaken()).isZero();
  }

  private void charge() {
    move(0.5D);
    move(0.5D);
    k.bench.kit.hit(k.bench.player, primary, HIT, false);
    k.bench.advance(1);
  }

  private void move(double dz) {
    Loc at = k.bench.player.location();
    k.bench.adapt.post(new PlayerMoveEvent(k.bench.player, at.add(0D, 0D, -dz), at));
  }
}
