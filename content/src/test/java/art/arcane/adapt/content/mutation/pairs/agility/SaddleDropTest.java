package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/** Agility leading Taming, first ability: Saddle Drop lands you in the saddle of your saddled mount. */
class SaddleDropTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void fallingOntoYourHorseSeatsYou() {
    learn(1);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 0.5D, 0.5D, -2.6D));

    drop();

    assertThat(horse.passengers()).contains(bench.player);
    assertThat(horse.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(60);
  }

  @Test
  void someoneElsesHorseIsLeftAlone() {
    learn(3);
    AgilityMob horse = saddled(mount("horse", UUID.randomUUID(), 0.5D, 0.5D, -2.6D));

    drop();

    assertThat(horse.passengers()).isEmpty();
  }

  @Test
  void sprintJumpingAtYourHorseSeatsYou() {
    learn(1);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 1.7D, 0.5D, -1.6D));

    leap(new Vec3(0.3D, 0.2D, 0D), true);

    assertThat(horse.passengers()).as("no fall is needed any more").contains(bench.player);
  }

  @Test
  void sprintJumpingPastAnUnsaddledPigIsPlain() {
    learn(3);
    AgilityMob pig = mount("pig", null, 1.3D, 0.5D, -1.6D);

    leap(new Vec3(0.3D, 0.2D, 0D), true);

    assertThat(pig.passengers()).isEmpty();
  }

  @Test
  void fallingOntoAnUnsaddledHorseIsPlain() {
    learn(3);
    AgilityMob horse = mount("horse", bench.player.uuid(), 0.5D, 0.5D, -2.6D);

    drop();

    assertThat(horse.passengers()).isEmpty();
  }

  @Test
  void sprintJumpingAlongsideYourHorseIsPlain() {
    learn(3);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 0.5D, 1.5D, -1.6D));
    double angle = Math.toRadians(80D);

    leap(new Vec3(0.3D * Math.sin(angle), 0.2D, 0.3D * Math.cos(angle)), true);

    assertThat(horse.passengers()).isEmpty();
  }

  @Test
  void jumpingBesideYourHorseWithoutRunningIsPlain() {
    learn(3);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 1.5D, 0.5D, -1.6D));

    leap(new Vec3(-0.1D, 0.2D, 0D), false);

    assertThat(horse.passengers()).isEmpty();
  }

  @Test
  void theSaddleWaitsOutItsCooldown() {
    learn(3);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 1.7D, 0.5D, -1.6D));
    leap(new Vec3(0.3D, 0.2D, 0D), true);
    horse.eject();
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));

    leap(new Vec3(0.3D, 0.2D, 0D), true);

    assertThat(horse.passengers()).isEmpty();
  }

  @Test
  void aPigMountPlaysPigSoundsAndTheCueRidesTheMount() {
    learn(1);
    AgilityMob pig = saddled(mount("pig", bench.player.uuid(), 0.5D, 0.5D, -2.6D));
    AgilityEffects effects = AgilityEffects.watch(bench);

    drop();

    assertThat(effects.cues("saddle_drop")).singleElement().satisfies((AdaptEffectEvent cue) -> {
      assertThat(cue.entity()).isSameAs(pig);
      assertThat(cue.args().id("mount", null)).isEqualTo(Id.minecraft("pig"));
      assertThat(cue.args().id("floor", null)).isNotNull();
    });
    assertThat(bench.platform.fx().sounds()).noneMatch((RecordingFx.Sound s) -> s.sound().path().startsWith("entity.horse"));
    assertThat(pig.effect(Id.minecraft("speed")).particles()).isFalse();
  }

  @Test
  void aMountedDashUsesItsOwnRechargingReserve() {
    learn(1);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 0.5D, 0.5D, 0D));
    horse.addPassenger(bench.player);
    assertThat(swap()).isTrue();
    assertThat(horse.velocity().z()).isPositive();
    assertThat(horse.hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(swap()).isTrue();
    assertThat(swap()).isFalse();
    bench.advance(79);
    assertThat(swap()).isFalse();
    bench.advance(1);
    assertThat(swap()).isTrue();
    assertThat(swap()).isFalse();
  }

  @Test
  void aSteeredHorseGetsTheDashThroughItsRidersClient() {
    learn(1);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 0.5D, 0.5D, 0D));
    FakePlayer rider = spy(bench.player);
    horse.addPassenger(rider);
    doReturn(horse).when(rider).vehicle();
    doReturn(true).when(rider).sendMountMotion(eq(horse), any(Vec3.class));

    bench.adapt.post(new PlayerSwapHandItemsEvent(rider, FakeItem.empty(), FakeItem.empty()));

    ArgumentCaptor<Vec3> dash = ArgumentCaptor.forClass(Vec3.class);
    verify(rider).sendMountMotion(eq(horse), dash.capture());
    assertThat(dash.getValue().z()).isGreaterThan(1D);
    assertThat(dash.getValue().y()).isGreaterThanOrEqualTo(0.32D);
    assertThat(horse.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void borrowedMountAndObstacleKeepTheChargeAndAllowNormalSwaps() {
    learn(3);
    AgilityMob horse = saddled(mount("horse", UUID.randomUUID(), 0.5D, 0.5D, 0D));
    horse.addPassenger(bench.player);
    assertThat(swap()).isFalse();
    horse.setTameOwner(bench.player.uuid());
    for (int y = 0; y < 3; y++) {
      bench.world.set(0, SignatureBench.Y + y, 1, "stone");
    }
    assertThat(swap()).isFalse();
    assertThat(horse.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void untouchableLimitsTheSafeLandingOfYourMount() {
    learn(1);
    AgilityMob horse = saddled(mount("horse", bench.player.uuid(), 0.5D, 0.5D, 0D));
    horse.addPassenger(bench.player);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
    assertThat(fall(horse, 12)).isTrue();
    assertThat(fall(horse, 13)).isFalse();
  }

  private boolean fall(AgilityMob horse, int blocks) {
    horse.setFallDistance(blocks);
    return bench.adapt.post(new EntityDamageEvent(horse, DamageCause.FALL, Id.minecraft("fall"),
        blocks - 3D, FinalDamage.IDENTITY)).isCancelled();
  }

  private boolean swap() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, FakeItem.empty(), FakeItem.empty())).isCancelled();
  }

  private AgilityMob mount(String type, UUID owner, double x, double z, double drop) {
    AgilityMob mount = AgilityMob.at(bench, type, x, z);
    mount.trait(EntityTrait.VEHICLE);
    if (owner != null) {
      mount.trait(EntityTrait.TAMEABLE);
      mount.setTameOwner(owner);
    }
    mount.moveTo(mount.location().add(0D, drop, 0D));
    return mount;
  }

  private static AgilityMob saddled(AgilityMob mount) {
    mount.setEquipment(EquipmentSlot.SADDLE, FakeItem.of("saddle"));
    return mount;
  }

  private void drop() {
    bench.player.setOnGround(false);
    bench.player.setFallDistance(5F);
    bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));
    AgilityParents.move(bench);
  }

  /** The run reaches the server only as the client's move; a player's server velocity never includes walking. */
  private void leap(Vec3 run, boolean sprinting) {
    bench.player.setSprinting(sprinting);
    bench.player.setOnGround(false);
    bench.player.setFallDistance(0F);
    bench.player.setVelocity(new Vec3(0D, -0.08D, 0D));
    bench.player.setMovement(run);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "taming", AbilitySlot.FIRST, level);
  }
}
