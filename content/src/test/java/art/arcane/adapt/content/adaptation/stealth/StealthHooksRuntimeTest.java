package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.SmokePellet;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.CopperGolemState;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.MobGoalsRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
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
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class StealthHooksRuntimeTest {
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
  void aUnseenMarkLastsForItsTicksAndNeverLandsOnABoss() {
    TestMob mob = mob(2.5D);
    TestMob boss = mob(3.5D);
    boss.trait(EntityTrait.BOSS);

    StealthUnseen.mark(mob, player, 20);
    StealthUnseen.mark(boss, player, 20);

    assertThat(StealthUnseen.marked(mob, player)).isTrue();
    assertThat(StealthUnseen.isMarked(mob, player)).isTrue();
    assertThat(StealthUnseen.isMarked(boss, player)).isFalse();
    platform.scheduler().advance(1);
    assertThat(StealthUnseen.isMarked(mob, player)).isTrue();
  }

  @Test
  void aMarkedMobDropsItsTargetOnTheOwner() {
    TestMob mob = mob(2.5D);
    mob.setTarget(player);

    StealthUnseen.mark(mob, player, 40);
    platform.scheduler().advance(2);

    assertThat(mob.target()).isNull();
  }

  @Test
  void aMarkHidesThePlayerFromThatMobOnly() {
    mutate();
    StealthCore core = adaptation(StealthCore.class);
    TestMob mob = mob(2.5D);

    assertThat(core.isUndetected(player, mob)).isFalse();
    StealthUnseen.mark(mob, player, 20);

    assertThat(core.unseenBy(player, mob)).isTrue();
    assertThat(core.isUndetected(player, mob)).isTrue();
  }

  @Test
  void quietHitWindowsOpenForTheNamedTargetOnly() {
    TestMob mob = mob(2.5D);

    StealthCore.quietHit(player, mob.uuid(), 20);

    assertThat(StealthCore.isQuietHit(player.uuid(), mob.uuid())).isTrue();
    assertThat(StealthCore.isQuietHit(player.uuid(), UUID.randomUUID())).isFalse();
  }

  @Test
  void backstabMultiplierIsOneAndNoRevealIsRecordedWithoutSilentStep() {
    StealthCore core = adaptation(StealthCore.class);
    assertThat(core.backstabMultiplier(player)).isEqualTo(1D);
    assertThat(StealthCore.revealedAt(player.uuid())).isZero();
  }

  @Test
  void executionRefusesBossesPlayersAndTargetsOverTheCap() {
    TestMob mob = mob(2.5D);
    TestMob boss = mob(3.5D);
    boss.trait(EntityTrait.BOSS);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);

    assertThat(StealthExecution.execute(player, boss, 100D, true, false, null)).isFalse();
    assertThat(StealthExecution.execute(player, mob, 10D, true, false, null)).isFalse();
    assertThat(StealthExecution.cap(player, mob)).isZero();
    assertThat(StealthExecution.execute(player, mob, 20D, true, false, null)).isTrue();
    assertThat(StealthExecution.executedBy(mob)).isEqualTo(player.uuid());
  }

  @Test
  void anExcludedTargetIsIgnoredUntilTheTime() {
    TestMob mob = mob(2.5D);

    StealthExecution.exclude(mob, player.uuid(), System.currentTimeMillis() + 60_000L);

    assertThat(StealthExecution.isExcluded(mob, player.uuid())).isTrue();
    assertThat(StealthExecution.isExcluded(mob, UUID.randomUUID())).isFalse();
  }

  @Test
  void deathMarkReportsExecutionsAndRunsTheCapThroughModifiers() {
    mutate();
    DeathMark mark = learn(DeathMark.class, 1);
    AtomicReference<LivingRef> executed = new AtomicReference<>();
    subscriptions.add(DeathMark.onExecute((art.arcane.adapt.platform.entity.PlayerRef who, LivingRef target) -> executed.set(target)));
    subscriptions.add(DeathMark.capModifier(Id.adapt("test/cap"), (art.arcane.adapt.platform.entity.PlayerRef who, LivingRef target, double cap) -> cap + 5D));
    TestMob mob = mob(2.5D);
    player.setSneaking(true);

    double plain = mark.getHealthCap(1);
    assertThat(mark.cap(player, mob)).isCloseTo(plain + 5D, within(1.0E-9D));
    assertThat(StealthExecution.cap(player, mob)).isCloseTo(plain + 5D, within(1.0E-9D));
    adapt.post(new EntityDamageByEntityEvent(mob, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 1D, false, FinalDamage.IDENTITY));

    assertThat(executed.get()).isSameAs(mob);
  }

  @Test
  void deathMarkCooldownCanBeClearedAndCut() {
    mutate();
    DeathMark mark = learn(DeathMark.class, 1);
    TestMob mob = mob(2.5D);
    assertThat(StealthExecution.execute(player, mob, 100D, false, false, null)).isTrue();
    TestMob second = mob(3.5D);
    assertThat(StealthExecution.execute(player, second, 100D, false, false, null)).isFalse();

    mark.reduceCooldown(player, 0.5D);
    assertThat(StealthExecution.execute(player, second, 100D, false, false, null)).isFalse();
    mark.resetCooldown(player);
    assertThat(StealthExecution.execute(player, second, 100D, false, false, null)).isTrue();
  }

  @Test
  void umbralFormVanishHidesAnUnlearnedPlayerAndKeepOnBreakIsReadable() {
    mutate();
    UmbralForm umbral = learn(UmbralForm.class, 1);

    umbral.vanish(player, 40);
    platform.scheduler().advance(1);

    assertThat(umbral.cloaked(player)).isTrue();
    assertThat(UmbralForm.keepsOnBreak(player)).isFalse();
    Subscription keep = UmbralForm.keepOnBreak((art.arcane.adapt.platform.entity.PlayerRef who) -> true);
    assertThat(UmbralForm.keepsOnBreak(player)).isTrue();
    keep.cancel();
    assertThat(UmbralForm.keepsOnBreak(player)).isFalse();
  }

  @Test
  void phantomDecoyHooksSeeSpawnPlacementAndTheSwapEnd() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    player.inventory().addItem(pellets(phantom, 2));
    AtomicInteger spawned = new AtomicInteger();
    AtomicInteger swapped = new AtomicInteger();
    AtomicInteger ended = new AtomicInteger();
    AtomicReference<Id> pelletKind = new AtomicReference<>(Id.adapt("unset"));
    subscriptions.add(PhantomDecoy.onDecoy(new PhantomDecoy.DecoyListener() {
      @Override
      public void spawned(art.arcane.adapt.platform.entity.PlayerRef owner, EntityRef anchor, Id pellet) {
        spawned.incrementAndGet();
        pelletKind.set(pellet);
      }

      @Override
      public void swapped(art.arcane.adapt.platform.entity.PlayerRef owner, EntityRef anchor, Loc from, Loc to) {
        swapped.incrementAndGet();
      }
    }));
    subscriptions.add(PhantomDecoy.onDecoyEnd((art.arcane.adapt.platform.entity.PlayerRef owner, EntityRef anchor) -> ended.incrementAndGet()));
    subscriptions.add(PhantomDecoy.placement(Id.adapt("test/place"), new PhantomDecoy.Placement() {
      @Override
      public Loc spot(art.arcane.adapt.platform.entity.PlayerRef who) {
        return new Loc(world, 4.5D, 61D, 0.5D);
      }

      @Override
      public double swapRange(art.arcane.adapt.platform.entity.PlayerRef who, double base) {
        return base * 2D;
      }
    }));

    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);

    StealthShadowDecoy decoys = adaptation(StealthShadowDecoy.class);
    assertThat(spawned.get()).isEqualTo(1);
    assertThat(pelletKind.get()).isNull();
    assertThat(decoys.activeDecoyAnchor(player.uuid()).location().x()).isCloseTo(4.5D, within(1.0E-9D));

    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
    adapt.awaitTicks(() -> swapped.get() > 0, 2_000L);

    assertThat(swapped.get()).isEqualTo(1);
    assertThat(ended.get()).isEqualTo(1);
  }

  @Test
  void aSwapTargetHookChoosesTheBodyTheSwapGoesTo() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    player.inventory().addItem(pellets(phantom, 1));
    adapt.post(new PlayerToggleSneakEvent(player, true));
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);
    EntityRef other = world.add(mob(9.5D));
    subscriptions.add(PhantomDecoy.swapTarget(Id.adapt("test/pick"), (art.arcane.adapt.platform.entity.PlayerRef who, EntityRef standing) -> other));

    adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(), player.inventory().offHand()));
    adapt.awaitTicks(() -> player.location().x() > 5D, 2_000L);

    assertThat(player.location().x()).isCloseTo(9.5D, within(1.0E-9D));
  }

  @Test
  void aStepPressClaimTakesThePelletUseBeforeShadowStep() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    AtomicInteger claimed = new AtomicInteger();
    subscriptions.add(PhantomDecoy.onStepPress(Id.adapt("test/claim"), (art.arcane.adapt.api.mutation.ToolUse use) -> {
      claimed.incrementAndGet();
      return true;
    }));
    TestMob mob = mob(2.5D);
    player.holding(pellets(phantom, 3));
    player.setSneaking(true);

    adapt.post(new art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent(player, mob,
        art.arcane.adapt.platform.entity.Hand.MAIN_HAND, null));
    platform.scheduler().advance(2);

    assertThat(claimed.get()).isEqualTo(1);
    assertThat(player.location().x()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void retargetToSendsHuntersToTheStandInAndSparesBosses() {
    mutate();
    TestMob hunter = mob(2.5D);
    hunter.setTarget(player);
    TestMob boss = mob(3.5D);
    boss.trait(EntityTrait.BOSS);
    boss.setTarget(player);
    TestMob standIn = mob(5.5D);

    int switched = PhantomDecoy.retargetTo(player, standIn, 16D, 40);
    platform.scheduler().advance(2);

    assertThat(switched).isEqualTo(1);
    assertThat(hunter.target()).isSameAs(standIn);
    assertThat(boss.target()).isSameAs(player);
    EntityTargetEvent later = adapt.post(new EntityTargetEvent(hunter, player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
    assertThat(later.target()).isSameAs(standIn);
  }

  @Test
  void aHookDecoyStandsWithItsOwnHealth() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    AtomicInteger spawned = new AtomicInteger();
    subscriptions.add(PhantomDecoy.onDecoy(new PhantomDecoy.DecoyListener() {
      @Override
      public void spawned(art.arcane.adapt.platform.entity.PlayerRef owner, EntityRef anchor, Id pellet) {
        spawned.incrementAndGet();
      }
    }));

    EntityRef anchor = phantom.spawnDecoy(player, new Loc(world, 3.5D, 61D, 0.5D), 6D, 4_000L, null);

    assertThat(anchor).isNotNull();
    assertThat(spawned.get()).isEqualTo(1);
    assertThat(adaptation(StealthShadowDecoy.class).activeDecoyAnchor(player.uuid())).isSameAs(anchor);
  }

  @Test
  void cloudAndThrowListenersSeeThePelletAndTheRecipeGrantsAreReadable() {
    StealthSmokePellet pellet = adaptation(StealthSmokePellet.class);
    AtomicReference<StealthSmoke.Cloud> seen = new AtomicReference<>();
    subscriptions.add(StealthSmokePellet.onCloud((art.arcane.adapt.platform.entity.PlayerRef who, StealthSmoke.Cloud cloud) -> seen.set(cloud)));
    Loc at = new Loc(world, 4.5D, 61D, 0.5D);

    pellet.cloud(player, at);

    assertThat(seen.get()).isNotNull();
    assertThat(seen.get().center().x()).isCloseTo(4.5D, within(1.0E-9D));
    assertThat(StealthSmokePellet.recipeUnlocked(player)).isFalse();
    StealthSmokePellet.unlockRecipe(Id.adapt("test/recipe"), (art.arcane.adapt.platform.entity.PlayerRef who) -> true);
    assertThat(StealthSmokePellet.recipeUnlocked(player)).isTrue();
  }

  @Test
  void shadowmeldGrantMeldsThePlayerForTheTicks() {
    StealthShadowmeld.grant(player, 40);
    platform.scheduler().advance(1);

    assertThat(StealthShadowmeld.isMelded(player)).isTrue();
  }

  @Test
  void assassinateExposesItsCapAndStrikeMath() {
    StealthAssassinate assassinate = adaptation(StealthAssassinate.class);

    assertThat(assassinate.healthCap(player)).isZero();
    assertThat(StealthAssassinate.computeStrike(8D, 2D, 30D)).isEqualTo(16D);
    assertThat(StealthAssassinate.computeStrike(8D, 5D, 30D)).isEqualTo(30D);
  }

  @Test
  void umbralRecoveryRefundsHungerOnlyForAPlayerWhoLearnedIt() {
    StealthUmbralRecovery recovery = adaptation(StealthUmbralRecovery.class);
    player.setFoodLevel(10);

    recovery.refundHunger(player);
    assertThat(player.foodLevel()).isEqualTo(10);

    profile.getData().getSkillLine("stealth").setAdaptation(recovery, 1);
    recovery.refundHunger(player);
    assertThat(player.foodLevel()).isGreaterThan(10);
  }

  @Test
  void aDecoyOfTheOwnerCanBeExtendedByTicks() {
    mutate();
    PhantomDecoy phantom = learn(PhantomDecoy.class, 1);
    StealthShadowDecoy decoys = adaptation(StealthShadowDecoy.class);
    assertThat(decoys.extend(player.uuid(), 40)).isFalse();

    phantom.spawnDecoy(player, new Loc(world, 3.5D, 61D, 0.5D), 6D, 1_000L, null);

    assertThat(decoys.extend(player.uuid(), 40)).isTrue();
  }

  private ItemRef pellets(PhantomDecoy phantom, int amount) {
    ItemRef stack = ((SmokePellet) phantom.getTools().getFirst()).create(CustomItem.Plain.INSTANCE);
    stack.setAmount(amount);
    return stack;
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
    return SkillHost.of(registry.getSkill("stealth")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    return registry.getSkill("stealth").getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseGet(() -> upgrade(type));
  }

  private TestMob mob(double x) {
    TestMob mob = new TestMob(new Loc(world, x, 61D, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    return world.add(mob);
  }

  static final class TestMob extends FakeLiving implements MobRef {
    private LivingRef target;
    private boolean aware = true;

    private TestMob(Loc location) {
      super(Id.minecraft("pillager"), location);
    }

    @Override
    public LivingRef target() {
      return target;
    }

    @Override
    public void setTarget(LivingRef target) {
      this.target = target;
    }

    @Override
    public boolean isAware() {
      return aware;
    }

    @Override
    public void setAware(boolean aware) {
      this.aware = aware;
    }

    @Override
    public boolean pathTo(Loc destination, double speed) {
      return false;
    }

    @Override
    public boolean hasPath() {
      return false;
    }

    @Override
    public void stopPathing() {
    }

    @Override
    public void lookAt(Loc target) {
    }

    @Override
    public boolean rangedAttack(LivingRef target) {
      return false;
    }

    @Override
    public boolean isPlayerCreated() {
      return false;
    }

    @Override
    public void setPlayerCreated(boolean created) {
    }

    @Override
    public int weatheringStage() {
      return 0;
    }

    @Override
    public boolean isWaxed() {
      return false;
    }

    @Override
    public void setWeathering(int stage, boolean waxed) {
    }

    @Override
    public CopperGolemState copperGolemState() {
      return null;
    }

    @Override
    public void setCopperGolemState(CopperGolemState state) {
    }

    @Override
    public void setBurnsInDaylight(boolean burns) {
    }

    @Override
    public MobGoalsRef goals() {
      return null;
    }
  }
}
