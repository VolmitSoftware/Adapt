package art.arcane.adapt.content.adaptation.rift.upgraded;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.rift.RiftAnchors;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks pair abilities use on Phase Step, Pocket Realm and the void escape. */
class RiftUpgradeHooksTest {
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("HookWalker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    mutate();
    for (int x = -45; x <= 45; x++) {
      for (int z = -45; z <= 45; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    ReportedJumps.reporting(player.uuid(), false);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onBlinkHearsTheDepartureOfAPhaseStep() {
    learn(PhaseStep.class, 1);
    AtomicReference<Loc> from = new AtomicReference<>();
    Loc origin = player.location();
    subscriptions.add(PhaseStep.onBlink((PlayerRef p, Loc departed) -> from.set(departed)));

    doubleJump();

    assertThat(from.get()).isNotNull();
    assertThat(from.get().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void anInterceptThatConsumesThePressStopsTheBlink() {
    learn(PhaseStep.class, 1);
    AtomicInteger presses = new AtomicInteger();
    Loc origin = player.location();
    subscriptions.add(PhaseStep.intercept(Id.adapt("test/consume"), new PhaseStep.Intercept() {
      @Override
      public boolean claims(PlayerRef p) {
        return p.uuid().equals(player.uuid());
      }

      @Override
      public PhaseStep.Outcome blink(PlayerRef p, Loc at, @Nullable Loc aimed) {
        presses.incrementAndGet();
        return PhaseStep.Outcome.consumed();
      }
    }));

    doubleJump();

    assertThat(presses.get()).isEqualTo(1);
    assertThat(player.location().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void anInterceptCanRedirectTheBlink() {
    learn(PhaseStep.class, 1);
    Loc spot = new Loc(platform.world(), 8.5D, 61D, 8.5D);
    subscriptions.add(PhaseStep.intercept(Id.adapt("test/redirect"), new PhaseStep.Intercept() {
      @Override
      public boolean claims(PlayerRef p) {
        return p.uuid().equals(player.uuid());
      }

      @Override
      public PhaseStep.Outcome blink(PlayerRef p, Loc at, @Nullable Loc aimed) {
        return PhaseStep.Outcome.redirect(spot, true);
      }
    }));

    doubleJump();

    assertThat(player.location().distance(spot)).isLessThan(0.5D);
  }

  @Test
  void interceptBlinkTakesThePressWithoutMoving() {
    learn(PhaseStep.class, 1);
    Loc origin = player.location();
    subscriptions.add(PhaseStep.interceptBlink((PlayerRef p) -> p.uuid().equals(player.uuid())));

    doubleJump();

    assertThat(player.location().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void aCostOverrideWaivesThePearlAndTheHeart() {
    learn(PhaseStep.class, 1);
    player.setHealth(20D);
    player.inventory().setItem(10, new FakeItem(ENDER_PEARL, 2));
    Loc origin = player.location();
    subscriptions.add(PhaseStep.costOverride(new PhaseStep.Cost() {
      @Override
      public PhaseStep.@Nullable Payment pay(PlayerRef p, @Nullable LivingRef swapTarget) {
        return new PhaseStep.Payment(Id.adapt("test/free"), 0D);
      }

      @Override
      public void refund(PlayerRef p, PhaseStep.Payment paid) {
      }
    }));

    doubleJump();

    assertThat(player.location().distance(origin)).isGreaterThan(10D);
    assertThat(pearls()).isEqualTo(2);
    assertThat(player.health()).isEqualTo(20D);
  }

  @Test
  void aFreeChargeSkipsThePearl() {
    PhaseStep step = learn(PhaseStep.class, 1);
    player.inventory().setItem(10, new FakeItem(ENDER_PEARL, 2));
    subscriptions.add(PhaseStep.freeCharge((PlayerRef p) -> p.uuid().equals(player.uuid())));

    doubleJump();

    assertThat(pearls()).isEqualTo(2);
    assertThat(step.lastPearlSpend(player)).isZero();
  }

  @Test
  void lastPearlSpendRecordsAPlainPearlBlink() {
    PhaseStep step = learn(PhaseStep.class, 1);
    player.inventory().setItem(10, new FakeItem(ENDER_PEARL, 2));
    long before = System.currentTimeMillis();

    doubleJump();

    assertThat(step.lastPearlSpend(player)).isGreaterThanOrEqualTo(before);
  }

  @Test
  void anOverriddenBlinkClearsTheLastPearlSpend() {
    PhaseStep step = learn(PhaseStep.class, 1);
    player.inventory().setItem(10, new FakeItem(ENDER_PEARL, 2));
    AtomicBoolean free = new AtomicBoolean(false);
    subscriptions.add(PhaseStep.freeCharge((PlayerRef p) -> free.get()));

    doubleJump();
    assertThat(step.lastPearlSpend(player)).isPositive();
    free.set(true);
    assertThat(step.rearm(player)).isTrue();
    doubleJump();

    assertThat(step.lastPearlSpend(player)).isZero();
    assertThat(pearls()).isEqualTo(1);
  }

  @Test
  void aCooldownOverrideLetsTheNextBlinkComeSooner() {
    learn(PhaseStep.class, 1);
    player.setHealth(20D);
    subscriptions.add(PhaseStep.cooldownOverride((PlayerRef p) -> p.uuid().equals(player.uuid()) ? 1L : 0L));

    doubleJump();
    sleep(5L);
    doubleJump();

    assertThat(player.health()).isEqualTo(18D);
  }

  @Test
  void rearmClearsTheCooldown() {
    PhaseStep step = learn(PhaseStep.class, 1);
    player.setHealth(20D);

    doubleJump();
    assertThat(step.rearm(player)).isTrue();
    doubleJump();

    assertThat(player.health()).isEqualTo(18D);
  }

  @Test
  void aDistanceContributionCarriesTheServerBlinkFarther() {
    PhaseStep step = learn(PhaseStep.class, 1);
    UUID self = player.uuid();
    PhaseStep.contribute(Id.adapt("test/reach"), RiftBlinkKernel.DISTANCE,
        (PlayerRef p) -> p.uuid().equals(self) ? 44D : 0D);
    Loc origin = player.location();

    doubleJump();

    assertThat(player.location().distance(origin)).isGreaterThan(step.getDistance(1) + 2D);
  }

  @Test
  void aBlinkWithNoPriceFizzlesAndTellsTheListener() {
    learn(PhaseStep.class, 1);
    player.setHealth(1D);
    AtomicInteger fizzles = new AtomicInteger();
    UUID self = player.uuid();
    PhaseStep.onFizzle(Id.adapt("test/fizzle"), (PlayerRef p) -> {
      if (p.uuid().equals(self)) {
        fizzles.incrementAndGet();
      }
    });

    doubleJump();

    assertThat(fizzles.get()).isEqualTo(1);
  }

  @Test
  void blinkToMovesToTheSpotAndPaysWhenAsked() {
    PhaseStep step = learn(PhaseStep.class, 1);
    player.setHealth(20D);
    Loc spot = new Loc(platform.world(), 5.5D, 61D, 0.5D);

    assertThat(step.blinkTo(player, spot, true)).isTrue();
    platform.scheduler().advance(1);

    assertThat(player.location().distance(spot)).isLessThan(0.5D);
    assertThat(player.health()).isEqualTo(19D);
  }

  @Test
  void blinkToIsRefusedWithoutPhaseStep() {
    PhaseStep step = upgrade(PhaseStep.class);

    assertThat(step.blinkTo(player, new Loc(platform.world(), 5.5D, 61D, 0.5D), false)).isFalse();
  }

  @Test
  void aTagFromAnotherSourceIsReadableAndSwappedWith() {
    PhaseStep step = learn(PhaseStep.class, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), 6.5D, 61D, 0.5D);
    Id source = Id.adapt("test/tag");
    AtomicReference<Id> tagged = new AtomicReference<>();
    AtomicReference<Id> swapped = new AtomicReference<>();
    subscriptions.add(PhaseStep.onTag((PlayerRef p, LivingRef target, Id from, long expiresAt) -> tagged.set(from)));
    subscriptions.add(PhaseStep.onSwap((PlayerRef p, LivingRef target, Loc casterFrom, Loc targetTo, Id from) ->
        swapped.set(from)));
    Loc origin = player.location();

    assertThat(step.tag(player, zombie, source, 5000L)).isTrue();
    assertThat(step.tagged(player)).isNotNull();
    assertThat(step.tagged(player).source()).isEqualTo(source);
    assertThat(tagged.get()).isEqualTo(source);

    doubleJump();

    assertThat(zombie.location().distance(origin)).isLessThan(0.5D);
    assertThat(swapped.get()).isEqualTo(source);
    assertThat(step.tagged(player)).isNull();
  }

  @Test
  void swapReachStretchesHowFarATagStillSwaps() {
    PhaseStep step = learn(PhaseStep.class, 3);
    FakeLiving zombie = MutationKit.zombie(platform.world(), step.getDistance(3) + 6.5D, 61D, 0.5D);
    Id source = Id.adapt("test/far");
    subscriptions.add(PhaseStep.swapReach((PlayerRef p, Id from) -> source.equals(from) ? 10D : 0D));
    Loc origin = player.location();

    step.tag(player, zombie, source, 5000L);
    doubleJump();

    assertThat(zombie.location().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void anEmptyLeftClickHandlerTakesThePunchBeforePocketRealm() {
    learn(PocketRealm.class, 1);
    UUID self = player.uuid();
    AtomicInteger taken = new AtomicInteger();
    PocketRealm.onEmptyLeftClick((PlayerRef p) -> p.uuid().equals(self) && taken.incrementAndGet() > 0);
    player.setSneaking(true);
    player.holding(FakeItem.empty());

    adapt.post(new PlayerInteractEvent(player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, FakeItem.empty(), null,
        null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(taken.get()).isEqualTo(1);
    assertThat(player.openMenuInventory()).isNotSameAs(player.enderChest());
  }

  @Test
  void breakingAnAnchorTellsTheLostListenerAndPrimaryFindsTheFirst() {
    PocketRealm realm = learn(PocketRealm.class, 1);
    List<RiftAnchors.Anchor> lost = new ArrayList<>();
    subscriptions.add(PocketRealm.onAnchorLost(lost::add));
    player.holding(anchorItem(realm, 2));
    place(2);

    assertThat(RiftAnchors.primary(player.uuid())).isNotNull();
    assertThat(RiftAnchors.primary(player.uuid()).x()).isEqualTo(2);

    adapt.post(new BlockBreakEvent(player, platform.world().blockAt(2, 61, 0), true, 0));

    assertThat(lost).hasSize(1);
    assertThat(RiftAnchors.primary(player.uuid())).isNull();
  }

  @Test
  void primaryAnchorPrefersAnAnchorBlockAndAWaystoneIsNeverReportedLost() {
    PocketRealm realm = learn(PocketRealm.class, 1);
    List<RiftAnchors.Anchor> lost = new ArrayList<>();
    subscriptions.add(PocketRealm.onAnchorLost(lost::add));
    RiftAnchors.Anchor waystone = realm.addWaystone(player, new Loc(platform.world(), 20D, 61D, 0D), "structure:a",
        "A");
    assertThat(waystone).isNotNull();
    assertThat(realm.primaryAnchor(player.uuid())).isEqualTo(waystone);

    player.holding(anchorItem(realm, 1));
    place(2);

    assertThat(realm.primaryAnchor(player.uuid()).blockless()).isFalse();
    assertThat(realm.primaryAnchor(player.uuid()).x()).isEqualTo(2);
    assertThat(realm.removeWaystone(player, waystone)).isTrue();
    assertThat(lost).isEmpty();
  }

  @Test
  void anAnchorStoreTellsItsLostListenerWhenABlockAnchorIsRemoved() {
    RiftAnchors store = RiftAnchors.load();
    List<RiftAnchors.Anchor> lost = new ArrayList<>();
    store.onLost(lost::add);
    platform.world().set(6, 61, 0, "lodestone");
    RiftAnchors.Anchor anchor = store.add(player.uuid(), platform.world().blockAt(6, 61, 0), 4);
    assertThat(anchor).isNotNull();

    assertThat(store.remove(anchor)).isTrue();

    assertThat(lost).containsExactly(anchor);
  }

  @Test
  void waystoneRulesGiveWaystonesTheirOwnCap() {
    PocketRealm realm = learn(PocketRealm.class, 1);
    UUID self = player.uuid();
    PocketRealm.waystoneRules(Id.adapt("test/waystones"), (PlayerRef p) -> p.uuid().equals(self) ? 3 : 0,
        (PlayerRef p) -> 500L, (PlayerRef p) -> false);
    player.holding(anchorItem(realm, 3));
    place(2);
    place(4);

    assertThat(realm.addWaystone(player, new Loc(platform.world(), 20D, 61D, 0D), "structure:a", "A")).isNotNull();
    assertThat(realm.addWaystone(player, new Loc(platform.world(), 22D, 61D, 0D), "structure:b", "B")).isNotNull();
    assertThat(realm.addWaystone(player, new Loc(platform.world(), 24D, 61D, 0D), "structure:c", "C")).isNotNull();
    assertThat(realm.addWaystone(player, new Loc(platform.world(), 26D, 61D, 0D), "structure:d", "D")).isNull();
    assertThat(RiftAnchors.load().of(player.uuid())).hasSize(5);
  }

  @Test
  void aVoidEscapeDestinationReplacesTheRandomSpot() {
    learn(Voidborn.class, 1);
    player.inventory().addItem(new FakeItem(ENDER_PEARL, 2));
    player.setHealth(4D);
    Loc spot = new Loc(platform.world(), 12.5D, 61D, 12.5D);
    AtomicReference<EntityRef> killer = new AtomicReference<>();
    FakeLiving zombie = MutationKit.zombie(platform.world(), 2.5D, 61D, 0.5D);
    subscriptions.add(RiftVoidEscape.destination((PlayerRef p, @Nullable EntityRef by) -> {
      killer.set(by);
      return p.uuid().equals(player.uuid()) ? spot : null;
    }));

    adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
    platform.scheduler().advance(1);

    assertThat(player.location().distance(spot)).isLessThan(0.5D);
    assertThat(killer.get()).isSameAs(zombie);
  }

  @Test
  void aVoidEscapeWithNoOverrideStillFindsItsOwnSpot() {
    learn(Voidborn.class, 1);
    player.inventory().addItem(new FakeItem(ENDER_PEARL, 2));
    player.setHealth(4D);
    Loc origin = player.location();
    subscriptions.add(RiftVoidEscape.destination((PlayerRef p, @Nullable EntityRef by) -> null));

    EntityDamageEvent hit = adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 10D,
        FinalDamage.IDENTITY));
    platform.scheduler().advance(1);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(player.location().distance(origin)).isGreaterThan(1D);
  }

  private void place(int x) {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), platform.world().blockAt(x, 60, 0), BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
    platform.scheduler().advance(2 + (int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
  }

  private static ItemRef anchorItem(PocketRealm realm, int amount) {
    MutationTool<?> tool = realm.getTools().getFirst();
    ItemRef item = ((RiftAnchor) tool).create(CustomItem.Plain.INSTANCE);
    item.setMaxStackSize(64);
    item.setAmount(amount);
    return item;
  }

  private void doubleJump() {
    ReportedJumps.reporting(player.uuid(), true);
    player.setOnGround(true);
    move();
    player.setOnGround(false);
    press();
    press();
    platform.scheduler().advance(1);
  }

  private void press() {
    ReportedJumps.report(player.uuid(), true);
    ReportedJumps.report(player.uuid(), false);
    move();
  }

  private void move() {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location()));
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private int pearls() {
    int count = 0;
    for (ItemRef stack : player.inventory().contents()) {
      if (stack != null && stack.type().equals(ENDER_PEARL)) {
        count += stack.amount();
      }
    }
    return count;
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("rift", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("rift"), registry.getSkill("stealth"),
        "HookWalker")).isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("rift").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("rift")).getUpgrades().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
  }
}
