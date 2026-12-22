package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.BlockFace;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class HunterHooksRuntimeTest {
  private static final Id REGENERATION = Id.minecraft("regeneration");
  private static final HunterSnares.Settings SETTINGS = new HunterSnares.Settings(1.6D, 6, 500L, 2400L, 4, 64, 8);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Hunter", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_sword", 250));
    adapt = TestAdapt.start(platform, List.of(SkillHunter.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    StartHook.active = false;
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void predatorFocusStacksAreAddedSetAndRead() {
    HunterPredatorFocus focus = learn(HunterPredatorFocus.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);

    focus.addStack(player, zombie);
    focus.addStack(player, zombie);
    assertThat(focus.bonus(player, zombie))
        .isCloseTo(HunterRamp.damageMultiplier(2, focus.getConfig().perStackBonus) - 1D, within(1.0E-9D));

    HunterPredatorFocus.setStacks(player, zombie, 99);
    int cap = focus.getRampCap(1);
    assertThat(focus.bonus(player, zombie))
        .isCloseTo(HunterRamp.damageMultiplier(cap, focus.getConfig().perStackBonus) - 1D, within(1.0E-9D));
    assertThat(focus.lastTarget(player, 5000L)).isSameAs(zombie);
  }

  @Test
  void predatorFocusRampHookRaisesTheStartAndCarriesAcrossTargets() {
    learn(HunterPredatorFocus.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    FakeLiving skeleton = hostile("skeleton", -1.5D);
    StartHook.active = true;
    HunterPredatorFocus.ramp(new StartHook());

    hit(zombie, 10D);
    assertThat(HunterRamp.raise(player, zombie, 0)).isEqualTo(3);
    hit(skeleton, 10D);
    assertThat(HunterRamp.raise(player, skeleton, 0)).isEqualTo(4);
  }

  @Test
  void rampStaticsReachPredatorFocusWithoutApexPredator() {
    HunterPredatorFocus focus = learn(HunterPredatorFocus.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    FakeLiving skeleton = hostile("skeleton", -1.5D);
    int cap = focus.getRampCap(1);

    assertThat(HunterRamp.raise(player, zombie, 2)).isEqualTo(2);
    assertThat(HunterRamp.raise(player, zombie, 99)).isEqualTo(cap);
    assertThat(HunterRamp.openAt(player, skeleton, 2)).isEqualTo(2);
    assertThat(HunterRamp.openAt(player, skeleton, 1)).isEqualTo(2);

    long now = System.currentTimeMillis();
    HunterRamp.holdDecay(player, skeleton.uuid(), now + 60_000L);
    assertThat(focus.ramps.stacks(player.uuid(), skeleton.uuid(), 0L, now + 30_000L)).isEqualTo(2);

    HunterRamp.remember(player, zombie.uuid(), 4, 60_000L);
    hit(zombie, 10D);
    assertThat(focus.ramps.stacks(player.uuid(), zombie.uuid(), focus.getDecayMillis(), System.currentTimeMillis())).isEqualTo(4);

    HunterRamp.floor(player, skeleton.uuid(), 3, System.currentTimeMillis() + 60_000L);
    hit(skeleton, 10D);
    assertThat(focus.ramps.stacks(player.uuid(), skeleton.uuid(), focus.getDecayMillis(), System.currentTimeMillis())).isEqualTo(3);
  }

  @Test
  void rampStaticsDoNothingWithoutARamp() {
    FakeLiving zombie = hostile("zombie", 2.5D);
    assertThat(HunterRamp.raise(player, zombie, 2)).isZero();
    assertThat(HunterRamp.openAt(player, zombie, 2)).isZero();
    HunterRamp.holdDecay(player, zombie.uuid(), Long.MAX_VALUE);
    HunterRamp.remember(player, null, 3, 1000L);
    HunterRamp.floor(player, zombie.uuid(), 3, Long.MAX_VALUE);
    assertThat(HunterRamp.raise(player, zombie, 1)).isZero();
  }

  @Test
  void bloodTrailStartsAnywhereReportsAndListsItsTrails() {
    HunterBloodTrail trail = learn(HunterBloodTrail.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);
    List<LivingRef> started = new ArrayList<>();
    HunterBloodTrail.onTrail((PlayerRef hunter, LivingRef target) -> started.add(target));

    assertThat(trail.bleeding(player, zombie)).isFalse();
    assertThat(trail.start(player, zombie)).isTrue();
    assertThat(trail.bleeding(player, zombie)).isTrue();
    assertThat(started).containsExactly(zombie);
    assertThat(trail.trailed(player)).containsExactly(zombie);

    trail.onTick();
    platform.scheduler().advance(2);
    assertThat(trail.points(zombie.uuid())).isNotEmpty();
  }

  @Test
  void bloodTrailDoesNothingForAHunterWithoutIt() {
    HunterBloodTrail trail = adaptation(HunterBloodTrail.class);
    FakeLiving zombie = hostile("zombie", 2.5D);
    assertThat(trail.start(player, zombie)).isFalse();
    assertThat(trail.trailed(player)).isEmpty();
  }

  @Test
  void aFullyFollowedCreatureTakesTheWholeTrackingBonus() {
    HunterBloodTrail trail = learn(HunterBloodTrail.class, 1);
    FakeLiving zombie = hostile("zombie", 2.5D);

    trail.wounds.markFollowed(player, zombie);

    assertThat(trail.bleeding(player, zombie)).isTrue();
    assertThat(hit(zombie, 10D).damage()).isCloseTo(10D * (1D + trail.getTrackingBonusMax(1)), within(1.0E-9D));
  }

  @Test
  void holdsStruckSeesAnyOriginalStruckAdaptation() {
    assertThat(HunterStruck.holdsStruck(player)).isFalse();
    learn(HunterRegen.class, 1);
    assertThat(HunterStruck.holdsStruck(player)).isTrue();
  }

  @Test
  void fireStruckRunsTheOriginalsAtMostOnceEveryTwoSeconds() {
    learn(HunterRegen.class, 1);

    HunterBoons.fireStruck(player, 4D);
    assertThat(player.hasEffect(REGENERATION)).isTrue();

    player.removeEffect(REGENERATION);
    HunterBoons.fireStruck(player, 4D);
    assertThat(player.hasEffect(REGENERATION)).isFalse();
  }

  @Test
  void regenerateDoesNotRefreshARunningRegenerationUnlessItStacks() {
    HunterRegen regen = learn(HunterRegen.class, 1);

    assertThat(HunterStruck.regenerate(regen, player, 0, 40, false)).isTrue();
    assertThat(player.hasEffect(REGENERATION)).isTrue();
    assertThat(HunterStruck.regenerate(regen, player, 0, 40, false)).isFalse();
  }

  @Test
  void largeQuarryIsBigGameOrABoss() {
    FakeLiving ravager = hostile("ravager", 2.5D);
    FakeLiving zombie = hostile("zombie", -1.5D);
    FakeLiving boss = hostile("husk", -4.5D);
    boss.trait(EntityTrait.BOSS);

    assertThat(HunterBigGameHunter.isLargeQuarry(ravager)).isTrue();
    assertThat(HunterBigGameHunter.isLargeQuarry(zombie)).isFalse();
    assertThat(HunterBigGameHunter.isLargeQuarry(boss)).isTrue();
  }

  @Test
  void naturalHeadsCarryTheirSpecies() {
    ItemRef natural = HunterTrophies.headDrop(Id.minecraft("zombie"), true);
    ItemRef farmed = HunterTrophies.headDrop(Id.minecraft("zombie"), false);

    assertThat(HunterTrophies.trophySpecies(natural)).isEqualTo(Id.minecraft("zombie"));
    assertThat(farmed).isNotNull();
    assertThat(HunterTrophies.trophySpecies(farmed)).isNull();
    assertThat(HunterTrophies.headDrop(Id.minecraft("cow"), true)).isNull();
  }

  @Test
  void aMarkedKillCountsAsPrecise() {
    FakeLiving zombie = hostile("zombie", 2.5D);
    EntityDeathEvent death = new EntityDeathEvent(zombie, player, player, player, DamageCause.ENTITY_ATTACK,
        new ArrayList<>(), 0);
    assertThat(HunterTrophies.precision(death, player, 100D).precise()).isFalse();

    HunterTrophies.markPrecise(player, zombie, System.currentTimeMillis() + 5000L);

    assertThat(HunterTrophies.precision(death, player, 100D).precise()).isTrue();
  }

  @Test
  void bigGameBonusAppliesOnlyToItsGame() {
    HunterBigGameHunter bigGame = learn(HunterBigGameHunter.class, 1);
    FakeLiving ravager = hostile("ravager", 2.5D);
    FakeLiving zombie = hostile("zombie", -1.5D);

    assertThat(bigGame.bonus(player, ravager)).isEqualTo(bigGame.getBonusDamage(1)).isPositive();
    assertThat(bigGame.bonus(player, zombie)).isZero();
  }

  @Test
  void snareLineListsPlacedSnaresAndPlacesStampedOnesWithoutAClick() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    ItemRef item = HunterSnares.buildSnareItem(1);
    player.holding(item);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, item,
        platform.world().blockAt(2, 60, 0), BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(HunterSnares.of(player)).isSameAs(line.snares());
    assertThat(line.liveSnares(player)).hasSize(1);
    assertThat(line.liveSnares(player).getFirst().charges()).isEqualTo(line.getCharges(1));

    assertThat(line.snares().place(player, platform.world().blockAt(4, 61, 0), new HunterSnares.Stamp(2, 0, 0.5D),
        SETTINGS)).isTrue();
    assertThat(line.liveSnares(player)).hasSize(2);
    assertThat(line.liveSnares(player).get(1).charges()).isEqualTo(line.getCharges(1) + 2);

    for (int x = 5; x < 9; x++) {
      line.snares().place(player, platform.world().blockAt(x, 61, 0), HunterSnares.Stamp.NONE, SETTINGS);
    }
    assertThat(line.liveSnares(player)).hasSize(4);
  }

  @Test
  void stakesRootCrossersAndSnaresSpringOnDemand() {
    HunterSnareLine line = learn(HunterSnareLine.class, 1);
    HunterSnares snares = line.snares();
    FakeLiving zombie = hostile("zombie", 3.5D);
    snares.place(player, platform.world().blockAt(10, 61, 0), HunterSnares.Stamp.NONE, SETTINGS);
    HunterSnares.Snare snare = line.liveSnares(player).getFirst();

    assertThat(snares.catchMob(player, snare, zombie)).isTrue();
    assertThat(zombie.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
    assertThat(snare.charges()).isEqualTo(line.getCharges(1) - 1);

    FakeLiving crosser = hostile("husk", -6.5D);
    assertThat(snares.stake(player, crosser.location(), 1, 200, 20)).isTrue();
    assertThat(line.liveSnares(player)).hasSize(1);
    line.onTick();
    platform.scheduler().advance(2);
    assertThat(crosser.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, player, player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }

  private FakeLiving hostile(String type, double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft(type), new Loc(platform.world(), x, 61D, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    platform.world().add(mob);
    platform.host().track(mob);
    return mob;
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = adaptation(type);
    profile.getData().getSkillLine("hunter").setAdaptation(adaptation, level);
    return adaptation;
  }

  private <A extends Adaptation<?>> A adaptation(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("hunter");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  /** Starts new ramps at 3 and carries stacks across every target change while a test runs. */
  private static final class StartHook implements ApexPredator.RampHook {
    private static volatile boolean active;

    @Override
    public int start(PlayerRef p, LivingRef target, int stacks) {
      return active ? 3 : stacks;
    }

    @Override
    public boolean carry(PlayerRef p, LivingRef from, LivingRef to) {
      return active;
    }
  }
}
