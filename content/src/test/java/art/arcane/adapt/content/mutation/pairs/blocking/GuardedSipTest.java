package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeUseTimes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Brewing, first ability: Guarded Sip drinks fast behind a blocking shield and sends potions back. */
class GuardedSipTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private ShieldBench shield;
  private FakeUseTimes useTimes;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
    useTimes = FakeUseTimes.install();
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    shield.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 1800, 0));
    shield.bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
  }

  @AfterEach
  void stop() {
    useTimes.close();
    shield.close();
  }

  @Test
  void aDrinkGoesDownInHalfTheTimeAtTheFirstLevel() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);

    sip();

    assertThat(useTimes.useRemaining(shield.bench.player)).isEqualTo(16);
  }

  @Test
  void theDrinkGetsFasterWithLevel() {
    shield.ability(AbilitySlot.FIRST, 3, GuardedSip.class);

    sip();

    assertThat(useTimes.useRemaining(shield.bench.player)).isEqualTo(6);
  }

  @Test
  void aHitFromTheFrontWhileDrinkingIsBlockedOnTheShield() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    sip();
    FakeLiving zombie = shield.zombie(0.5D, 2D);

    EntityDamageByEntityEvent hit = shield.struck(zombie, 5D);
    shield.bench.advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(5);
  }

  @Test
  void aHitFromBehindWhileDrinkingLandsNormally() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    sip();

    assertThat(shield.struck(shield.zombie(0.5D, -2D), 5D).isCancelled()).isFalse();
  }

  @Test
  void anAxeHitGetsThroughAndDisablesTheShield() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    sip();
    FakeLiving brute = shield.zombie(0.5D, 2D);
    brute.setEquipment(EquipmentSlot.MAIN_HAND, FakeItem.tool("iron_axe", 250));

    assertThat(shield.struck(brute, 5D).isCancelled()).isFalse();
    assertThat(shield.bench.player.hasCooldown(Id.minecraft("shield"))).isTrue();
  }

  @Test
  void aHitIsNotBlockedWhenNotDrinking() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    shield.shield();

    assertThat(shield.struck(shield.zombie(0.5D, 2D), 5D).isCancelled()).isFalse();
  }

  @Test
  void aHarmfulSplashGoesBackStillThrownByItsThrower() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    FakeLiving witch = shield.zombie(0.5D, 8D);
    FakeProjectile potion = thrown("splash_potion", "poison", witch);

    ProjectileHitEvent hit = caught(potion);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(potion.isValid()).isTrue();
    assertThat(potion.shooter()).isSameAs(witch);
    assertThat(potion.velocity().z()).isGreaterThan(0D);
    assertThat(shield.bench.player.hasEffect(POISON)).isFalse();
  }

  @Test
  void aHelpfulSplashIsTakenInWholeOnce() {
    shield.ability(AbilitySlot.FIRST, 1, GuardedSip.class);
    FakeProjectile potion = thrown("splash_potion", "swiftness", shield.zombie(0.5D, 8D));

    assertThat(caught(potion).isCancelled()).isTrue();
    assertThat(shield.bench.player.effect(SPEED).durationTicks()).isEqualTo(1800);
    shield.bench.player.removeEffect(SPEED);
    caught(potion);

    assertThat(potion.isValid()).isFalse();
    assertThat(shield.bench.player.hasEffect(SPEED)).isFalse();
  }

  private void sip() {
    FakeItem potion = FakeItem.of("potion");
    potion.setPotionContents(PotionContents.of(Id.minecraft("swiftness")));
    shield.shield();
    shield.bench.player.inventory().setMainHand(potion);
    shield.bench.player.setActiveItem(potion);
    shield.bench.adapt.post(new PlayerInteractEvent(shield.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        potion, null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private FakeProjectile thrown(String type, String potion, FakeLiving thrower) {
    FakeProjectile thrown = shield.bench.world.add(new FakeProjectile(Id.minecraft(type),
        new Loc(shield.bench.world, 0.5D, SignatureBench.Y + 1D, 1.5D)));
    thrown.setShooter(thrower);
    thrown.setVelocity(new Vec3(0, 0, -0.5D));
    FakeItem item = FakeItem.of(type);
    item.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    thrown.setItem(item);
    return thrown;
  }

  private ProjectileHitEvent caught(FakeProjectile potion) {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new ProjectileHitEvent(potion, shield.bench.player, null, null));
  }
}
