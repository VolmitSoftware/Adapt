package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.value.BlockFace;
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

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RangedMasteriesTest {
  private static final Id ARROW = Id.minecraft("arrow");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final int WALL_X = 4;
  private static final double WALL_Y = 62.5D;
  private static final int VOLLEY = 12;

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Skill<?> ranged;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    ranged = adapt.core().getAdaptServer().getSkillRegistry().getSkill("ranged");
    PlayerSkillLine line = profile.getData().getSkillLine("ranged");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), ranged)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void rangedDeclaresFourMasteriesOverTwelveAdaptationsAndACapstone() {
    assertThat(ranged.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(LongDraw.ID, Trickshot.ID, HobblingShots.ID, Skirmisher.ID);
    assertThat(ranged.getMasteries()).allSatisfy((Mastery mastery) -> {
      assertThat(Masteries.perk(ranged, mastery)).isNotBlank().doesNotContain("{");
      assertThat(mastery.members()).allMatch((Id member) -> ranged.getAdaptations().stream()
          .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member)));
    });
    assertThat(ranged.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum()).isEqualTo(12);
    assertThat(Masteries.perk(ranged, Masteries.group(ranged, LongDraw.ID))).contains("0.75s");
    assertThat(Masteries.perk(ranged, Masteries.group(ranged, Trickshot.ID))).contains("Pinning Shot's slow");
    assertThat(Masteries.perk(ranged, Masteries.group(ranged, HobblingShots.ID))).contains("5s cooldown");
    assertThat(Masteries.capstoneText(ranged)).isEqualTo("Called Shot: hold a full draw for only 0.75s to Focus.");
  }

  @Test
  void longDrawSendsAHeldShotStraightDownTheAimAtFullHeavySpeed() throws Exception {
    buy(LongDraw.ID);
    learn(RangedHeavyDraw.class, 1);
    draw();
    heldFor(1800L);

    FakeProjectile arrow = loose(new Vec3(0.3D, 0.4D, 2.5D));
    double speed = arrow.velocity().length();
    adapt.post(new ProjectileLaunchEvent(arrow));

    Vec3 aim = player.location().direction().normalize();
    assertThat(arrow.velocity().normalize().dot(aim)).isCloseTo(1D, within(1.0E-9D));
    assertThat(arrow.velocity().length()).isCloseTo(speed, within(1.0E-9D));
  }

  @Test
  void longDrawStraightensAShotDrawnOnABlockWhoseUseIsDenied() throws Exception {
    buy(LongDraw.ID);
    learn(RangedHeavyDraw.class, 1);
    drawOn(UseResult.DENY, UseResult.DEFAULT);
    heldFor(1800L);

    FakeProjectile arrow = loose(new Vec3(0.3D, 0.4D, 2.5D));
    adapt.post(new ProjectileLaunchEvent(arrow));

    Vec3 aim = player.location().direction().normalize();
    assertThat(arrow.velocity().normalize().dot(aim)).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void aHeldShotKeepsItsSpreadAndHeavySlowdownWithoutLongDraw() throws Exception {
    learn(RangedHeavyDraw.class, 1);
    draw();
    heldFor(1800L);

    Vec3 fired = new Vec3(0.3D, 0.4D, 2.5D);
    FakeProjectile arrow = loose(fired);
    adapt.post(new ProjectileLaunchEvent(arrow));

    assertThat(arrow.velocity().normalize().dot(fired.normalize())).isCloseTo(1D, within(1.0E-9D));
    assertThat(arrow.velocity().length()).isLessThan(fired.length());
  }

  @Test
  void longDrawLeavesAShotLoosedBeforeTheHoldAlone() throws Exception {
    buy(LongDraw.ID);
    draw();
    heldFor(1300L);

    Vec3 fired = new Vec3(0.3D, 0.4D, 2.5D);
    FakeProjectile arrow = loose(fired);

    assertThat(arrow.velocity().normalize().dot(fired.normalize())).isCloseTo(1D, within(1.0E-9D));
  }

  @Test
  void trickshotSlowsTheNextCreatureAfterAPierce() {
    buy(Trickshot.ID);
    learn(RangedPiercing.class, 3);
    FakeProjectile arrow = piercingArrow();
    FakeLiving first = creeper(3D, 0.5D);
    FakeLiving second = creeper(5D, 0.5D);

    pierce(arrow, first);
    pierce(arrow, second);

    assertThat(first.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(second.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void aPierceSlowsNoCreatureWithoutTrickshot() {
    learn(RangedPiercing.class, 3);
    FakeProjectile arrow = piercingArrow();
    FakeLiving second = creeper(5D, 0.5D);

    pierce(arrow, creeper(3D, 0.5D));
    pierce(arrow, second);

    assertThat(second.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void trickshotSlowsTheNextCreatureAfterAHeartseekerPassesThroughOne() throws Exception {
    buy(Trickshot.ID);
    learn(RangedPiercing.class, 3);
    RangedHeartseeker heartseeker = learn(RangedHeartseeker.class, 1);
    FakeLiving first = creeper(4D, 0.5D);
    FakeLiving second = creeper(6D, 0.5D);
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 3D, 61.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(1.5D, 0D, 0D));
    seek(heartseeker, arrow, first);

    pierce(arrow, first);
    FakeProjectile next = world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof FakeProjectile projectile && projectile.isValid()
            && projectile != arrow)
        .map(FakeProjectile.class::cast)
        .findFirst()
        .orElseThrow();
    pierce(next, second);

    assertThat(first.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
    assertThat(second.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void trickshotSlowsTheNextCreatureAfterABounce() {
    buy(Trickshot.ID);
    learn(RangedRicochetBolt.class, 5);
    world.set(WALL_X, (int) Math.floor(WALL_Y), 0, "stone");
    FakeLiving struck = creeper(2D, 7.3D);

    pierce(bounce(), struck);

    assertThat(struck.modifiers(Attributes.MOVEMENT_SPEED)).isNotEmpty();
  }

  @Test
  void aBounceSlowsNoCreatureWithoutTrickshot() {
    learn(RangedRicochetBolt.class, 5);
    world.set(WALL_X, (int) Math.floor(WALL_Y), 0, "stone");
    FakeLiving struck = creeper(2D, 7.3D);

    pierce(bounce(), struck);

    assertThat(struck.modifiers(Attributes.MOVEMENT_SPEED)).isEmpty();
  }

  @Test
  void hobblingShotsPinEveryShotFiredSneaking() {
    buy(HobblingShots.ID);
    config().masteryHobblingCooldownMillis = 0L;
    learn(RangedPinningShot.class, 1);
    player.setSneaking(true);

    assertThat(pinned()).isEqualTo(VOLLEY);
  }

  @Test
  void sneakingShotsPinOnlyByChanceWithoutHobblingShots() {
    learn(RangedPinningShot.class, 1);
    player.setSneaking(true);

    assertThat(pinned()).isLessThan(VOLLEY);
  }

  @Test
  void hobblingShotsWaitOutTheirCooldownBetweenSurePins() {
    buy(HobblingShots.ID);
    learn(RangedPinningShot.class, 1);
    player.setSneaking(true);

    assertThat(pinned()).isLessThan(VOLLEY);
  }

  @Test
  void hobblingShotsLevitateEveryShotFiredMidAir() {
    buy(HobblingShots.ID);
    config().masteryHobblingCooldownMillis = 0L;
    learn(RangedFloaters.class, 1);
    player.setOnGround(false);

    assertThat(levitated()).isEqualTo(VOLLEY);
  }

  @Test
  void midAirShotsLevitateOnlyByChanceWithoutHobblingShots() {
    learn(RangedFloaters.class, 1);
    player.setOnGround(false);

    assertThat(levitated()).isLessThan(VOLLEY);
  }

  @Test
  void skirmisherCancelsTheFallAfterALungeShotKick() {
    buy(Skirmisher.ID);
    learn(RangedLungeShot.class, 1);
    kick();

    assertThat(fall().isCancelled()).isTrue();
    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void theFallAfterAKickHurtsWithoutSkirmisher() {
    learn(RangedLungeShot.class, 1);
    kick();

    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void skirmisherForgetsAKickOnceThePlayerLandsSoftly() {
    buy(Skirmisher.ID);
    learn(RangedLungeShot.class, 1);
    kick();
    player.setOnGround(true);
    player.setFallDistance(0F);
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location()));

    assertThat(fall().isCancelled()).isFalse();
  }

  @Test
  void theCapstoneFocusesAShotHeldShorterThanTheFocusTime() throws Exception {
    capstone();

    assertThat(shortCalledShot().pierceLevel()).isEqualTo(2);
  }

  @Test
  void theCapstoneFocusesAShortShotDrawnOnABlockWhoseUseIsDenied() throws Exception {
    capstone();
    drawOn(UseResult.DENY, UseResult.DEFAULT);
    heldFor(2000L);

    FakeProjectile arrow = loose(new Vec3(0D, 0D, 2.5D));
    platform.scheduler().advance(1);

    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aShotHeldShorterThanTheFocusTimeIsNotFocusedWithoutTheCapstone() throws Exception {
    assertThat(Masteries.buyCapstone(profile.getData(), ranged)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    buy(LongDraw.ID);
    buy(Trickshot.ID);
    buy(HobblingShots.ID);
    buy(Skirmisher.ID);

    assertThat(shortCalledShot().pierceLevel()).isZero();
  }

  /** A bow shot held 1s past full draw: past the capstone's Focus time, short of the masterwork's. */
  private FakeProjectile shortCalledShot() throws Exception {
    draw();
    heldFor(2000L);
    FakeProjectile arrow = loose(new Vec3(0D, 0D, 2.5D));
    platform.scheduler().advance(1);
    return arrow;
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), ranged, Masteries.group(ranged, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private void capstone() {
    buy(LongDraw.ID);
    buy(Trickshot.ID);
    buy(HobblingShots.ID);
    buy(Skirmisher.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), ranged)).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private SkillRanged.Config config() {
    return (SkillRanged.Config) ranged.getConfig();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    A adaptation = ranged.getAdaptations().stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("ranged").setAdaptation(adaptation, level);
    return adaptation;
  }

  private void draw() {
    FakeItem bow = FakeItem.tool(Id.minecraft("bow"), 384);
    player.holding(bow);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, bow, null, null, null,
        UseResult.DENY, UseResult.DEFAULT));
  }

  /** A right-click on the block ahead with these uses, as a claim plugin that only guards the block leaves it. */
  private void drawOn(UseResult useBlock, UseResult useItem) {
    FakeItem bow = FakeItem.tool(Id.minecraft("bow"), 384);
    player.holding(bow);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, bow,
        world.blockAt(0, 61, 2), BlockFace.NORTH, null, useBlock, useItem));
  }

  private FakeProjectile loose(Vec3 velocity) {
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(velocity);
    adapt.post(new EntityShootBowEvent(player, FakeItem.tool(Id.minecraft("bow"), 384), null, arrow, Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  /** Backdates the held draw, standing in for the time the player kept the string back. */
  @SuppressWarnings("unchecked")
  private void heldFor(long millis) throws Exception {
    Field field = SkillRanged.class.getDeclaredField("draws");
    field.setAccessible(true);
    Map<UUID, Object> draws = (Map<UUID, Object>) field.get(ranged);
    Object draw = draws.get(player.uuid());
    assertThat(draw).isNotNull();
    RecordComponent[] parts = draw.getClass().getRecordComponents();
    Object[] values = new Object[parts.length];
    Class<?>[] types = new Class<?>[parts.length];
    for (int i = 0; i < parts.length; i++) {
      parts[i].getAccessor().setAccessible(true);
      values[i] = parts[i].getAccessor().invoke(draw);
      types[i] = parts[i].getType();
    }
    values[0] = System.currentTimeMillis() - millis;
    Constructor<?> constructor = draw.getClass().getDeclaredConstructor(types);
    constructor.setAccessible(true);
    draws.put(player.uuid(), constructor.newInstance(values));
  }

  /** Sends {@code arrow} seeking {@code target} with one pass through it, as a locked Heartseeker shot flies. */
  private void seek(RangedHeartseeker heartseeker, FakeProjectile arrow, FakeLiving target) throws Exception {
    Constructor<?> snapshotType = heartseekerType("TargetSnapshot").getDeclaredConstructors()[0];
    snapshotType.setAccessible(true);
    Loc aim = target.location().add(0D, target.height() * 0.6D, 0D);
    Object snapshot = snapshotType.newInstance(target, target.uuid(), world.uid(), target.location(), aim, false, true,
        false, false, System.currentTimeMillis());
    Field lifecycle = RangedHeartseeker.class.getDeclaredField("lifecycle");
    lifecycle.setAccessible(true);
    long token = ((HeartseekerLifecycle) lifecycle.get(heartseeker)).current();
    Class<?> admissionType = heartseekerType("HomingAdmission");
    Constructor<?> admission = admissionType.getDeclaredConstructors()[0];
    admission.setAccessible(true);
    Method admit = RangedHeartseeker.class.getDeclaredMethod("admitArrowOwned", admissionType);
    admit.setAccessible(true);
    assertThat(admit.invoke(heartseeker, admission.newInstance(player, player.uuid(), arrow, snapshot,
        new HeartseekerPassBudget(1, 0), 1.5D, false, token))).isNotNull();
  }

  private static Class<?> heartseekerType(String simpleName) {
    for (Class<?> type : RangedHeartseeker.class.getDeclaredClasses()) {
      if (type.getSimpleName().equals(simpleName)) {
        return type;
      }
    }
    throw new IllegalStateException("Missing nested type " + simpleName);
  }

  private FakeProjectile piercingArrow() {
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 2D, 61.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    arrow.setPierceLevel(3);
    RangedPiercing.applyPiercingState(arrow, true, 0);
    return arrow;
  }

  private void pierce(ProjectileRef arrow, FakeLiving target) {
    adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE, ARROW, 4D, false, FinalDamage.IDENTITY));
  }

  private ProjectileRef bounce() {
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, WALL_X - 0.05D, WALL_Y, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(1.5D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(arrow));
    adapt.post(new ProjectileHitEvent(arrow, null, world.blockAt(WALL_X, (int) Math.floor(WALL_Y), 0), BlockFace.WEST));
    return world.entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef && entity != arrow && entity.isValid())
        .map(ProjectileRef.class::cast).findFirst().orElseThrow();
  }

  private int pinned() {
    int pinned = 0;
    for (int i = 0; i < VOLLEY; i++) {
      FakeLiving target = shoot(i);
      if (!target.modifiers(Attributes.MOVEMENT_SPEED).isEmpty()) {
        pinned++;
      }
    }
    return pinned;
  }

  private int levitated() {
    int levitated = 0;
    for (int i = 0; i < VOLLEY; i++) {
      if (shoot(i).hasEffect(LEVITATION)) {
        levitated++;
      }
    }
    return levitated;
  }

  private FakeLiving shoot(int index) {
    FakeLiving target = creeper(4D + index, 0.5D);
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(arrow));
    adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE, ARROW, 2D, false, FinalDamage.IDENTITY));
    return target;
  }

  private void kick() {
    player.setOnGround(false);
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(arrow));
  }

  private EntityDamageEvent fall() {
    return adapt.post(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 6D, FinalDamage.IDENTITY));
  }

  private FakeLiving creeper(double x, double z) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, z)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }
}
