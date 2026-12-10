package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RangedCalledShotTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRanged ranged;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    ranged = (SkillRanged) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("ranged");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aShotHeldPastTheFocusTimePiercesTwoMoreTargets() throws Exception {
    masterwork();
    draw();
    heldFor(2600L);

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aDrawOnABlockWhoseUseIsDeniedStillFocuses() throws Exception {
    masterwork();
    drawOn(UseResult.DENY, UseResult.DEFAULT);
    heldFor(2600L);

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isEqualTo(2);
  }

  @Test
  void aDrawWhoseItemUseIsDeniedStartsNoFocus() throws Exception {
    masterwork();
    drawOn(UseResult.DEFAULT, UseResult.DENY);

    assertThat(draws()).doesNotContainKey(player.uuid());
  }

  @Test
  void aShotLoosedAtOnceIsNotFocused() {
    masterwork();
    draw();

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isZero();
  }

  @Test
  void aLongDrawDoesNothingWithoutMasterwork() {
    draw();

    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isZero();
  }

  @Test
  void aFocusedShotAlwaysPinsTheCreatureItHits() throws Exception {
    masterwork();
    FakeLiving zombie = zombie(0.5D, 6.5D);
    draw();
    heldFor(2600L);
    FakeProjectile arrow = loose();

    adapt.post(arrowHit(arrow, zombie));

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(0.25D);
  }

  @Test
  void anUnfocusedShotDoesNotPin() {
    masterwork();
    FakeLiving zombie = zombie(0.5D, 6.5D);
    draw();
    FakeProjectile arrow = loose();

    adapt.post(arrowHit(arrow, zombie));

    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(0.25D);
  }

  @Test
  void aDrawHeldUntilFocusedLocksHeartseekerOnTheAimedCreature() {
    RangedHeartseeker seeker = learnHeartseeker();
    masterwork();
    player.setHandRaised(true);

    draw();
    // Heartseeker locks what is aimed at on the draw click itself, so the creature steps in after it.
    platform.scheduler().advance(2);
    FakeLiving zombie = zombie(0.5D, 5.5D);
    platform.scheduler().advance(56);

    assertThat(seeker.getLockedTarget(player)).isSameAs(zombie);
  }

  @Test
  void heartseekerLocksTheAimedCreatureOnADrawOnABlockWhoseUseIsDenied() {
    RangedHeartseeker seeker = learnHeartseeker();
    FakeLiving zombie = zombie(0.5D, 5.5D);

    drawOn(UseResult.DENY, UseResult.DEFAULT);
    platform.scheduler().advance(2);

    assertThat(seeker.getLockedTarget(player)).isSameAs(zombie);
  }

  @Test
  void heartseekerLocksNothingOnADrawWhoseItemUseIsDenied() {
    RangedHeartseeker seeker = learnHeartseeker();
    zombie(0.5D, 5.5D);

    drawOn(UseResult.DENY, UseResult.DENY);
    platform.scheduler().advance(2);

    assertThat(seeker.getLockedTarget(player)).isNull();
  }

  @Test
  void aDrawReleasedBeforeFocusLocksNothing() {
    RangedHeartseeker seeker = learnHeartseeker();
    masterwork();
    player.setHandRaised(true);

    draw();
    platform.scheduler().advance(2);
    zombie(0.5D, 5.5D);
    player.setHandRaised(false);
    platform.scheduler().advance(56);

    assertThat(seeker.getLockedTarget(player)).isNull();
  }

  @Test
  void aClickWithNothingInHandStartsNoFocus() {
    masterwork();

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND, null, null, null, null, UseResult.DENY, UseResult.DEFAULT));
    FakeProjectile arrow = loose();
    platform.scheduler().advance(2);

    assertThat(arrow.pierceLevel()).isZero();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    return platform.world().add(zombie);
  }

  private EntityDamageByEntityEvent arrowHit(FakeProjectile arrow, FakeLiving victim) {
    return new EntityDamageByEntityEvent(victim, arrow, player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D, false, null);
  }

  private RangedHeartseeker learnHeartseeker() {
    for (Adaptation<?> adaptation : ranged.getAdaptations()) {
      if (adaptation instanceof RangedHeartseeker seeker) {
        profile.getData().getSkillLine("ranged").setAdaptation(seeker, 1);
        return seeker;
      }
    }
    throw new AssertionError("No Heartseeker");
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
        platform.world().blockAt(0, 61, 2), BlockFace.NORTH, null, useBlock, useItem));
  }

  private FakeProjectile loose() {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62.5D, 0.5D));
    arrow.setShooter(player);
    adapt.post(new EntityShootBowEvent(player, FakeItem.tool(Id.minecraft("bow"), 384), null, arrow, Hand.MAIN_HAND, 1F, true));
    return arrow;
  }

  /** Backdates the held draw, standing in for the time the player kept the string back. */
  private void heldFor(long millis) throws Exception {
    Map<UUID, Object> draws = draws();
    Class<?> type = Class.forName(SkillRanged.class.getName() + "$Draw");
    Constructor<?> constructor = type.getDeclaredConstructor(long.class, long.class, long.class);
    constructor.setAccessible(true);
    assertThat(draws).containsKey(player.uuid());
    draws.put(player.uuid(), constructor.newInstance(System.currentTimeMillis() - millis, 1000L, 2500L));
  }

  @SuppressWarnings("unchecked")
  private Map<UUID, Object> draws() throws Exception {
    Field field = SkillRanged.class.getDeclaredField("draws");
    field.setAccessible(true);
    return (Map<UUID, Object>) field.get(ranged);
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("ranged");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), ranged)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
