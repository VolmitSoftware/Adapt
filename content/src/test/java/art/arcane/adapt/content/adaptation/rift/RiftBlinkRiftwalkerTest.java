package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Riftwalker: a masterworked Rift Blink holds charges, spares its player and strikes the line it crossed. */
class RiftBlinkRiftwalkerTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftBlink blink;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Blinker", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    blink = (RiftBlink) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftBlink.ID);
    profile.getData().getSkillLine("rift").setAdaptation(blink, blink.getMaxLevel());
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedBlinkHoldsThreeCharges() throws Exception {
    profile.getData().addMasterwork(SkillRift.ID);

    spend();
    spend();
    assertThat(onCooldown()).isFalse();

    spend();
    assertThat(onCooldown()).isTrue();
  }

  @Test
  void anUnmasterworkedBlinkWaitsAfterOne() throws Exception {
    spend();

    assertThat(onCooldown()).isTrue();
  }

  @Test
  void thePredictedBlinkWaitsOnlyAShortGapWhileChargesRemain() throws Exception {
    double plain = kernelCooldown();
    profile.getData().addMasterwork(SkillRift.ID);

    assertThat(kernelCooldown()).isLessThan(plain);
    spend();
    spend();
    assertThat(kernelCooldown()).isGreaterThan(4D);
  }

  @Test
  void aMasterworkedBlinkNeverHurtsItsPlayer() throws Exception {
    assertThat(selfDamage()).isGreaterThan(0D);
    profile.getData().addMasterwork(SkillRift.ID);

    assertThat(selfDamage()).isZero();
  }

  @Test
  void creaturesOnTheLineTakeDamageAndGlow() throws Exception {
    profile.getData().addMasterwork(SkillRift.ID);
    FakeLiving crossed = zombie(4.5D, 0.5D);
    FakeLiving aside = zombie(4.5D, 6.5D);

    strike(new Loc(platform.world(), 8.5D, 64D, 0.5D));
    platform.scheduler().advance(2);

    assertThat(crossed.damageTaken()).isEqualTo(4D);
    assertThat(crossed.hasEffect(Id.minecraft("glowing"))).isTrue();
    assertThat(aside.damageTaken()).isZero();
  }

  @Test
  void theLineStrikesNothingWithoutMasterwork() throws Exception {
    FakeLiving crossed = zombie(4.5D, 0.5D);

    strike(new Loc(platform.world(), 8.5D, 64D, 0.5D));
    platform.scheduler().advance(2);

    assertThat(crossed.damageTaken()).isZero();
  }

  @Test
  void aCreatureOnTheLineGlowsForThreeSeconds() throws Exception {
    profile.getData().addMasterwork(SkillRift.ID);
    FakeLiving crossed = zombie(4.5D, 0.5D);

    strike(new Loc(platform.world(), 8.5D, 64D, 0.5D));
    platform.scheduler().advance(2);

    assertThat(crossed.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(60);
  }

  @Test
  void aSpentChargeComesBackOneCooldownLater() throws Exception {
    blink.getConfig().cooldownMillis = 100;
    profile.getData().addMasterwork(SkillRift.ID);
    spend();
    spend();
    spend();
    assertThat(onCooldown()).isTrue();

    Thread.sleep(200L);

    assertThat(onCooldown()).isFalse();
  }

  @Test
  void aMasterworkedBlinkLandsUnhurtAndStrikesWhatItCrossed() throws Exception {
    profile.getData().addMasterwork(SkillRift.ID);
    floor();
    FakeLiving crossed = zombie(4.5D, 0.5D);

    blinkEast();

    assertThat(player.location().x()).isGreaterThan(6D);
    assertThat(player.damageTaken()).isZero();
    assertThat(crossed.damageTaken()).isEqualTo(4D);
  }

  @Test
  void anUnmasterworkedBlinkCostsHealthAndStrikesNothing() throws Exception {
    floor();
    FakeLiving crossed = zombie(4.5D, 0.5D);

    blinkEast();

    assertThat(player.location().x()).isGreaterThan(6D);
    assertThat(player.damageTaken()).isPositive();
    assertThat(crossed.damageTaken()).isZero();
  }

  private void floor() {
    for (int x = -2; x <= 48; x++) {
      for (int z = -3; z <= 3; z++) {
        platform.world().set(x, 63, z, "stone");
      }
    }
  }

  private void blinkEast() throws Exception {
    Method attempt = RiftBlink.class.getDeclaredMethod("attemptBlink", PlayerRef.class, Vec3.class, EntityDamageByEntityEvent.class);
    attempt.setAccessible(true);
    attempt.invoke(blink, player, new Vec3(1D, 0D, 0D), null);
    platform.scheduler().advance(3);
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 64D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }

  private void spend() throws Exception {
    Method spend = RiftBlink.class.getDeclaredMethod("spendBlink", PlayerRef.class);
    spend.setAccessible(true);
    spend.invoke(blink, player);
  }

  private boolean onCooldown() throws Exception {
    Method cooldown = RiftBlink.class.getDeclaredMethod("isOnCooldown", PlayerRef.class);
    cooldown.setAccessible(true);
    return (boolean) cooldown.invoke(blink, player);
  }

  private double selfDamage() throws Exception {
    Method damage = RiftBlink.class.getDeclaredMethod("selfDamage", PlayerRef.class);
    damage.setAccessible(true);
    return (double) damage.invoke(blink, player);
  }

  private void strike(Loc arrival) throws Exception {
    Method strike = RiftBlink.class.getDeclaredMethod("strikeLine", PlayerRef.class, Loc.class, Loc.class);
    strike.setAccessible(true);
    strike.invoke(blink, player, player.location(), arrival);
  }

  private double kernelCooldown() throws Exception {
    Method tuning = RiftBlink.class.getDeclaredMethod("kernelTuning", PlayerRef.class);
    tuning.setAccessible(true);
    return ((MotionTuning) tuning.invoke(blink, player)).scalar(RiftBlinkKernel.COOLDOWN, 0D);
  }
}
