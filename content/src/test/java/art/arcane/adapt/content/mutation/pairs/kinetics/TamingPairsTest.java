package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Kinetics leading Taming: Pack Launch, Mounted Lunge and Pack Brace. */
class TamingPairsTest {
  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "taming", SkillTaming.class);
    k.holdMace();
    zombie = k.zombie(0.5D, 6D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void packLaunchThrowsAPetAtTheNearestEnemy() {
    k.learn(AbilitySlot.FIRST, 1, PackLaunch.class);
    FakeLiving wolf = pet(2D, 0.5D);

    k.smash(zombie, 4F);

    assertThat(wolf.velocity().z()).isGreaterThan(0D);
    assertThat(wolf.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void packLaunchNeedsAnEnemy() {
    k.learn(AbilitySlot.FIRST, 1, PackLaunch.class);
    FakeLiving wolf = pet(2D, 0.5D);
    zombie.setDead(true);

    k.smash(zombie, 4F);

    assertThat(wolf.velocity().lengthSquared()).isZero();
  }

  @Test
  void mountedLungeJabCarriesYourOwnHorse() {
    k.learn(AbilitySlot.SECOND, 1, MountedLunge.class);
    FakeLiving horse = pet(0.5D, 0.5D);

    jab(horse, FakeItem.tool("iron_spear", 250).enchant("lunge", 1));

    assertThat(horse.velocity().z()).isCloseTo(1.18D, within(.01D));
    assertThat(horse.velocity().y()).isEqualTo(.1D);
  }

  @Test
  void aClientSteeredHorseReceivesOneImpulseWithoutASecondServerPush() {
    k.learn(AbilitySlot.SECOND, 3, MountedLunge.class);
    FakeLiving horse = pet(.5D, .5D);
    k.bench.player.holding(FakeItem.tool("iron_spear", 250).enchant("lunge", 3));
    FakePlayer rider = spy(k.bench.player);
    horse.addPassenger(rider);
    doReturn(true).when(rider).sendMountMotion(eq(horse), any(Vec3.class));

    k.bench.adapt.post(new PlayerAnimationEvent(rider, PlayerAnimationEvent.Animation.ARM_SWING));
    k.bench.advance(2);

    var impulse = org.mockito.ArgumentCaptor.forClass(Vec3.class);
    verify(rider).sendMountMotion(eq(horse), impulse.capture());
    assertThat(impulse.getValue().z()).isCloseTo(2.36D, within(.01D));
    assertThat(impulse.getValue().y()).isEqualTo(.1D);
    assertThat(horse.velocity().lengthSquared()).isZero();
  }

  @Test
  void aCancelledJabCannotDash() {
    k.learn(AbilitySlot.SECOND, 3, MountedLunge.class);
    FakeLiving horse = pet(.5D, .5D);
    k.bench.player.holding(FakeItem.tool("iron_spear", 250).enchant("lunge", 3));
    horse.addPassenger(k.bench.player);
    var event = new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING);
    event.setCancelled(true);
    k.bench.adapt.post(event);
    k.bench.advance(1);
    assertThat(horse.velocity().lengthSquared()).isZero();
  }

  @Test
  void mountedLungeNeedsALungeSpear() {
    k.learn(AbilitySlot.SECOND, 1, MountedLunge.class);
    FakeLiving horse = pet(0.5D, 0.5D);

    jab(horse, FakeItem.tool("iron_spear", 250));

    assertThat(horse.velocity().lengthSquared()).isZero();
  }

  @Test
  void mountedLungeLeavesAStrangersHorse() {
    k.learn(AbilitySlot.SECOND, 1, MountedLunge.class);
    FakeLiving horse = pet(0.5D, 0.5D);
    horse.setTameOwner(null);

    jab(horse, FakeItem.tool("iron_spear", 250).enchant("lunge", 1));

    assertThat(horse.velocity().lengthSquared()).isZero();
  }

  @Test
  void packBraceSharesQuakeGuardsBraceWithPetsInReach() {
    PackBrace brace = k.learn(AbilitySlot.THIRD, 1, PackBrace.class);
    FakeLiving near = pet(3D, 0.5D);
    FakeLiving far = pet(0.5D, 9D);

    k.smash(zombie, 4F);

    assertThat(near.modifier(Attributes.KNOCKBACK_RESISTANCE, key(brace))).isNotNull();
    assertThat(far.modifier(Attributes.KNOCKBACK_RESISTANCE, key(brace))).isNull();
  }

  private void jab(FakeLiving mount, FakeItem spear) {
    k.bench.player.holding(spear);
    mount.addPassenger(k.bench.player);
    k.bench.adapt.post(new PlayerAnimationEvent(k.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
    k.bench.advance(1);
  }

  private Id key(PackBrace brace) {
    return AdaptAttributeService.get().modifierKey(brace.getId().toString(), "pack-kb");
  }

  private FakeLiving pet(double x, double z) {
    FakeLiving wolf = new FakeLiving(Id.minecraft("wolf"), new Loc(k.bench.world, x, SignatureBench.Y, z));
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(k.bench.player.uuid());
    return k.bench.world.add(wolf);
  }
}
