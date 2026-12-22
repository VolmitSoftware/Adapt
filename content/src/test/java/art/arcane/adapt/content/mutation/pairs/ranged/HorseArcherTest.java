package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

/** Ranged leading Taming, second ability: Horse Archer arrows hit harder the faster your own horse runs. */
class HorseArcherTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakePlayer rider;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillTaming.class));
    new Archery(bench);
    rider = spy(bench.player);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 12.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void atFullGallopTheTopLevelAddsItsWholeBonus() {
    bench.ability("ranged", "taming", AbilitySlot.SECOND, 3);
    doReturn(horseOf("horse", new Vec3(0.6D, 0D, 0D))).when(rider).vehicle();

    assertThat(hit(shoot()).damage()).isCloseTo(10D * 1.35D, within(1.0E-9D));
  }

  @Test
  void aPlayerSteeredGallopWithNoServerVelocityIsReadFromTheGroundCovered() {
    bench.ability("ranged", "taming", AbilitySlot.SECOND, 3);
    HorseArcher archer = bench.handler("ranged", "taming", AbilitySlot.SECOND, HorseArcher.class);
    RangedMob horse = horseOf("horse", Vec3.ZERO);
    doReturn(horse).when(rider).vehicle();
    // The runtime ticker runs on wall-clock time; on a slow run it would resample the horse inside the advance.
    bench.adapt.core().getTicker().clear();
    archer.sample(rider);

    bench.advance(5);
    horse.moveTo(horse.location().add(3D, 0D, 0D));

    assertThat(hit(shoot()).damage()).isCloseTo(10D * 1.35D, within(1.0E-9D));
  }

  @Test
  void atHalfSpeedTheFirstLevelAddsHalfItsBonus() {
    bench.ability("ranged", "taming", AbilitySlot.SECOND, 1);
    doReturn(horseOf("horse", new Vec3(0.25D, 0D, 0D))).when(rider).vehicle();

    assertThat(hit(shoot()).damage()).isCloseTo(10D * 1.075D, within(1.0E-9D));
  }

  @Test
  void aStandingOrStrangeMountAddsNothing() {
    bench.ability("ranged", "taming", AbilitySlot.SECOND, 3);
    doReturn(horseOf("horse", Vec3.ZERO)).when(rider).vehicle();
    assertThat(hit(shoot()).damage()).isEqualTo(10D);

    doReturn(horseOf("pig", new Vec3(0.6D, 0D, 0D))).when(rider).vehicle();
    assertThat(hit(shoot()).damage()).isEqualTo(10D);
  }

  private RangedMob horseOf(String type, Vec3 velocity) {
    RangedMob mount = RangedMob.animal(bench.platform, Id.minecraft(type), 0.5D, 0.5D);
    mount.setTameOwner(bench.player.uuid());
    mount.setVelocity(velocity);
    return mount;
  }

  private FakeProjectile shoot() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(ArrowShots.ARROW, bench.player.eyeLocation()));
    arrow.setShooter(rider);
    arrow.setVelocity(new Vec3(0D, 0D, 3D));
    bench.adapt.post(new EntityShootBowEvent(rider, new FakeItem(ArrowShots.BOW, 1), new FakeItem(ArrowShots.ARROW, 1),
        arrow, Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  private EntityDamageByEntityEvent hit(FakeProjectile arrow) {
    return bench.adapt.post(new EntityDamageByEntityEvent(zombie, arrow, rider, DamageCause.PROJECTILE, ArrowShots.ARROW,
        10D, false, FinalDamage.IDENTITY));
  }
}
