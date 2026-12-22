package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The accessors and extension points the pair abilities call on the Unarmed adaptations. */
class UnarmedHooksTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aForcedSuckerPunchCountsOnlyOnItsTargetUntilTheTime() {
    FakeLiving forced = zombie(2.5D);
    FakeLiving other = zombie(4.5D);

    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, forced)).isFalse();
    UnarmedSuckerPunch.force(player, forced, System.currentTimeMillis() + 60_000L);

    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, forced)).isTrue();
    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, other)).isFalse();
    player.holding(FakeItem.tool("iron_sword", 0));
    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, forced)).isFalse();
    player.holding(FakeItem.empty());

    UnarmedSuckerPunch.force(player, forced, System.currentTimeMillis() - 1L);
    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, forced)).isFalse();
  }

  @Test
  void aForcedSuckerPunchWithoutATargetCountsOnAnyCreature() {
    UnarmedSuckerPunch.force(player, System.currentTimeMillis() + 60_000L);

    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, zombie(2.5D))).isTrue();
    assertThat(UnarmedSuckerPunch.isSuckerPunch(player, zombie(4.5D))).isTrue();
  }

  @Test
  void aToolThatAFistMayHoldKeepsTheHandsBare() {
    player.holding(FakeItem.tool("iron_sword", 0));
    assertThat(UnarmedHands.bare(player)).isFalse();
    assertThat(UnarmedHands.weapon(player, player.inventory().mainHand())).isTrue();

    Id key = Id.adapt("test/accept_fist");
    Subscription accepted = UnarmedHands.acceptFist(key, (p, item) -> item.type().equals(Id.minecraft("iron_sword")));

    assertThat(UnarmedHands.bare(player)).isTrue();
    assertThat(UnarmedHands.weapon(player, player.inventory().mainHand())).isFalse();
    player.holding(FakeItem.tool("iron_axe", 0));
    assertThat(UnarmedHands.bare(player)).isFalse();

    accepted.cancel();
    player.holding(FakeItem.tool("iron_sword", 0));
    assertThat(UnarmedHands.bare(player)).isFalse();
  }

  @Test
  void aSameKeyAcceptanceReplacesTheOldOne() {
    Id key = Id.adapt("test/replace_fist");
    Subscription first = UnarmedHands.acceptFist(key, (p, item) -> true);
    Subscription second = UnarmedHands.acceptFist(key, (p, item) -> false);
    player.holding(FakeItem.tool("iron_sword", 0));

    assertThat(UnarmedHands.bare(player)).isFalse();
    second.cancel();
    first.cancel();
  }

  @Test
  void powerAddsItsShareOfTheFistAndNothingWithATool() {
    UnarmedPower power = learn(UnarmedPower.class, 1);
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 2D);

    double expected = 2D * UnarmedPower.powerScalar(power.getLevelPercent(1), 2.57D);
    assertThat(power.bonusDamage(player)).isCloseTo(expected, within(1.0E-9D));
    assertThat(UnarmedFists.punchDamage(player)).isCloseTo(2D + expected, within(1.0E-9D));

    player.holding(FakeItem.tool("iron_sword", 0));
    assertThat(power.bonusDamage(player)).isZero();
  }

  @Test
  void aPunchWithoutAnyAdaptationIsTheBareFist() {
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);

    assertThat(UnarmedFists.punchDamage(player)).isEqualTo(1D);
  }

  @Test
  void secondWindRunsOnItsOwnCooldownAndNeedsTheAdaptation() {
    UnarmedSecondWind wind = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed").getAdaptations().stream()
        .filter(UnarmedSecondWind.class::isInstance).map(UnarmedSecondWind.class::cast).findFirst().orElseThrow();
    player.setFoodLevel(8);
    assertThat(wind.secondWind(player)).isFalse();

    learn(UnarmedSecondWind.class, 1);

    assertThat(wind.secondWind(player)).isTrue();
    platform.scheduler().advance(2);
    assertThat(player.foodLevel()).isGreaterThan(8);
    assertThat(player.effect(REGENERATION)).isNotNull();
    assertThat(wind.secondWind(player)).isFalse();
  }

  @Test
  void aKillBonusRaisesThatSecondWindsRegenerationAmplifier() {
    learn(UnarmedSecondWind.class, 1);
    Subscription bonus = UnarmedSecondWind.bonusAmplifier((p, victim) -> 2);
    FakeLiving victim = zombie(1.5D);
    victim.setLastDamage(new art.arcane.adapt.engine.platform.EngineLastDamage(DamageCause.ENTITY_ATTACK, player, 4D));

    adapt.post(new EntityDeathEvent(victim, player, player, player, DamageCause.ENTITY_ATTACK, List.of(), 0));
    platform.scheduler().advance(2);
    bonus.cancel();

    assertThat(player.effect(REGENERATION).amplifier()).isEqualTo(2);
  }

  @Test
  void pressurePointStacksSlownessPerApplyUpToItsCap() {
    UnarmedPressurePoint point = learn(UnarmedPressurePoint.class, 4);
    FakeLiving target = zombie(2.5D);

    assertThat(point.apply(player, target)).isTrue();
    assertThat(target.effect(SLOWNESS).amplifier()).isZero();
    point.addStack(player, target);
    assertThat(target.effect(SLOWNESS).amplifier()).isEqualTo(1);
    for (int i = 0; i < 6; i++) {
      point.addStack(player, target);
    }
    assertThat(target.effect(SLOWNESS).amplifier()).isLessThanOrEqualTo(3);
    assertThat(profile.getData().getStat("unarmed.pressure-point.pressure-strikes")).isEqualTo(1D);
  }

  @Test
  void pressurePointDoesNothingUnlearned() {
    UnarmedPressurePoint point = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed").getAdaptations().stream()
        .filter(UnarmedPressurePoint.class::isInstance).map(UnarmedPressurePoint.class::cast).findFirst().orElseThrow();
    FakeLiving target = zombie(2.5D);

    assertThat(point.apply(player, target)).isFalse();
    point.addStack(player, target);
    assertThat(target.effect(SLOWNESS)).isNull();
  }

  @Test
  void pressUsesTheCallersCapsAndSkipsWeaknessBelowZero() {
    UnarmedPressurePoint point = learn(UnarmedPressurePoint.class, 1);
    FakeLiving target = zombie(2.5D);

    UnarmedPressurePoint.press(point, player, target, 1, -1, 40);
    UnarmedPressurePoint.press(point, player, target, 1, -1, 40);
    UnarmedPressurePoint.press(point, player, target, 1, -1, 40);

    assertThat(target.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(target.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    assertThat(target.effect(WEAKNESS)).isNull();

    UnarmedPressurePoint.press(point, player, target, 1, 0, 40);
    UnarmedPressurePoint.press(point, player, target, 1, 0, 40);
    assertThat(target.effect(WEAKNESS).amplifier()).isZero();
  }

  @Test
  void aClapTellsItsListenersTheLookAndWhomItPushed() {
    UnarmedShockwaveClap clap = learn(UnarmedShockwaveClap.class, 1);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    FakeLiving target = platform.world().add(zombie(2.5D));
    List<Vec3> looks = new ArrayList<>();
    List<LivingPush> pushed = new ArrayList<>();
    Subscription onClap = UnarmedShockwaveClap.onClap((p, look) -> looks.add(look));
    Subscription watch = UnarmedShockwaveClap.watch((p, hit) -> pushed.add(new LivingPush(p.uuid().toString(), hit.size())));

    assertThat(clap.release(player, 3D, 1.2D, false)).isTrue();
    platform.scheduler().advance(4);

    assertThat(looks).isEmpty();
    assertThat(pushed).hasSize(1);
    assertThat(pushed.get(0).count()).isEqualTo(1);
    assertThat(target.damageTaken()).isCloseTo(3D, within(1.0E-9D));
    assertThat(target.velocity().x()).isPositive();
    onClap.cancel();
    watch.cancel();
  }

  @Test
  void aRealClapFiresTheClapListenersWithTheLookAfterPayingItsCosts() {
    learn(UnarmedShockwaveClap.class, 1);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    player.setOnGround(false);
    player.setSneaking(true);
    List<Vec3> looks = new ArrayList<>();
    Subscription onClap = UnarmedShockwaveClap.onClap((p, look) -> looks.add(look));

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    onClap.cancel();

    assertThat(looks).hasSize(1);
    assertThat(looks.get(0).x()).isPositive();
    assertThat(profile.getData().getStat("unarmed.shockwave-clap.claps")).isEqualTo(1D);
  }

  @Test
  void aReleasedClapPaysHungerOnlyWhenAsked() {
    UnarmedShockwaveClap clap = learn(UnarmedShockwaveClap.class, 1);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    player.setFoodLevel(20);

    clap.release(player, 0D, 1D, false);
    assertThat(player.foodLevel()).isEqualTo(20);
    clap.release(player, 0D, 1D, true);
    assertThat(player.foodLevel()).isLessThan(20);
  }

  @Test
  void aClapWithoutTheAdaptationDoesNotRelease() {
    UnarmedShockwaveClap clap = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed").getAdaptations().stream()
        .filter(UnarmedShockwaveClap.class::isInstance).map(UnarmedShockwaveClap.class::cast).findFirst().orElseThrow();

    assertThat(clap.release(player, 1D, 1D, false)).isFalse();
  }

  @Test
  void grappleLandingDamageGrowsWithLevelAndIsZeroUnlearned() {
    UnarmedGrapple grapple = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed").getAdaptations().stream()
        .filter(UnarmedGrapple.class::isInstance).map(UnarmedGrapple.class::cast).findFirst().orElseThrow();
    assertThat(grapple.landingDamage(player)).isZero();

    profile.getData().getSkillLine("unarmed").setAdaptation(grapple, 1);
    double first = grapple.landingDamage(player);
    profile.getData().getSkillLine("unarmed").setAdaptation(grapple, grapple.getMaxLevel());

    assertThat(first).isGreaterThan(0D);
    assertThat(grapple.landingDamage(player)).isGreaterThan(first);
  }

  @Test
  void aMobCarrierPinsAMobTargetAndNeverAPlayerOrBoss() {
    FakeLiving carrier = platform.world().add(zombie(2.5D));
    FakeLiving target = platform.world().add(zombie(3.5D));
    FakeLiving boss = platform.world().add(zombie(4.5D));
    boss.trait(EntityTrait.BOSS);

    assertThat(UnarmedHolds.hold(carrier, player, target, 40)).isTrue();
    target.setVelocity(new Vec3(1D, 0D, 1D));
    platform.scheduler().advance(2);
    assertThat(target.velocity().x()).isZero();
    assertThat(target.effect(SLOWNESS)).isNotNull();

    assertThat(UnarmedHolds.hold(carrier, player, boss, 40)).isFalse();
    assertThat(UnarmedHolds.hold(carrier, player, player, 40)).isFalse();
    assertThat(UnarmedHolds.hold(carrier, player, target, 0)).isFalse();
  }

  @Test
  void aPinEndsWhenTheCarrierDies() {
    FakeLiving carrier = platform.world().add(zombie(2.5D));
    FakeLiving target = platform.world().add(zombie(3.5D));
    UnarmedHolds.hold(carrier, player, target, 200);

    carrier.setDead(true);
    platform.scheduler().advance(2);
    target.setVelocity(new Vec3(1D, 0D, 0D));
    platform.scheduler().advance(2);

    assertThat(target.velocity().x()).isEqualTo(1D);
  }

  @Test
  void theDeclaredBindingsAreOwnedByTheirPairsAndTheClapOwnersChanged() {
    assertThat(UnarmedDeclarations.BRICK_RING.owners()).hasSize(1);
    assertThat(UnarmedDeclarations.TEMPER.owners()).hasSize(1);
    assertThat(UnarmedDeclarations.INK.owners()).hasSize(1);
    assertThat(UnarmedDeclarations.WAY_BACK.owners()).hasSize(1);
    assertThat(UnarmedDeclarations.BOWSTRING.owners()).hasSize(1);
    assertThat(UnarmedDeclarations.CLAP.owners()).hasSize(7);
    assertThat(UnarmedDeclarations.CLAP.owners()).noneMatch((Id owner) -> owner.toString().contains("unarmed_axes_3")
        || owner.toString().contains("unarmed_brewing_3") || owner.toString().contains("unarmed_kinetics_1"));
  }

  @Test
  void aPunchAddsIronFistsFlatBonusWhileTheHandsAreBare() {
    UnarmedIronFists iron = learn(UnarmedIronFists.class, 1);
    player.setAttributeBase(Attributes.ATTACK_DAMAGE, 1D);
    double flat = iron.getConfig().damageBase + (iron.getLevelPercent(1) * iron.getConfig().damageFactor);

    assertThat(UnarmedFists.punchDamage(player)).isCloseTo(1D + flat, within(1.0E-9D));
    player.holding(FakeItem.tool("iron_sword", 0));
    assertThat(UnarmedFists.punchDamage(player)).isEqualTo(1D);
  }

  @Test
  void comboChainHitsTellTheirCountAndTheTopStackOnce() {
    UnarmedComboChain chain = learn(UnarmedComboChain.class, 1);
    FakeLiving target = platform.world().add(zombie(2.5D));
    Id key = Id.adapt("test/combo_hit");
    List<Integer> counts = new ArrayList<>();
    UnarmedComboChain.onComboHit(key, (EntityDamageByEntityEvent hit, int stacks) -> counts.add(stacks));
    List<PlayerRef> tops = new ArrayList<>();
    Subscription top = UnarmedComboChain.onTopStack("test-top", (PlayerRef p, EntityDamageByEntityEvent hit) -> tops.add(p));
    int max = chain.getMaxStacks(1);

    double lastBonus = 0D;
    for (int i = 0; i < max + 1; i++) {
      lastBonus = punch(target).damage() - 1D;
    }
    UnarmedComboChain.onComboHit(key, (EntityDamageByEntityEvent hit, int stacks) -> {
    });
    top.cancel();

    assertThat(counts).hasSize(max + 1);
    assertThat(counts.get(0)).isEqualTo(1);
    assertThat(counts.get(max)).isEqualTo(max);
    assertThat(tops).containsExactly(player);
    assertThat(chain.bonus(player)).isCloseTo(lastBonus, within(1.0E-9D));
  }

  @Test
  void grantAddsComboStacksOnlyWhenLearned() {
    UnarmedComboChain chain = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed").getAdaptations().stream()
        .filter(UnarmedComboChain.class::isInstance).map(UnarmedComboChain.class::cast).findFirst().orElseThrow();
    chain.grant(player, 2);
    assertThat(chain.stacks(player)).isZero();
    assertThat(chain.bonus(player)).isZero();

    learn(UnarmedComboChain.class, 1);
    chain.grant(player, 2);

    assertThat(chain.stacks(player)).isEqualTo(2);
    assertThat(chain.bonus(player)).isPositive();
  }

  @Test
  void aBlockGrabListenerTakesTheGrabUntilCancelled() {
    BlockRef block = platform.world().blockAt(2, 61, 0);
    Subscription grab = UnarmedGrapple.onBlockGrab((PlayerRef p, BlockRef aimed) -> aimed.pos().equals(block.pos()));

    assertThat(UnarmedGrapple.offerBlock(player, block)).isTrue();
    assertThat(UnarmedGrapple.offerBlock(player, platform.world().blockAt(3, 61, 0))).isFalse();
    grab.cancel();
    assertThat(UnarmedGrapple.offerBlock(player, block)).isFalse();
  }

  @Test
  void aClapPushReportsEveryShovedCreature() {
    UnarmedShockwaveClap clap = learn(UnarmedShockwaveClap.class, 1);
    player.moveTo(new Loc(platform.world(), 0.5D, 61D, 0.5D, -90F, 0F));
    FakeLiving target = platform.world().add(zombie(2.5D));
    List<LivingRef> shoved = new ArrayList<>();
    BiConsumer<PlayerRef, LivingRef> watcher = (PlayerRef p, LivingRef pushed) -> shoved.add(pushed);
    UnarmedHolds.watchShove(watcher);

    clap.release(player, 0D, 1D, false);
    platform.scheduler().advance(4);
    UnarmedHolds.unwatchShove(watcher);

    assertThat(shoved).containsExactly(target);
  }

  private EntityDamageByEntityEvent punch(FakeLiving target) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));
  }

  private record LivingPush(String player, int count) {
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    return zombie;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("unarmed");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("unarmed").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
