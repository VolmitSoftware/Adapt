package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks Kinetics' base adaptations expose to pair abilities. */
class KineticsHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> kinetics;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("KineticsHooks", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
    kinetics = adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMaceSmashTiesItsOwnHitAndDamageInsideDuringToItsDispatch() {
    player.holding(FakeItem.tool("mace", 500));
    FakeLiving target = zombie(1.5D);
    EntityAttemptSmashAttackEvent smash = smash(target);

    OptionalLong hit = KineticsShockwave.smashOf(hit(target, 4D, false));
    AtomicReference<OptionalLong> inside = new AtomicReference<>();
    KineticsShockwave.during(77L, () -> inside.set(KineticsShockwave.smashOf(fall())));

    assertThat(hit).hasValue(smash.dispatchId());
    assertThat(inside.get()).hasValue(77L);
    assertThat(KineticsShockwave.smashOf(fall())).isEmpty();
  }

  @Test
  void smashListenersHearMaceSmashesOnly() {
    Id key = Id.adapt("test/hooks_smash");
    List<LivingRef> heard = new ArrayList<>();
    KineticsShockwave.onSmash(key, (PlayerRef p, LivingRef target) -> heard.add(target));
    try {
      FakeLiving target = zombie(1.5D);
      player.holding(FakeItem.tool("iron_sword", 250));
      smash(target);
      player.holding(FakeItem.tool("mace", 500));
      smash(target);

      assertThat(heard).containsExactly(target);
    } finally {
      KineticsShockwave.onSmash(key, (PlayerRef p, LivingRef target) -> { });
    }
  }

  @Test
  void releasedWavesPushCreaturesInReachAwayFromTheOrigin() {
    KineticsWindburst windburst = learn(KineticsWindburst.class, 1);
    FakeLiving near = zombie(1.5D);
    FakeLiving far = zombie(9.5D);
    List<LivingRef> impacted = new ArrayList<>();

    new KineticsShockwave(windburst).release(new KineticsShockwave.Wave(player, player.location(), 4D, 1D, 0D, true,
        impacted::add));
    platform.scheduler().advance(3);

    assertThat(near.velocity().x()).isGreaterThan(0D);
    assertThat(far.velocity().x()).isZero();
    assertThat(impacted).containsExactly(near);
  }

  @Test
  void aDeclaredSmasherCountsWhateverTheWeaponOnlyInsideItsScope() {
    Id key = Id.adapt("test/hooks_declared_smash");
    List<LivingRef> heard = new ArrayList<>();
    KineticsShockwave.onSmash(key, (PlayerRef p, LivingRef target) -> heard.add(target));
    try {
      FakeLiving target = zombie(1.5D);
      player.holding(FakeItem.tool("iron_sword", 250));
      EntityAttemptSmashAttackEvent sword = new EntityAttemptSmashAttackEvent(player, target,
          player.inventory().mainHand(), true, UseResult.DEFAULT);

      boolean outside = KineticsShockwave.countsAsSmash(sword);
      boolean inside = KineticsShockwave.asSmasher(() -> KineticsShockwave.countsAsSmash(sword));
      KineticsShockwave.asSmasher(() -> smash(target));

      assertThat(outside).isFalse();
      assertThat(inside).isTrue();
      assertThat(KineticsShockwave.countsAsSmash(sword)).isFalse();
      assertThat(heard).containsExactly(target);
    } finally {
      KineticsShockwave.onSmash(key, (PlayerRef p, LivingRef target) -> { });
    }
  }

  @Test
  void contributedDamageMultipliesComets() {
    Id key = Id.adapt("test/hooks_damage");
    FakeLiving target = zombie(1.5D);
    KineticsShockwave.contributeDamage(key, (PlayerRef p, LivingRef living) -> 2D);
    try {
      assertThat(KineticsShockwave.damageMultiplier(player, target)).isCloseTo(2D, within(1.0E-9D));
    } finally {
      KineticsShockwave.contributeDamage(key, (PlayerRef p, LivingRef living) -> 1D);
    }
  }

  @Test
  void windburstsPushThrowsTheCreatureAndRecordsTheThrower() {
    FakeLiving target = zombie(2.5D);

    boolean pushed = KineticsWindburst.push(player, target, 1D);
    platform.scheduler().advance(1);

    assertThat(pushed).isTrue();
    assertThat(target.velocity().x()).isGreaterThan(0.5D);
    assertThat(KineticsShockwave.thrown(target.uuid())).isNotNull()
        .extracting(KineticsShockwave.Thrown::thrower).isEqualTo(player.uuid());
    assertThat(KineticsWindburst.push(player, player, 1D)).isFalse();
  }

  @Test
  void windburstsBurstThrowsAtMostTheCapNearestFirst() {
    KineticsWindburst windburst = learn(KineticsWindburst.class, 1);
    FakeLiving near = zombie(1.5D);
    FakeLiving middle = zombie(2.5D);
    FakeLiving far = zombie(3.5D);
    Loc origin = player.location();

    int thrown = KineticsWindburst.burst(windburst, player, origin, 5D, 0.8D, 2);
    platform.scheduler().advance(1);

    assertThat(thrown).isEqualTo(2);
    assertThat(near.velocity().x()).isGreaterThan(0D);
    assertThat(middle.velocity().x()).isGreaterThan(0D);
    assertThat(far.velocity().x()).isZero();
  }

  @Test
  void burstAtKnocksBackAroundThePointWithoutLaunchingThePlayer() {
    KineticsWindburst windburst = learn(KineticsWindburst.class, 1);
    FakeLiving target = zombie(2D);

    boolean burst = windburst.burstAt(player, player.location(), 1);
    platform.scheduler().advance(3);

    assertThat(burst).isTrue();
    assertThat(target.velocity().x()).isGreaterThan(0D);
    assertThat(player.velocity().y()).isZero();
    assertThat(windburst.burstAt(player, player.location(), 0)).isFalse();
  }

  @Test
  void shockwaveListenersGetEveryCreatureAWindburstSmashThrew() {
    KineticsWindburst windburst = learn(KineticsWindburst.class, 1);
    Id key = Id.adapt("test/hooks_shockwave");
    List<LivingRef> heard = new ArrayList<>();
    KineticsWindburst.onShockwave(key, (PlayerRef p, List<LivingRef> thrown) -> heard.addAll(thrown));
    try {
      player.holding(FakeItem.tool("mace", 500));
      player.setFallDistance(6F);
      FakeLiving target = zombie(1.5D);
      FakeLiving bystander = zombie(2.5D);

      assertThat(KineticsWindburst.smashRadius(player)).isCloseTo(windburst.getRadius(1), within(1.0E-9D));
      smash(target);
      platform.scheduler().advance(4);

      assertThat(heard).containsExactlyInAnyOrder(target, bystander);
      assertThat(KineticsWindburst.smashRadius(player)).isZero();
    } finally {
      KineticsWindburst.onShockwave(key, (PlayerRef p, List<LivingRef> thrown) -> { });
    }
  }

  @Test
  void smashRadiusIsZeroWithoutAnyShockwave() {
    player.setFallDistance(6F);

    assertThat(KineticsWindburst.smashRadius(player)).isZero();
  }

  @Test
  void deadZonesShoveCarriesTheCreatureAboutTheAskedDistance() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    FakeLiving target = zombie(1.5D);

    boolean shoved = zone.shove(player, target, 3D);
    platform.scheduler().advance(1);

    assertThat(shoved).isTrue();
    assertThat(target.velocity().x()).isCloseTo(0.54D, within(1.0E-9D));
    assertThat(zone.shove(player, target, 0D)).isFalse();
  }

  @Test
  void deadZonesShoveIsCutByKnockbackResistance() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    FakeLiving target = zombie(1.5D);
    target.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0.5D);

    zone.shove(player, target, 3D);
    platform.scheduler().advance(1);

    assertThat(target.velocity().x()).isCloseTo(0.27D, within(1.0E-9D));
  }

  @Test
  void shoveAndArmPushesTheMobAndArmsALargerRiposte() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving mob = zombie(1.5D);

    boolean armed = zone.shoveAndArm(player, mob, player.location(), 0.5D);
    platform.scheduler().advance(1);
    EntityDamageByEntityEvent riposte = hit(mob, 4D, true);

    assertThat(armed).isTrue();
    assertThat(mob.velocity().x()).isGreaterThan(0D);
    assertThat(riposte.damage()).isGreaterThan(4D * 1.5D);
  }

  @Test
  void shoveAndArmNeedsDeadZone() {
    KineticsDeadZone zone = learn(KineticsDeadZone.class, 0);

    assertThat(zone.shoveAndArm(player, zombie(1.5D), player.location(), 0.5D)).isFalse();
  }

  @Test
  void impalePinsHookPinsAtTheLevelPlusTheBonusOncePerRecharge() {
    KineticsImpalePin pin = learn(KineticsImpalePin.class, 1);
    FakeLiving target = zombie(1.5D);
    int tier = KineticsImpalePin.slowTier(pin.getConfig().slowTierBase, pin.getConfig().slowTierFactor,
        pin.getLevelPercent(1));

    pin.pin(player, target, 1);
    platform.scheduler().advance(1);

    assertThat(target.effects()).extracting(EffectInstance::amplifier).contains(tier + 1);
  }

  @Test
  void contributedTiersRaiseImpalePinsOwnPins() {
    KineticsImpalePin pin = learn(KineticsImpalePin.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving target = zombie(4.5D);
    int tier = KineticsImpalePin.slowTier(pin.getConfig().slowTierBase, pin.getConfig().slowTierFactor,
        pin.getLevelPercent(1));
    Id key = Id.adapt("test/hooks_tier");
    KineticsImpalePin.contributeTier(key, (PlayerRef p, LivingRef living) -> 2);
    try {
      hit(target, 4D, true);
      platform.scheduler().advance(1);

      assertThat(target.effects()).extracting(EffectInstance::amplifier).contains(tier + 2);
    } finally {
      KineticsImpalePin.contributeTier(key, (PlayerRef p, LivingRef living) -> 0);
    }
  }

  @Test
  void massShiftReportsItsFormAndEveryChange() {
    KineticsMassShift shift = learn(KineticsMassShift.class, 1);
    List<Integer> changes = new ArrayList<>();
    Subscription subscription = KineticsMassShift.onFormChanged((PlayerRef p, Integer form) -> changes.add(form));
    try {
      shiftForm(-80F);
      assertThat(shift.form(player)).isEqualTo(KineticsMassShift.FORM_TITAN);
      assertThat(KineticsMassShift.isTitan(player)).isTrue();

      shiftForm(0F);
      assertThat(shift.form(player)).isEqualTo(KineticsMassShift.FORM_NORMAL);
      assertThat(KineticsMassShift.isTitan(player)).isFalse();
      assertThat(changes).containsExactly(KineticsMassShift.FORM_TITAN, KineticsMassShift.FORM_NORMAL);
    } finally {
      subscription.cancel();
    }
  }

  @Test
  void breachwrightAppliesItsShredOncePerRecharge() {
    KineticsBreachwright breachwright = learn(KineticsBreachwright.class, 1);
    FakeLiving target = zombie(1.5D);
    target.setAttributeBase(Attributes.ARMOR, 10D);

    boolean first = breachwright.applyAt(player, target);
    boolean second = breachwright.applyAt(player, target);
    platform.scheduler().advance(1);

    assertThat(first).isTrue();
    assertThat(second).isFalse();
    assertThat(target.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void breachwrightKnocksIronChipsOffTheTargetAndKeepsSheddingThemUntilTheShredEnds() {
    KineticsBreachwright breachwright = learn(KineticsBreachwright.class, 1);
    breachwright.getConfig().shredTicksBase = 30D;
    breachwright.getConfig().shredTicksFactor = 0D;
    FakeLiving target = zombie(1.5D);
    platform.fx().clear();

    breachwright.applyAt(player, target);
    adapt.awaitTicks(() -> ironChips() > 0L, 2000L);
    long struck = ironChips();
    adapt.awaitTicks(() -> ironChips() > struck, 3000L);
    long shed = ironChips() - struck;
    long until = System.currentTimeMillis() + 2500L;
    adapt.awaitTicks(() -> System.currentTimeMillis() >= until, 4000L);
    long afterEnd = ironChips();
    long later = System.currentTimeMillis() + 1500L;
    adapt.awaitTicks(() -> System.currentTimeMillis() >= later, 3000L);

    assertThat(struck).isGreaterThan(0L);
    assertThat(shed).isGreaterThan(0L);
    assertThat(ironChips()).isEqualTo(afterEnd);
    assertThat(player.heardSounds()).contains(Id.minecraft("block.anvil.land"));
  }

  @Test
  void breachwrightNeedsTheAdaptation() {
    KineticsBreachwright breachwright = learn(KineticsBreachwright.class, 0);

    assertThat(breachwright.applyAt(player, zombie(1.5D))).isFalse();
  }

  private long ironChips() {
    return platform.fx().particles().stream().filter((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("block"))).count();
  }

  @Test
  void spearsCountRegisteredItemsUntilCancelled() {
    ItemRef stick = FakeItem.of("stick");
    Subscription subscription = KineticsSpears.register(Id.adapt("test/hooks_spears"),
        (PlayerRef p, ItemRef item) -> item.type().equals(Id.minecraft("stick")));

    boolean counted = KineticsSpears.holds(player, stick);
    subscription.cancel();

    assertThat(counted).isTrue();
    assertThat(KineticsSpears.holds(player, stick)).isFalse();
    assertThat(KineticsSpears.holds(player, FakeItem.tool("iron_spear", 250))).isTrue();
  }

  @Test
  void speedSourcesRaiseTheScoredLanceSpeed() {
    Id key = Id.adapt("test/hooks_speed");
    KineticsLanceSpeed.speedSource(key, (PlayerRef p) -> 0.9D);
    try {
      assertThat(KineticsLanceSpeed.peek(player, 0.1D)).isCloseTo(0.9D, within(1.0E-9D));
      assertThat(KineticsLanceSpeed.speed(player, 0.1D)).isCloseTo(0.9D, within(1.0E-9D));
      assertThat(KineticsLanceSpeed.speed(player, 1.2D)).isCloseTo(1.2D, within(1.0E-9D));
    } finally {
      KineticsLanceSpeed.speedSource(key, (PlayerRef p) -> 0D);
    }
  }

  @Test
  void anOverrideSpeedScoresTheNextSpearHitOnce() {
    learn(KineticsChargeLance.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving target = zombie(1.5D);

    KineticsChargeLance.overrideSpeed(player, target.uuid(), 1D, System.currentTimeMillis() + 5000L);
    EntityDamageByEntityEvent charged = hit(target, 4D, true);

    assertThat(charged.damage()).isGreaterThan(4D);
  }

  @Test
  void anOverrideSpeedForAnotherTargetLeavesTheHitAlone() {
    learn(KineticsChargeLance.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving target = zombie(1.5D);
    FakeLiving other = zombie(2.5D);

    KineticsChargeLance.overrideSpeed(player, other.uuid(), 1D, System.currentTimeMillis() + 5000L);
    EntityDamageByEntityEvent plain = hit(target, 4D, true);

    assertThat(plain.damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void contributedSpeedChargesTheSpearHit() {
    learn(KineticsChargeLance.class, 1);
    player.holding(FakeItem.tool("iron_spear", 250));
    FakeLiving target = zombie(1.5D);
    Subscription subscription = KineticsChargeLance.contributeSpeed(Id.adapt("test/hooks_contribute"), (PlayerRef p) -> 1D);
    try {
      assertThat(hit(target, 4D, true).damage()).isGreaterThan(4D);
    } finally {
      subscription.cancel();
    }
  }

  @Test
  void skatingStartsWithTheSprintThatLowersFriction() {
    KineticsSurfaceSkate skate = learn(KineticsSurfaceSkate.class, 1);
    boolean before = skate.skating(player);

    adapt.post(new PlayerToggleSprintEvent(player, true));

    assertThat(before).isFalse();
    assertThat(skate.skating(player)).isTrue();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = kinetics.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, level);
    return adaptation;
  }

  private EntityAttemptSmashAttackEvent smash(FakeLiving target) {
    return adapt.post(new EntityAttemptSmashAttackEvent(player, target, player.inventory().mainHand(), true, UseResult.DEFAULT));
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage, boolean post) {
    EntityDamageByEntityEvent event = new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY);
    return post ? adapt.post(event) : event;
  }

  private EntityDamageEvent fall() {
    return new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 1D, FinalDamage.IDENTITY);
  }

  private void shiftForm(float pitch) {
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, 0F, pitch));
    player.setSneaking(true);
    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.KNOCKBACK_RESISTANCE, 0D);
    return platform.world().add(zombie);
  }
}
