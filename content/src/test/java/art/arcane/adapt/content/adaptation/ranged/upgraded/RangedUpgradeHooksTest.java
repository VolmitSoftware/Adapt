package art.arcane.adapt.content.adaptation.ranged.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.content.adaptation.ranged.HeartseekerGuidance;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks pair abilities call on Trueflight, Stormshot, Hunter's Web and the Quiver. */
class RangedUpgradeHooksTest {
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id TIPPED = Id.minecraft("tipped_arrow");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Marksman", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("bow", 384));
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void trueflightLockHoldsAHostileTargetAndReadsBack() {
    mutate();
    Trueflight trueflight = learn(Trueflight.class, 1);
    FakeLiving zombie = zombie(0.5D, 8.5D);

    assertThat(trueflight.lock(player, zombie, 2000L)).isTrue();

    assertThat(trueflight.lock(player)).isNotNull();
    assertThat(trueflight.lock(player).target()).isSameAs(zombie);
  }

  @Test
  void trueflightLockRefusesPassiveMobsAndPlayersWithoutIt() {
    FakeLiving zombie = zombie(0.5D, 8.5D);
    Trueflight trueflight = upgrade(Trueflight.class);
    assertThat(trueflight.lock(player, zombie, 2000L)).isFalse();

    mutate();
    learn(Trueflight.class, 1);
    FakeLiving cow = world.add(new FakeLiving(Id.minecraft("cow"), new Loc(world, 2.5D, 61D, 8.5D)));

    assertThat(trueflight.lock(player, cow, 2000L)).isFalse();
    assertThat(trueflight.lock(player)).isNull();
  }

  @Test
  void trueflightHomesASpawnedArrowOntoItsTarget() {
    mutate();
    Trueflight trueflight = learn(Trueflight.class, 1);
    FakeLiving zombie = zombie(0.5D, 8.5D);
    FakeProjectile arrow = arrow(new Vec3(1.5D, 0D, 0D));
    arrow.moveTo(new Loc(world, 0.5D, 62.2D, 6.8D));

    assertThat(trueflight.home(player, arrow, zombie)).isTrue();
    assertThat(trueflight.home(player, arrow, zombie)).isFalse();
    assertThat(trueflight.steers(arrow)).isTrue();
    for (int tick = 0; tick < 4; tick++) {
      trueflight.onTick();
      platform.scheduler().advance(1);
    }

    assertThat(arrow.velocity().z()).isGreaterThan(0.5D);
  }

  @Test
  void anArmedHomedArrowBouncesOnToASecondTarget() {
    mutate();
    Trueflight trueflight = learn(Trueflight.class, 1);
    FakeLiving first = zombie(0.5D, 8.5D);
    zombie(4.5D, 8.5D);
    FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1.5D));

    assertThat(trueflight.armRicochet(player, arrow)).isTrue();
    assertThat(trueflight.home(player, arrow, first)).isTrue();
    hit(first, arrow, 4D);

    assertThat(bouncedArrow(arrow)).isNotNull();
  }

  @Test
  void aTridentCannotBeArmedAsARicochetArrow() {
    mutate();
    Trueflight trueflight = learn(Trueflight.class, 1);
    FakeProjectile trident = world.add(new FakeProjectile(Id.minecraft("trident"), new Loc(world, 0.5D, 62.5D, 1.5D)));

    assertThat(trueflight.armRicochet(player, trident)).isFalse();
  }

  @Test
  void steerTurnsAnyProjectileTowardTheTargetAndKeepsItsSpeed() {
    FakeLiving zombie = zombie(4.5D, 4.5D);
    FakeProjectile snowball = world.add(new FakeProjectile(Id.minecraft("snowball"), new Loc(world, 0.5D, 62D, 0.5D)));
    snowball.setVelocity(new Vec3(0D, 0D, 1D));

    Trueflight.steer(snowball, zombie, 20D);

    assertThat(snowball.velocity().x()).isPositive();
    assertThat(snowball.velocity().length()).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void treatVisibleLetsTrueflightLockThroughAWall() {
    mutate();
    Trueflight trueflight = learn(Trueflight.class, 1);
    FakeLiving zombie = zombie(0.5D, 8.5D);
    world.blockAt(0, 62, 4).setType(Id.minecraft("stone"), false);
    useHeld();
    assertThat(trueflight.lock(player)).isNull();

    Trueflight.treatVisible(Id.adapt("test/outline"), (PlayerRef viewer, LivingRef target) -> target == zombie);
    try {
      assertThat(Trueflight.seenThroughWalls(player, zombie)).isTrue();
      useHeld();
      assertThat(trueflight.lock(player)).isNotNull();
      assertThat(trueflight.lock(player).target()).isSameAs(zombie);
    } finally {
      Trueflight.treatVisible(Id.adapt("test/outline"), (PlayerRef viewer, LivingRef target) -> false);
    }
  }

  @Test
  void treatVisibleLetsEveryLockRayFindATargetBehindAWall() {
    FakeLiving zombie = zombie(0.5D, 8.5D);
    FakeLiving other = zombie(0.5D, 10.5D);
    world.blockAt(0, 62, 4).setType(Id.minecraft("stone"), false);
    assertThat(HeartseekerGuidance.lockCandidate(player, 16D)).isNull();

    Trueflight.treatVisible(Id.adapt("test/outline-ray"), (PlayerRef viewer, LivingRef target) -> target == other);
    try {
      assertThat(Trueflight.anyTreatedVisible()).isTrue();
      assertThat(HeartseekerGuidance.lockCandidate(player, 16D)).isSameAs(other);
      assertThat(HeartseekerGuidance.lockCandidate(player, 8D)).isNull();
    } finally {
      Trueflight.treatVisible(Id.adapt("test/outline-ray"), (PlayerRef viewer, LivingRef target) -> false);
    }
    assertThat(zombie.isValid()).isTrue();
  }

  @Test
  void lockRangeIsReadableAtAnyLevel() {
    Trueflight trueflight = upgrade(Trueflight.class);

    assertThat(trueflight.getLockRange(2)).isGreaterThan(trueflight.getLockRange(1));
  }

  @Test
  void arrowStatsGiveASpawnedArrowStormshotsSpeedPierceAndDamage() {
    assertThat(Stormshot.arrowStats(player)).isNull();
    mutate();
    Stormshot stormshot = learn(Stormshot.class, 2);
    FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1D));

    Stormshot.Stats stats = Stormshot.arrowStats(player);
    stats.apply(arrow);
    stats.apply(arrow);
    adapt.post(new ProjectileLaunchEvent(arrow));
    double damage = hit(zombie(0.5D, 5.5D), arrow, 10D).damage();

    assertThat(stats.level()).isEqualTo(2);
    assertThat(arrow.velocity().length()).isCloseTo(1D + stormshot.getSpeedBonus(2), within(1.0E-9D));
    assertThat(arrow.pierceLevel()).isEqualTo(stormshot.getPierce(2));
    assertThat(damage).isCloseTo(10D * (1D + stormshot.getDamageBonus(2)), within(1.0E-9D));
  }

  @Test
  void multipliersFollowThePlayersStormshotLevel() {
    Stormshot stormshot = upgrade(Stormshot.class);
    assertThat(stormshot.multipliers(player)).isNull();
    mutate();
    learn(Stormshot.class, 1);

    Stormshot.Multipliers multipliers = stormshot.multipliers(player);

    assertThat(multipliers.speed()).isCloseTo(1D + stormshot.getSpeedBonus(1), within(1.0E-9D));
    assertThat(multipliers.damage()).isCloseTo(1D + stormshot.getDamageBonus(1), within(1.0E-9D));
    assertThat(multipliers.pierce()).isEqualTo(stormshot.getPierce(1));
  }

  @Test
  void carryOverGivesACopyTheOriginalsLevelAndPierce() {
    mutate();
    Stormshot stormshot = learn(Stormshot.class, 2);
    FakeProjectile original = arrow(new Vec3(0D, 0D, 1D));
    adapt.post(new ProjectileLaunchEvent(original));
    FakeProjectile copy = arrow(new Vec3(0D, 0D, 1D));
    FakeProjectile plain = arrow(new Vec3(0D, 0D, 1D));

    Stormshot.carryOver(original, copy);
    Stormshot.carryOver(plain, plain);

    assertThat(Stormshot.Carry.of(copy).level()).isEqualTo(2);
    assertThat(copy.pierceLevel()).isEqualTo(original.pierceLevel());
    assertThat(hit(zombie(0.5D, 5.5D), copy, 10D).damage())
        .isCloseTo(10D * (1D + stormshot.getDamageBonus(2)), within(1.0E-9D));
    assertThat(Stormshot.Carry.of(plain)).isEqualTo(Stormshot.Carry.NONE);
  }

  @Test
  void carryApplyStampsALevelOnAFreshProjectile() {
    mutate();
    learn(Stormshot.class, 1);
    FakeProjectile shot = arrow(new Vec3(0D, 0D, 1D));

    new Stormshot.Carry(1, 0, null).apply(shot);

    assertThat(Stormshot.Carry.of(shot)).isEqualTo(new Stormshot.Carry(1, 0, null));
  }

  @Test
  void pierceHitIsTrueOnlyAfterTheFirstTarget() {
    mutate();
    learn(Stormshot.class, 1);
    FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1D));
    adapt.post(new ProjectileLaunchEvent(arrow));
    FakeLiving first = zombie(0.5D, 5.5D);
    FakeLiving second = zombie(0.5D, 7.5D);

    EntityDamageByEntityEvent firstHit = hit(first, arrow, 4D);
    EntityDamageByEntityEvent secondHit = hit(second, arrow, 4D);

    assertThat(Stormshot.pierceHit(firstHit)).isFalse();
    assertThat(Stormshot.pierceHit(secondHit)).isTrue();
  }

  @Test
  void armSnareMakesASpawnedArrowCage() {
    mutate();
    HuntersWeb web = learn(HuntersWeb.class, 1);
    FakeLiving target = zombie(0.5D, 5.5D);
    FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1D));

    assertThat(web.armSnare(player, arrow)).isTrue();
    hit(target, arrow, 4D);

    assertThat(target.effect(LEVITATION)).isNotNull();
  }

  @Test
  void extendKeepsALiveCageLonger() {
    mutate();
    HuntersWeb web = learn(HuntersWeb.class, 1);
    FakeLiving target = zombie(0.5D, 5.5D);
    assertThat(web.extend(target, 40)).isFalse();
    FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1D));
    shoot(arrow, tool(SnareArrow.ID));
    hit(target, arrow, 4D);
    int before = target.effect(LEVITATION).durationTicks();

    assertThat(web.extend(target, 40)).isTrue();

    assertThat(target.effect(LEVITATION).durationTicks()).isGreaterThan(before);
  }

  @Test
  void groundOverrideHoldsTheCageOnTheGroundAndOnCageHears() {
    mutate();
    learn(HuntersWeb.class, 1);
    FakeLiving target = zombie(0.5D, 5.5D);
    List<LivingRef> caged = new ArrayList<>();
    Subscription ground = HuntersWeb.groundOverride((PlayerRef shooter, LivingRef creature) -> true);
    Subscription heard = HuntersWeb.onCage((PlayerRef shooter, LivingRef creature) -> caged.add(creature));
    try {
      FakeProjectile arrow = arrow(new Vec3(0D, 0D, 1D));
      shoot(arrow, tool(SnareArrow.ID));
      hit(target, arrow, 4D);
    } finally {
      ground.cancel();
      heard.cancel();
    }

    assertThat(target.effect(LEVITATION)).isNull();
    assertThat(caged).containsExactly(target);
  }

  @Test
  void quiverTakeDrawsPlainArrows() {
    mutate();
    learn(Stormshot.class, 1);
    Quiver quiver = (Quiver) MutationTools.find(Quiver.ID);
    player.holding(quiver.create(new Quiver.Data()));
    assertThat(quiver.take(player, 3)).isNull();
    assertThat(quiver.store(player, Quiver.Kind.ARROW, 5)).isTrue();

    ItemRef taken = quiver.take(player, 3);

    assertThat(taken.type()).isEqualTo(Id.minecraft("arrow"));
    assertThat(taken.amount()).isEqualTo(3);
    assertThat(quiverData().count(Quiver.Kind.ARROW)).isEqualTo(2);
  }

  @Test
  void quiverAcceptsATaggedArrowAndTakeArrowGivesItBack() {
    mutate();
    learn(Stormshot.class, 1);
    Quiver quiver = (Quiver) MutationTools.find(Quiver.ID);
    player.holding(quiver.create(new Quiver.Data()));
    player.inventory().setItem(5, new FakeItem(TIPPED, 2));
    Quiver.accept(Id.adapt("test/tipped"), (ItemRef stack) -> TIPPED.equals(stack.type()));
    try {
      useHeld();
      assertThat(player.inventory().item(5) == null || player.inventory().item(5).isEmpty()).isTrue();

      ItemRef taken = Quiver.takeArrow(player, (ItemRef stack) -> TIPPED.equals(stack.type()));

      assertThat(taken.type()).isEqualTo(TIPPED);
      assertThat(taken.amount()).isEqualTo(1);
      assertThat(quiverData().stored()).isEqualTo(1);
    } finally {
      Quiver.accept(Id.adapt("test/tipped"), (ItemRef stack) -> false);
    }
  }

  @Test
  void takeArrowFindsNothingWithoutStormshot() {
    Quiver quiver = (Quiver) MutationTools.find(Quiver.ID);
    Quiver.Data stored = new Quiver.Data();
    stored.add(Quiver.Kind.ARROW, 4);
    player.holding(quiver.create(stored));

    assertThat(Quiver.takeArrow(player, (ItemRef stack) -> true)).isNull();
  }

  private void useHeld() {
    player.setActiveItem(player.inventory().mainHand());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private Quiver.Data quiverData() {
    return ((Quiver) MutationTools.find(Quiver.ID)).read(player.inventory().mainHand()).orElse(null);
  }

  private void shoot(FakeProjectile arrow, ItemRef consumable) {
    adapt.post(new EntityShootBowEvent(player, player.inventory().mainHand(), consumable, arrow, Hand.MAIN_HAND, 1F, true));
  }

  private ItemRef tool(Id id) {
    MutationTool<?> tool = MutationTools.find(id);
    return ((MunitionArrow) tool).create(CustomItem.Plain.INSTANCE);
  }

  private FakeProjectile bouncedArrow(FakeProjectile original) {
    for (EntityRef entity : world.entities()) {
      if (entity instanceof FakeProjectile projectile && projectile != original) {
        return projectile;
      }
    }
    return null;
  }

  private void mutate() {
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("ranged", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("ranged"), registry.getSkill("stealth"), "Marksman"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A upgrade = upgrade(type);
    profile.getData().getSkillLine("ranged").setAdaptation(upgrade, level);
    return upgrade;
  }

  private <A extends Adaptation<?>> A upgrade(Class<A> type) {
    return SkillHost.of(registry.getSkill("ranged")).getUpgrades().stream().filter(type::isInstance).map(type::cast).findFirst()
        .orElseThrow();
  }

  private FakeProjectile arrow(Vec3 velocity) {
    FakeProjectile arrow = world.add(new FakeProjectile(Id.minecraft("arrow"), new Loc(world, 0.5D, 62.5D, 1.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(velocity);
    arrow.setOnGround(false);
    return arrow;
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(world, x, 61D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.UNDEAD);
    zombie.trait(EntityTrait.ZOMBIE);
    return world.add(zombie);
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, FakeProjectile arrow, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
  }
}
