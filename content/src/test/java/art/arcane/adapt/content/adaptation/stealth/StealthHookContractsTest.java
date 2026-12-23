package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks pair abilities call on Stealth's own classes, each driven through the testkit fakes. */
class StealthHookContractsTest {
  private static final Id TEST = Id.adapt("test/stealth_hook");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Shade", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillStealth.class, SkillSwords.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    StealthUnseen.clear();
    StealthExecution.clear();
    StealthSmokePellet.clearListeners();
  }

  @AfterEach
  void stop() {
    subscriptions.forEach(Subscription::cancel);
    StealthUnseen.clear();
    StealthExecution.clear();
    StealthSmokePellet.clearListeners();
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aConcealRuleHidesAnUprightPlayerButANoticeRangeStillSees() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob away = mob(0.5D, 4.5D, 0F);

    assertThat(core.unseenBy(player, away)).isFalse();
    Subscription rule = StealthCore.concealment(TEST, (PlayerRef who) -> new StealthCore.Conceal(true, false, 1D, 0D, true));
    assertThat(core.unseenBy(player, away)).isTrue();
    rule.cancel();
    subscriptions.add(StealthCore.concealment(TEST, (PlayerRef who) -> new StealthCore.Conceal(true, false, 1D, 10D, true)));

    assertThat(core.unseenBy(player, away)).isFalse();
  }

  @Test
  void anUnseenShotIsStampedForItsOwnShooterOnly() {
    FakeProjectile arrow = arrow(player);
    FakeProjectile other = arrow(mob(5.5D, 0.5D, 0F));

    StealthCore.markUnseenShot(arrow, player);
    StealthCore.markUnseenShot(other, player);

    assertThat(StealthCore.unseenShot(arrow)).isTrue();
    assertThat(StealthCore.unseenShot(other)).isFalse();
  }

  @Test
  void aDetectionScaleShrinksTheRangeAWatcherNoticesASneaker() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);
    player.setSneaking(true);

    assertThat(core.unseenBy(player, watcher)).isFalse();
    Subscription scale = StealthCore.contributeDetection(TEST, (PlayerRef who, MobRef mob) -> 0.01D);
    assertThat(core.unseenBy(player, watcher)).isTrue();
    scale.cancel();

    assertThat(core.unseenBy(player, watcher)).isFalse();
  }

  @Test
  void anUndetectedWindowHidesTheUprightPlayerAndShakesOffHunters() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);
    watcher.setTarget(player);

    assertThat(core.unseenBy(player, watcher)).isFalse();
    StealthCore.undetected(player, 40);
    platform.scheduler().advance(2);

    assertThat(core.unseenBy(player, watcher)).isTrue();
    assertThat(core.isCurrentlyUndetected(player)).isTrue();
    assertThat(watcher.target()).isNull();
  }

  @Test
  void aBlindRuleHidesThePlayerFromEveryCheckButDeathMarks() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);

    Subscription blind = StealthCore.blindTo((PlayerRef who, LivingRef observer) -> observer.uuid().equals(watcher.uuid()));
    assertThat(core.unseenBy(player, watcher)).isTrue();
    assertThat(core.unseenByDetection(player, watcher)).isFalse();
    blind.cancel();

    assertThat(core.unseenBy(player, watcher)).isFalse();
  }

  @Test
  void aSeenRuleRevealsASneakerAWatcherWouldMiss() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob away = mob(0.5D, 4.5D, 0F);
    player.setSneaking(true);

    assertThat(core.unseenBy(player, away)).isTrue();
    subscriptions.add(StealthCore.contributeSeen(TEST, (PlayerRef who, LivingRef observer) -> true));

    assertThat(core.unseenBy(player, away)).isFalse();
  }

  @Test
  void aDetectGraceHoldsAWatcherAtAlmostDetect() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);

    assertThat(core.threat(player, watcher)).isEqualTo(StealthCore.ThreatLevel.CAN_DETECT);
    Subscription grace = StealthCore.detectGrace(TEST, (PlayerRef who, LivingRef observer) -> 60_000L);
    assertThat(core.threat(player, watcher)).isEqualTo(StealthCore.ThreatLevel.ALMOST_DETECT);
    assertThat(core.almostDetecting(player, watcher)).isTrue();
    grace.cancel();

    assertThat(core.threat(player, watcher)).isEqualTo(StealthCore.ThreatLevel.CAN_DETECT);
  }

  @Test
  void aSpottedHandlerKeepsTheSneakerUnseen() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);
    player.setSneaking(true);

    assertThat(core.unseenBy(player, watcher)).isFalse();
    subscriptions.add(StealthCore.onSpotted(TEST, (PlayerRef who, MobRef observer) -> true));

    assertThat(core.unseenBy(player, watcher)).isTrue();
  }

  @Test
  void theUnseenKillerIsTheLastUnseenStrikerOrTheExecutioner() {
    StealthRewardGuardsTest.TestMob marked = mob(2.5D, 0.5D, 0F);
    StealthRewardGuardsTest.TestMob plain = mob(4.5D, 0.5D, 0F);
    StealthRewardGuardsTest.TestMob executed = mob(6.5D, 0.5D, 0F);
    StealthUnseen.mark(marked, player, 40);

    adapt.post(hit(marked, player));
    adapt.post(hit(plain, mob(8.5D, 0.5D, 0F)));
    assertThat(StealthExecution.execute(player, executed, 100D, true, false, null)).isTrue();

    assertThat(StealthCore.unseenKiller(marked)).isSameAs(player);
    assertThat(StealthCore.unseenKiller(plain)).isNull();
    assertThat(StealthCore.unseenKiller(executed)).isSameAs(player);
  }

  @Test
  void aLaterHitByAnythingElseTakesTheUnseenKillAway() {
    StealthRewardGuardsTest.TestMob seenLater = mob(2.5D, 0.5D, 0F);
    StealthRewardGuardsTest.TestMob petLater = mob(4.5D, 0.5D, 0F);
    StealthUnseen.mark(seenLater, player, 40);
    StealthUnseen.mark(petLater, player, 40);
    adapt.post(hit(seenLater, player));
    adapt.post(hit(petLater, player));
    assertThat(StealthCore.unseenKiller(seenLater)).isSameAs(player);

    StealthUnseen.clear();
    adapt.post(hit(seenLater, player));
    adapt.post(hit(petLater, mob(8.5D, 0.5D, 0F)));

    assertThat(StealthCore.unseenKiller(seenLater)).as("the player's last hit was seen").isNull();
    assertThat(StealthCore.unseenKiller(petLater)).as("another creature struck last").isNull();
  }

  @Test
  void anUnseenWindowCoversTheNextHitOnlyAndAnAmbushIsTheSameWindow() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);

    core.markUnseen(player, 5_000L);
    assertThat(core.unseenBy(player, watcher)).isTrue();
    adapt.post(hit(watcher, player));
    assertThat(core.unseenBy(player, watcher)).isFalse();

    core.markAmbush(player, 5_000L);
    assertThat(core.unseenBy(player, watcher)).isTrue();
  }

  @Test
  void aSeenMarkOutweighsAnUnseenMark() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob mob = mob(2.5D, 0.5D, 0F);
    StealthUnseen.mark(mob, player, 40);

    assertThat(core.unseenBy(player, mob)).isTrue();
    core.markSeen(player, mob);

    assertThat(core.unseenBy(player, mob)).isFalse();
  }

  @Test
  void theSneakRuleJudgesAnUprightPlayerAsSneaking() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob away = mob(0.5D, 4.5D, 0F);

    core.sneakDetection(player.uuid(), true);
    assertThat(core.unseenBy(player, away)).isTrue();
    core.sneakDetection(player.uuid(), false);

    assertThat(core.unseenBy(player, away)).isFalse();
  }

  @Test
  void aHunterOutOfSightLetsGoAfterTheWindow() {
    StealthCore core = core();
    StealthRewardGuardsTest.TestMob hunter = mob(0.5D, 4.5D, 180F);
    hunter.setTarget(player);
    world.set(0, 62, 2, "stone").set(0, 63, 2, "stone");

    adapt.awaitTicks(() -> {
      core.loseTarget(player, 100L);
      core.onTick();
      return hunter.target() == null;
    }, 10_000L);

    assertThat(hunter.target()).isNull();
  }

  @Test
  void aMarkedMobMayNotTargetTheOwnerAndUnawareAgrees() {
    mutate();
    StealthRewardGuardsTest.TestMob mob = mob(0.5D, 4.5D, 180F);
    StealthUnseen.mark(mob, player, 40);

    EntityTargetEvent target = adapt.post(new EntityTargetEvent(mob, player, EntityTargetEvent.Reason.CLOSEST_PLAYER));

    assertThat(target.isCancelled()).isTrue();
    assertThat(art.arcane.adapt.content.mutation.pairs.Unaware.of(player, mob)).isTrue();
  }

  @Test
  void deathMarkReportsEachOutcomeAndCanWeighCurrentHealth() {
    mutate();
    DeathMark mark = learn(DeathMark.class, 1);
    List<DeathMark.Outcome> outcomes = new ArrayList<>();
    subscriptions.add(DeathMark.onOutcome((PlayerRef who, LivingRef target, DeathMark.Outcome outcome,
                                           EntityDamageByEntityEvent hit) -> outcomes.add(outcome)));
    subscriptions.add(DeathMark.capModifier(TEST, (PlayerRef who, LivingRef target, double cap) -> 10D));
    StealthRewardGuardsTest.TestMob wounded = mob(0.5D, 4.5D, 0F);
    wounded.setHealth(5D);
    StealthUnseen.mark(wounded, player, 40);

    adapt.post(hit(wounded, player));
    assertThat(outcomes).containsExactly(DeathMark.Outcome.OVER_CAP);
    subscriptions.add(DeathMark.currentHealthTest(TEST, (PlayerRef who, EntityDamageByEntityEvent hit) -> true));
    EntityDamageByEntityEvent second = adapt.post(hit(wounded, player));

    assertThat(outcomes).containsExactly(DeathMark.Outcome.OVER_CAP, DeathMark.Outcome.EXECUTED);
    assertThat(second.damage()).isEqualTo(5D);
  }

  @Test
  void claimedTargetsSkipCapModifiersAndAreNeverExecuted() {
    mutate();
    DeathMark mark = learn(DeathMark.class, 1);
    subscriptions.add(DeathMark.capModifier(TEST, (PlayerRef who, LivingRef target, double cap) -> cap + 50D));
    StealthRewardGuardsTest.TestMob named = mob(2.5D, 0.5D, 0F);
    named.setCustomName("Bob", true);

    assertThat(mark.cap(player, named)).isEqualTo(mark.getHealthCap(1));
    assertThat(StealthExecution.execute(player, named, 100D, true, false, null)).isFalse();
  }

  @Test
  void deathMarkStrikesWithAnUnseenArrow() {
    mutate();
    DeathMark mark = learn(DeathMark.class, 1);
    StealthRewardGuardsTest.TestMob watcher = mob(0.5D, 4.5D, 180F);
    FakeProjectile arrow = arrow(player);
    StealthCore.markUnseenShot(arrow, player);
    EntityDamageByEntityEvent shot = new EntityDamageByEntityEvent(watcher, arrow, player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 2D, false, FinalDamage.IDENTITY);

    assertThat(mark.strike(player, watcher, shot)).isTrue();
    assertThat(StealthExecution.executedBy(watcher)).isEqualTo(player.uuid());
  }

  @Test
  void umbralFormCloaksExtendsAndBuildsArmorOnRequest() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);

    assertThat(umbral.hidden(player)).isFalse();
    assertThat(umbral.cloak(player, 40)).isTrue();
    assertThat(umbral.hidden(player)).isTrue();
    assertThat(umbral.active(player)).isTrue();
    assertThat(umbral.extend(player, 1_000L)).isTrue();

    double added = umbral.addArmor(player, 1_000D);
    assertThat(added).isEqualTo(umbral.maxArmor(player));
    assertThat(umbral.armor(player)).isEqualTo(added);
  }

  @Test
  void umbralFormGrantBuildsTheLayerAndAnAttackEndsIt() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);

    umbral.grant(player, 40);
    assertThat(umbral.armor(player)).isPositive();
    adapt.post(hit(mob(2.5D, 0.5D, 0F), player));
    platform.scheduler().advance(1);

    assertThat(umbral.hidden(player)).isFalse();
  }

  @Test
  void umbralFormRestoreSparesTheMatchingHitOnly() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);
    umbral.cloak(player, 40);
    EntityDamageEvent spared = new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY);
    EntityDamageEvent samePlatformHit = new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 2D, FinalDamage.IDENTITY);
    samePlatformHit.setDispatchId(spared.dispatchId());

    assertThat(umbral.restore(player, spared)).isTrue();
    adapt.post(samePlatformHit);
    assertThat(umbral.hidden(player)).isTrue();
    adapt.post(new EntityDamageEvent(player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));

    assertThat(umbral.hidden(player)).isFalse();
  }

  @Test
  void umbralFormKeepsAWalkerOrMoverUnseenWhileAHookAllowsIt() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);
    Subscription walking = UmbralForm.allowWalking(TEST, (PlayerRef who) -> true);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));

    pulse(umbral);
    assertThat(umbral.hidden(player)).isTrue();
    walking.cancel();
    adapt.post(new PlayerToggleSneakEvent(player, false));
    pulse(umbral);
    assertThat(umbral.hidden(player)).isFalse();

    player.setSprinting(true);
    umbral.allowMoving(player.uuid(), 8D);
    pulse(umbral);
    assertThat(umbral.hidden(player)).isTrue();
    umbral.allowMoving(player.uuid(), 0D);
    pulse(umbral);
    assertThat(umbral.hidden(player)).isFalse();
  }

  @Test
  void aPostureContributorKeepsTheSprinterUnseenWithoutInvisibility() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);
    player.setSprinting(true);
    subscriptions.add(UmbralForm.contributePosture(TEST, (PlayerRef who, UmbralForm.Posture posture) ->
        posture == UmbralForm.Posture.SPRINT));
    umbral.addArmor(player, 0D);

    pulse(umbral);

    assertThat(umbral.cloaked(player)).isTrue();
    assertThat(umbral.hidden(player)).isFalse();
  }

  @Test
  void phantomDecoyReportsStrikesDoublesAndFindsAStandBehind() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    floor();
    StealthShadowDecoy decoys = adaptation(StealthShadowDecoy.class);
    AtomicInteger struck = new AtomicInteger();
    AtomicInteger hitSeen = new AtomicInteger();
    AtomicReference<Loc> doubled = new AtomicReference<>();
    subscriptions.add(PhantomDecoy.onDecoyStruck((PlayerRef owner, LivingRef attacker, EntityRef decoy) ->
        struck.incrementAndGet()));
    subscriptions.add(StealthShadowDecoy.onDecoyHit((java.util.UUID owner, LivingRef attacker) -> hitSeen.incrementAndGet()));
    subscriptions.add(PhantomDecoy.onDouble((PlayerRef owner, Loc at) -> doubled.set(at)));

    EntityRef anchor = phantom.spawnDecoy(player, new Loc(world, 3.5D, 61D, 0.5D), 6D, 4_000L, null);
    adapt.post(hit(anchor, mob(5.5D, 0.5D, 0F)));
    decoys.spawnDouble(phantom, player, new Loc(world, -3.5D, 61D, 0.5D), 40, 8D, (MobRef mob) -> true, 1);

    assertThat(struck.get()).isEqualTo(1);
    assertThat(hitSeen.get()).isEqualTo(1);
    assertThat(doubled.get()).as("double spot").isNotNull();
    assertThat(doubled.get().x()).isEqualTo(-3.5D);
    StealthRewardGuardsTest.TestMob away = mob(0.5D, 4.5D, 0F);
    assertThat(phantom.standBehind(player, away, 16D)).as("stand behind").isNotNull();
  }

  @Test
  void aFreeShadowStepCanCrossAcceptedBlocks() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    floor();
    StealthRewardGuardsTest.TestMob away = mob(0.5D, 4.5D, 180F);
    world.set(0, 62, 2, "dirt").set(0, 63, 2, "dirt");

    assertThat(phantom.standBehind(player, away, 16D)).isNull();
    assertThat(phantom.stepBehind(player, away, 1, true, (art.arcane.adapt.platform.world.BlockRef block) -> false, 4))
        .isFalse();
    assertThat(phantom.stepBehind(player, away, 1, true, (art.arcane.adapt.platform.world.BlockRef block) -> true, 4))
        .isTrue();
    adapt.awaitTicks(() -> player.location().z() > 4.5D, 2_000L);

    assertThat(player.location().z()).isGreaterThan(4.5D);
  }

  @Test
  void shadowmeldBreaksOnInteractUnlessExemptOrSpared() {
    StealthShadowmeld meld = adaptation(StealthShadowmeld.class);
    profile.getData().getSkillLine("stealth").setAdaptation(meld, 1);

    assertThat(meld.meld(player, 200)).isTrue();
    Subscription exempt = StealthShadowmeld.exemptInteraction(TEST, (PlayerInteractEvent e) -> true);
    adapt.post(interact());
    platform.scheduler().advance(1);
    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
    exempt.cancel();

    StealthShadowmeld.spare(player, art.arcane.adapt.api.AdaptApi.clock().millis() + 5_000L);
    adapt.post(interact());
    adapt.post(hit(mob(2.5D, 0.5D, 0F), player));
    platform.scheduler().advance(1);
    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
  }

  @Test
  void shadowmeldBreaksOnAPlainInteractAndStartsForASneaker() {
    StealthShadowmeld meld = adaptation(StealthShadowmeld.class);
    profile.getData().getSkillLine("stealth").setAdaptation(meld, 1);
    meld.meld(player, 200);

    adapt.post(interact());
    platform.scheduler().advance(1);
    assertThat(StealthShadowmeld.isMelded(player)).isFalse();

    assertThat(meld.start(player)).isFalse();
    player.setSneaking(true);
    assertThat(meld.start(player)).isTrue();
    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
  }

  @Test
  void aDelayScaleShortensTheMeldDelay() {
    StealthShadowmeld meld = adaptation(StealthShadowmeld.class);
    profile.getData().getSkillLine("stealth").setAdaptation(meld, 1);
    meld.getConfig().meldDelayStartMillis = 60_000L;
    meld.getConfig().meldDelayEndMillis = 60_000L;
    subscriptions.add(StealthShadowmeld.delayScale(TEST, (PlayerRef who) -> 1_000D));

    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.awaitTicks(() -> StealthShadowmeld.isMelded(player), 8_000L);

    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
  }

  @Test
  void aThrownPelletReportsItsCloudCentre() {
    StealthSmokePellet pellet = adaptation(StealthSmokePellet.class);
    profile.getData().getSkillLine("stealth").setAdaptation(pellet, 1);
    FakeItem gunpowder = FakeItem.of("gunpowder");
    gunpowder.setAmount(8);
    player.holding(gunpowder);
    AtomicReference<Loc> thrown = new AtomicReference<>();
    subscriptions.add(StealthSmokePellet.onThrow((PlayerRef who, Loc at) -> thrown.set(at)));

    adapt.post(new PlayerToggleSneakEvent(player, true));

    assertThat(thrown.get()).isNotNull();
  }

  @Test
  void aPelletVariantIsSpentAsAPelletAndReportsItsKind() {
    mutate();
    learn(PhantomDecoy.class, 1);
    floor();
    Id kind = Id.adapt("test/ember_pellet");
    CustomItem.Definition<CustomItem.Plain> variant =
        ToolItems.plain(kind, Id.minecraft("fire_charge")).maxStackSize(64).build();
    subscriptions.add(SmokePellet.registerVariant(variant, kind));
    ItemRef stack = variant.create(2);
    player.inventory().addItem(stack);
    AtomicReference<Id> spent = new AtomicReference<>();
    subscriptions.add(PhantomDecoy.onDecoy(new PhantomDecoy.DecoyListener() {
      @Override
      public void spawned(PlayerRef owner, EntityRef anchor, Id pellet) {
        spent.set(pellet);
      }
    }));

    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);

    assertThat(spent.get()).isEqualTo(kind);
  }

  @Test
  void aRecipeUnlockEndsWithItsSubscription() {
    Subscription unlock = StealthSmokePellet.unlockRecipe(TEST, (PlayerRef who) -> true);
    assertThat(StealthSmokePellet.recipeUnlocked(player)).isTrue();
    unlock.cancel();

    assertThat(StealthSmokePellet.recipeUnlocked(player)).isFalse();
  }

  private void floor() {
    for (int x = -6; x <= 6; x++) {
      for (int z = -4; z <= 8; z++) {
        world.set(x, 60, z, "stone");
      }
    }
  }

  private void pulse(UmbralForm umbral) {
    umbral.onTick();
    platform.scheduler().advance(1);
  }

  private PlayerInteractEvent interact() {
    return new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, player.inventory().mainHand(),
        null, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT);
  }

  private static EntityDamageByEntityEvent hit(EntityRef target, EntityRef attacker) {
    return new EntityDamageByEntityEvent(target, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY);
  }

  private FakeProjectile arrow(EntityRef shooter) {
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 0.5D, 62D, 1.5D)));
    arrow.setShooter(shooter);
    return arrow;
  }

  private StealthRewardGuardsTest.TestMob mob(double x, double z, float yaw) {
    StealthRewardGuardsTest.TestMob mob = world.add(new StealthRewardGuardsTest.TestMob(Id.minecraft("pillager"), new Loc(world, x, 61D, z, yaw, 0F)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return mob;
  }

  private StealthCore core() {
    return adaptation(StealthCore.class);
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("stealth", "swords")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("stealth"), registry.getSkill("swords"), "Shade"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("stealth").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("stealth")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    return registry.getSkill("stealth").getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseGet(() -> upgrade(type));
  }
}
