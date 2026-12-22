package art.arcane.adapt.content.adaptation.kinetics.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMassShift;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks Comet, Lancer and Featherweight expose to pair abilities. */
class KineticsUpgradeHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("UpgradeHooks", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    mutate();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void cometReportsItsDiveAndHoldLiftsItForAWhile() {
    Comet comet = learn(Comet.class, 1);
    player.holding(FakeItem.tool("mace", 500));
    player.setOnGround(false);
    player.setSneaking(true);
    player.setVelocity(new Vec3(0D, -0.5D, 0D));

    fallStep();
    boolean dove = comet.diving(player);
    comet.hold(player, 5);
    boolean liftedAtOnce = comet.diving(player);
    fallStep();
    boolean stillLifted = comet.diving(player);

    assertThat(dove).isTrue();
    assertThat(liftedAtOnce).isFalse();
    assertThat(stillLifted).isFalse();
  }

  @Test
  void cometSmashListenersHearALandedMaceSmash() {
    learn(Comet.class, 1);
    player.holding(FakeItem.tool("mace", 500));
    FakeLiving target = zombie(1.5D);
    List<LivingRef> heard = new ArrayList<>();
    Subscription subscription = Comet.onSmash((PlayerRef p, LivingRef living) -> heard.add(living));
    try {
      adapt.post(new EntityAttemptSmashAttackEvent(player, target, player.inventory().mainHand(), true, UseResult.DEFAULT));

      assertThat(heard).containsExactly(target);
    } finally {
      subscription.cancel();
    }
  }

  @Test
  void cometsCallableShockwaveDealsItsDamagePlusTheBonusOncePerRecharge() {
    Comet comet = learn(Comet.class, 1);
    FakeLiving bystander = armored(3D);

    comet.shockwave(player, player.location(), 5D, 1D);
    platform.scheduler().advance(2);
    comet.shockwave(player, player.location(), 5D, 1D);
    platform.scheduler().advance(2);

    assertThat(bystander.damageTaken()).isCloseTo(comet.getWaveDamage(1) + 1D, within(1.0E-9D));
    assertThat(bystander.attributeValue(Attributes.ARMOR)).isCloseTo(10D - comet.getArmorShred(1), within(1.0E-9D));
    assertThat(bystander.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void shockwaveModifiersScaleTheSmashWave() {
    Comet comet = learn(Comet.class, 1);
    player.holding(FakeItem.tool("mace", 500));
    player.setFallDistance(6F);
    FakeLiving target = zombie(1.5D);
    FakeLiving bystander = zombie(4D);
    Subscription subscription = Comet.shockwaveModifier(new Comet.ShockwaveModifier() {
      @Override
      public double radiusBonus(PlayerRef p) {
        return 0D;
      }

      @Override
      public double damageMultiplier(PlayerRef p, LivingRef living) {
        return 2D;
      }

      @Override
      public @Nullable Vec3 knockback(PlayerRef p, LivingRef living, Vec3 vanilla) {
        return new Vec3(0D, 1D, 0D);
      }
    });
    try {
      adapt.post(new EntityAttemptSmashAttackEvent(player, target, player.inventory().mainHand(), true, UseResult.DEFAULT));
      platform.scheduler().advance(2);

      assertThat(bystander.damageTaken()).isCloseTo(comet.getWaveDamage(1) * 2D, within(1.0E-9D));
      assertThat(bystander.velocity().y()).isCloseTo(1D, within(1.0E-9D));
    } finally {
      subscription.cancel();
    }
  }

  @Test
  void strengthenGrowsOnlyTheSmashItNames() {
    Comet comet = learn(Comet.class, 1);
    player.holding(FakeItem.tool("mace", 500));
    player.setFallDistance(6F);
    FakeLiving target = zombie(1.5D);
    FakeLiving bystander = zombie(4D);
    EntityAttemptSmashAttackEvent other = new EntityAttemptSmashAttackEvent(player, target,
        player.inventory().mainHand(), true, UseResult.DEFAULT);
    EntityAttemptSmashAttackEvent smash = new EntityAttemptSmashAttackEvent(player, target,
        player.inventory().mainHand(), true, UseResult.DEFAULT);

    Comet.strengthen(other, player, 3D);
    Comet.strengthen(smash, player, 0.5D);
    adapt.post(smash);
    platform.scheduler().advance(2);

    assertThat(bystander.damageTaken()).isCloseTo(comet.getWaveDamage(1) * 1.5D, within(1.0E-9D));
  }

  @Test
  void cometShredsOnDemandAndItsSmashKeepsThePerTargetRecharge() {
    Comet comet = learn(Comet.class, 1);
    FakeLiving shredded = armored(1.5D);
    FakeLiving smashed = armored(2.5D);

    boolean shred = comet.shred(player, shredded);
    boolean firstSmash = comet.smash(player, smashed);
    boolean secondSmash = comet.smash(player, smashed);
    platform.scheduler().advance(1);

    assertThat(shred).isTrue();
    assertThat(firstSmash).isTrue();
    assertThat(secondSmash).isFalse();
    assertThat(shredded.attributeValue(Attributes.ARMOR)).isCloseTo(10D - comet.getArmorShred(1), within(1.0E-9D));
    assertThat(smashed.attributeValue(Attributes.ARMOR)).isCloseTo(10D - comet.getArmorShred(1), within(1.0E-9D));
  }

  @Test
  void cometNeedsToBeLearnedForItsHooks() {
    Comet comet = learn(Comet.class, 0);
    FakeLiving target = armored(1.5D);

    assertThat(comet.shred(player, target)).isFalse();
    assertThat(comet.smash(player, target)).isFalse();
    assertThat(comet.smashRadius(player)).isZero();
  }

  @Test
  void cometsSmashRadiusFollowsTheFallAndForm() {
    Comet comet = learn(Comet.class, 1);

    player.setFallDistance(6F);
    double radius = comet.smashRadius(player);
    player.setFallDistance(0F);

    assertThat(radius).isCloseTo(comet.getRadius(1), within(1.0E-9D));
    assertThat(comet.smashRadius(player)).isZero();
    assertThat(comet.form(player)).isEqualTo(KineticsMassShift.FORM_NORMAL);
  }

  @Test
  void lanceHitListenersHearTheFinalDamage() {
    Lancer lancer = learn(Lancer.class, 1);
    holdLance(lancer);
    FakeLiving target = zombie(1.5D);
    List<Double> damages = new ArrayList<>();
    Subscription subscription = Lancer.onLanceHit((PlayerRef p, LivingRef living, double speed, double damage) -> damages.add(damage));
    try {
      EntityDamageByEntityEvent hit = hit(target, 4D);

      assertThat(damages).containsExactly(hit.damage());
    } finally {
      subscription.cancel();
    }
  }

  @Test
  void lancersPinUsesItsLevelTier() {
    Lancer lancer = learn(Lancer.class, 1);
    FakeLiving target = zombie(1.5D);

    lancer.pin(player, target);
    platform.scheduler().advance(1);

    assertThat(lancer.getPinTicks(1)).isGreaterThan(0);
    assertThat(target.effects()).extracting(EffectInstance::amplifier).contains(lancer.getPinTier(1));
  }

  @Test
  void chargeAtCapScoresTheNextHitAtTheCap() {
    Lancer lancer = learn(Lancer.class, 1);
    holdLance(lancer);
    FakeLiving target = zombie(1.5D);

    lancer.chargeAtCap(player);
    boolean ready = lancer.speedBonusActive(player);
    EntityDamageByEntityEvent charged = hit(target, 4D);
    EntityDamageByEntityEvent plain = hit(target, 4D);

    assertThat(ready).isTrue();
    assertThat(charged.damage()).isCloseTo(4D * (1D + lancer.getBonusCap(1)), within(1.0E-9D));
    assertThat(plain.damage()).isCloseTo(4D, within(1.0E-9D));
    assertThat(lancer.speedBonusActive(player)).isFalse();
  }

  @Test
  void creditChargeCountsTheNextThrustInsideTheWindow() {
    Lancer lancer = learn(Lancer.class, 1);
    holdLance(lancer);
    FakeLiving target = zombie(1.5D);

    lancer.creditCharge(player, 5000L);
    EntityDamageByEntityEvent charged = hit(target, 4D);

    assertThat(charged.damage()).isCloseTo(4D * (1D + lancer.getBonusCap(1)), within(1.0E-9D));
  }

  @Test
  void featherweightsJumpBoostIsItsExtraJumpHeight() {
    Featherweight featherweight = learn(Featherweight.class, 1);

    assertThat(featherweight.getJumpBoost(1)).isCloseTo(featherweight.getExtraJumpHeight(1), within(1.0E-9D));
    assertThat(featherweight.getJumpBoost(2)).isGreaterThan(featherweight.getJumpBoost(1));
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("kinetics", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("kinetics"), registry.getSkill("stealth"), "UpgradeHooks"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = SkillHost.of(registry.getSkill("kinetics")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(upgrade, level);
    return upgrade;
  }

  private void holdLance(Lancer lancer) {
    ItemRef spear = FakeItem.tool("iron_spear", 250);
    player.holding(lancer.isLance(spear) ? spear : FakeItem.tool("trident", 250));
  }

  private void fallStep() {
    adapt.post(new PlayerMoveEvent(player, new Loc(platform.world(), 0.5D, 70D, 0.5D),
        new Loc(platform.world(), 0.5D, 69.5D, 0.5D)));
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private FakeLiving armored(double x) {
    FakeLiving living = zombie(x);
    living.setAttributeBase(Attributes.ARMOR, 10D);
    living.setAttributeBase(Attributes.ARMOR_TOUGHNESS, 4D);
    return living;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return platform.world().add(zombie);
  }
}
