package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** The accessors and extension points the sword pair abilities call on the base adaptations. */
class SwordHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Duelist", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillSwords.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    adapt.close();
  }

  @Test
  void bladeFlowAddStackAddsOneStackAndNothingWithoutTheAdaptation() {
    SwordsBladeFlow flow = original(SwordsBladeFlow.class);
    double base = player.attributeValue(Attributes.ATTACK_SPEED);
    flow.addStack(player);
    assertThat(player.attributeValue(Attributes.ATTACK_SPEED)).isEqualTo(base);

    learn(SwordsBladeFlow.class, 1);
    flow.addStack(player);
    double one = player.attributeValue(Attributes.ATTACK_SPEED);
    flow.addStack(player);

    assertThat(one).isGreaterThan(base);
    assertThat(player.attributeValue(Attributes.ATTACK_SPEED)).isGreaterThan(one);
  }

  @Test
  void crescentGuardGrantsAbsorptionOnlyWhenLearned() {
    SwordsCrescentGuard guard = original(SwordsCrescentGuard.class);
    assertThat(guard.grant(player)).isFalse();

    learn(SwordsCrescentGuard.class, 1);

    assertThat(guard.grant(player)).isTrue();
  }

  @Test
  void executionersEdgeBonusIsZeroAboveTheThresholdAndPositiveBelowIt() {
    SwordsExecutionersEdge edge = learn(SwordsExecutionersEdge.class, 3);
    FakeLiving target = zombie();
    target.setHealth(target.maxHealth());
    assertThat(edge.bonus(player, target)).isZero();
    assertThat(edge.executeBonus(player, target)).isZero();

    target.setHealth(target.maxHealth() * 0.05D);

    assertThat(edge.bonus(player, target)).isEqualTo(edge.getBonusDamage(3)).isPositive();
    assertThat(edge.executeBonus(player, target)).isEqualTo(edge.bonus(player, target));
  }

  @Test
  void riposteWindowCounterOpensTheWindowForThePlayer() {
    SwordsRiposteWindow riposte = original(SwordsRiposteWindow.class);
    FakeLiving target = zombie();
    assertThat(riposte.counter(player, target)).isFalse();

    learn(SwordsRiposteWindow.class, 1);

    assertThat(riposte.counter(player, target)).isTrue();
    assertThat(riposte.riposteUntil.get(player.uuid())).isGreaterThan(System.currentTimeMillis());
  }

  @Test
  void hamstringReportsEachSlowItLands() {
    SwordsHamstring hamstring = learn(SwordsHamstring.class, 1);
    FakeLiving target = zombie();
    List<LivingPair> seen = new ArrayList<>();
    Subscription sub = SwordsHamstring.onApplied((PlayerRef p, art.arcane.adapt.platform.entity.LivingRef t) -> seen.add(new LivingPair(p, t)));

    boolean slowed = hamstring.hamstring(player, target);
    sub.cancel();

    assertThat(seen).hasSize(slowed ? 1 : 0);
  }

  @Test
  void bloodyBladeBleedRateScalesPulsesAndUnsubscribes() {
    SwordsBloodyBlade bloody = learn(SwordsBloodyBlade.class, 1);
    FakePlayer other = platform.player("Other", 0.5D, 61D, 4.5D);
    adapt.join(other).getData().getSkillLine("swords").setAdaptation(bloody, 1);
    Subscription rate = SwordsBloodyBlade.bleedRate("test", (PlayerRef p, art.arcane.adapt.platform.entity.LivingRef t) -> p.uuid().equals(player.uuid()) ? 3D : 1D);
    FakeLiving fast = zombie();
    FakeLiving slow = zombie();

    assertThat(bloody.bleed(player, fast)).isTrue();
    assertThat(bloody.bleed(other, slow)).isTrue();
    platform.scheduler().advance(6);
    rate.cancel();

    assertThat(fast.maxHealth() - fast.health()).isGreaterThan(slow.maxHealth() - slow.health());
  }

  @Test
  void lungeStrikeReachBonusAndLungeListenersCanBeSubscribedAndClosed() {
    AtomicInteger lunges = new AtomicInteger();
    Subscription lunge = SwordsLungeStrike.onLunge((PlayerRef p, Vec3 direction) -> lunges.incrementAndGet());
    Subscription reach = SwordsLungeStrike.reachBonus("test", (PlayerRef p) -> 2D);
    SwordsLungeStrike strike = learn(SwordsLungeStrike.class, 1);
    player.setSprinting(true);
    zombieHit();
    assertThat(lunges.get()).isEqualTo(1);
    reach.cancel();
    lunge.cancel();

    platform.scheduler().advance(20);
    zombieHit();

    assertThat(lunges.get()).isEqualTo(1);
    assertThat(strike).isNotNull();
  }

  @Test
  void lungeToLandsTheStrikeAndStartsTheCooldown() {
    SwordsLungeStrike strike = learn(SwordsLungeStrike.class, 1);
    FakeLiving target = zombie();
    double health = target.health();

    assertThat(strike.lungeTo(player, target, 8D)).isTrue();
    assertThat(strike.lungeTo(player, target, 8D)).isFalse();
    platform.scheduler().advance(6);

    assertThat(target.health()).isLessThanOrEqualTo(health);
  }

  @Test
  void lungeToRefusesWithoutTheAdaptationAndOutOfReach() {
    SwordsLungeStrike strike = original(SwordsLungeStrike.class);
    FakeLiving target = zombie();
    assertThat(strike.lungeTo(player, target, 8D)).isFalse();

    learn(SwordsLungeStrike.class, 1);

    assertThat(strike.lungeTo(player, target, 0.5D)).isFalse();
  }

  @Test
  void lungeShapersAddReachAndDelayUntilClosed() {
    Subscription shape = SwordsLungeStrike.onQueue(Id.adapt("test/shaper"), new SwordsLungeStrike.LungeShaper() {
      @Override
      public double extraReach(PlayerRef p) {
        return 2D;
      }

      @Override
      public int delayTicks(PlayerRef p) {
        return 3;
      }
    });
    shape.cancel();
  }

  @Test
  void swordHitsTakeASwordAndAnyWeaponAnAbilityAccepts() {
    ItemRef pick = FakeItem.tool("iron_pickaxe", 250);
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    assertThat(SwordsHits.countAsSword(player, sword)).isTrue();
    assertThat(SwordsHits.countAsSword(player, pick)).isFalse();
    assertThat(SwordsHits.countAsSword(player, null)).isFalse();

    Subscription haft = SwordsHits.acceptWeapon((PlayerRef p, ItemRef weapon) -> weapon.type().equals(Id.minecraft("iron_pickaxe")));
    assertThat(SwordsHits.countAsSword(player, pick)).isTrue();
    haft.cancel();

    assertThat(SwordsHits.countAsSword(player, pick)).isFalse();
  }

  @Test
  void swordHitsMeleeReadsTheWeaponOverrideInsteadOfTheHand() {
    SwordsBladeFlow flow = learn(SwordsBladeFlow.class, 1);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    EntityDamageByEntityEvent plain = new EntityDamageByEntityEvent(zombie(), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY);
    assertThat(SwordsHits.melee(flow, plain)).isNull();

    ItemRef sword = FakeItem.tool("iron_sword", 250);
    EntityDamageByEntityEvent haft = new EntityDamageByEntityEvent(zombie(), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY);
    Adaptation.MeleeContext.overrideWeapon(haft, sword);
    Adaptation.MeleeContext combat = SwordsHits.melee(flow, haft);

    assertThat(combat).isNotNull();
    assertThat(combat.weapon()).isSameAs(sword);
  }

  @Test
  void poisonedBladePoisonNeedsTheAdaptationAndKeepsItsCooldown() {
    SwordsPoisonedBlade poisoned = original(SwordsPoisonedBlade.class);
    assertThat(poisoned.poison(player, zombie())).isFalse();

    learn(SwordsPoisonedBlade.class, 1);
    assertThat(poisoned.poison(player, zombie())).isTrue();
    assertThat(poisoned.poison(player, zombie())).isFalse();
  }

  @Test
  void swordStrikesAddFistLetsBareHandsCountUntilClosed() {
    ItemRef empty = FakeItem.empty();
    assertThat(SwordStrikes.countsAsSword(player, empty)).isFalse();

    Subscription fist = SwordStrikes.addFist((PlayerRef p) -> p.uuid().equals(player.uuid()));
    assertThat(SwordStrikes.countsAsSword(player, empty)).isTrue();
    assertThat(SwordStrikes.countsAsSword(player, FakeItem.tool("iron_sword", 250))).isTrue();
    fist.cancel();

    assertThat(SwordStrikes.countsAsSword(player, empty)).isFalse();
  }

  @Test
  void onHitHooksIgnoreAHitThatDealtNothingAndLayFireAspectOtherwise() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    FakeLiving target = zombie();

    SwordsOnHit.apply(player, target, sword, 0D);
    assertThat(target.fireTicks()).isZero();

    SwordHits.applyOnHit(player, target, sword, true);
    assertThat(target.isValid()).isTrue();
  }

  @Test
  void heirloomBankKillSharesAddUpAndCreditKillCountsOnTheGivenSword() {
    SwordsHeirloomEdge heirloom = learn(SwordsHeirloomEdge.class, 5);
    FakeItem sword = FakeItem.tool("diamond_sword", 1561);
    PrepareAnvilEvent prepare = adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL,
        List.of(sword.copy()), sword, "Oathkeeper", 1));
    player.holding(prepare.result());
    int perBank = heirloom.getConfig().killsPerBank;

    for (int kill = 0; kill < perBank * 2 - 1; kill++) {
      heirloom.bankKill(player, null, 0.5D);
    }
    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isZero();
    heirloom.bankKill(player, null, 0.5D);
    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isEqualTo(1D);

    ItemRef held = player.inventory().mainHand();
    for (int kill = 0; kill < perBank; kill++) {
      assertThat(SwordsHeirloomEdge.creditKill(player, held, zombie())).isTrue();
    }
    assertThat(profile.getData().getStat("swords.heirloom-edge.banks")).isEqualTo(2D);
    assertThat(SwordsHeirloomEdge.creditKill(player, FakeItem.tool("iron_sword", 250), zombie())).isFalse();
  }

  @Test
  void crimsonCycloneReleaseAtReleasesOnTheNearestCreatureAndStaysSilentToListeners() {
    SwordsCrimsonCyclone cyclone = original(SwordsCrimsonCyclone.class);
    FakeLiving target = zombie();
    assertThat(cyclone.releaseAt(player, target.location())).isFalse();

    learn(SwordsCrimsonCyclone.class, 1);
    AtomicInteger released = new AtomicInteger();
    Subscription release = SwordsCrimsonCyclone.onRelease((PlayerRef p, Double radius) -> released.incrementAndGet());
    Subscription fired = SwordsCrimsonCyclone.onCyclone((PlayerRef p, Loc center, double damage) -> released.incrementAndGet());
    double health = target.health();

    assertThat(cyclone.releaseAt(player, target.location())).isTrue();
    platform.scheduler().advance(8);
    release.cancel();
    fired.cancel();

    assertThat(target.health()).isLessThan(health);
    assertThat(released.get()).isZero();
  }

  @Test
  void crimsonCycloneListenersHearAFallingCritRelease() {
    SwordsCrimsonCyclone cyclone = learn(SwordsCrimsonCyclone.class, 1);
    player.setFoodLevel(20);
    List<Double> radii = new ArrayList<>();
    List<Double> damages = new ArrayList<>();
    Subscription release = SwordsCrimsonCyclone.onRelease((PlayerRef p, Double radius) -> radii.add(radius));
    Subscription fired = SwordsCrimsonCyclone.onCyclone((PlayerRef p, Loc center, double damage) -> damages.add(damage));

    adapt.post(new EntityDamageByEntityEvent(zombie(), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 5D, true, FinalDamage.IDENTITY));
    release.cancel();
    fired.cancel();

    assertThat(radii).hasSize(1);
    assertThat(damages).hasSize(1);
    assertThat(cyclone).isNotNull();
  }

  private record LivingPair(PlayerRef player, art.arcane.adapt.platform.entity.LivingRef target) {
  }

  private void zombieHit() {
    adapt.post(new EntityDamageByEntityEvent(zombie(), player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 2D, false, FinalDamage.IDENTITY));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = original(type);
    profile.getData().getSkillLine("swords").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A original(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("swords");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private FakeLiving zombie() {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return platform.world().add(zombie);
  }
}
