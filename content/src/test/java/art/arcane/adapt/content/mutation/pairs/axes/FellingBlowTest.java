package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Ranged, third ability: Felling Blow slams a creature your arrows struck in the air, or a levitating one. */
class FellingBlowTest {
  private static final Id LEVITATION = Id.minecraft("levitation");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRanged.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = mob("zombie", 63D);
    zombie.addEffect(EffectInstance.of(LEVITATION, 100, 0));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void drawingPicksTheStrongestAvailableAxeWithoutInterruptingTheBow() {
    learn(3);
    FakeLiving rushing = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeItem bow = FakeItem.tool("bow", 384);
    axes.bench.player.holding(bow);
    axes.bench.player.inventory().setItem(2, FakeItem.tool("wooden_axe", 59));
    axes.bench.player.inventory().setItem(6, FakeItem.tool("netherite_axe", 2031));
    axes.bench.player.setActiveItem(bow);
    axes.bench.player.setHandRaised(true);
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bow, null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    axes.bench.advance(10);
    assertThat(rushing.damageTaken()).isEqualTo(10D);
    assertThat(rushing.velocity().z()).isGreaterThan(1D);
    assertThat(axes.bench.player.inventory().item(6).damage()).isOne();
    assertThat(axes.bench.player.inventory().item(2).damage()).isZero();
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("bow"));
    axes.bench.player.setHandRaised(false);
    axes.bench.advance(50);
    assertThat(rushing.damageTaken()).isEqualTo(10D);
  }

  @Test
  void aDrawWhoseClickEndedOnABlockThatTookNoUseGuardsToo() {
    learn(3);
    FakeLiving rushing = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeItem bow = FakeItem.tool("bow", 384);
    axes.bench.player.holding(bow);
    axes.bench.player.inventory().setItem(6, FakeItem.tool("netherite_axe", 2031));
    axes.bench.player.setActiveItem(bow);
    axes.bench.player.setHandRaised(true);

    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bow, axes.bench.world.blockAt(0, 60, 4), BlockFace.UP, null, UseResult.DENY, UseResult.DEFAULT));
    axes.bench.advance(10);

    assertThat(rushing.damageTaken()).isEqualTo(10D);
  }

  @Test
  void aHitEndsTheLevitationAndTheLandingHurts() {
    learn(1);

    strike(zombie);
    assertThat(zombie.hasEffect(LEVITATION)).isFalse();
    zombie.setOnGround(true);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(3D);
  }

  @Test
  void theTopLevelSlamsHarder() {
    learn(3);

    strike(zombie);
    zombie.setOnGround(true);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(7D);
  }

  @Test
  void anArrowHitOnAFlierMarksItForAnAxeHit() {
    learn(1);
    FakeLiving phantom = mob("phantom", 64D);

    shoot(phantom);
    strike(phantom);
    phantom.setOnGround(true);
    axes.bench.advance(1);

    assertThat(phantom.damageTaken()).isEqualTo(3D);
  }

  @Test
  void noLevitationIsNeededOnceMarked() {
    learn(2);
    FakeLiving blaze = mob("blaze", 63D);

    shoot(blaze);
    strike(blaze);
    blaze.setOnGround(true);
    axes.bench.advance(1);

    assertThat(blaze.hasEffect(LEVITATION)).isFalse();
    assertThat(blaze.damageTaken()).isEqualTo(5D);
  }

  @Test
  void aThrownAxeImpactOnAMarkedBlazeSlamsIt() {
    learn(1);
    FakeLiving blaze = mob("blaze", 63D);

    shoot(blaze);
    axes.land(axes.thrown("iron_axe"), blaze);
    blaze.setOnGround(true);
    axes.bench.advance(1);

    assertThat(blaze.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aFlierThatKeepsFlyingIsPushedDownEveryTickAndLands() {
    learn(1);
    FakeLiving phantom = mob("phantom", 64D);
    phantom.setGravity(false);

    shoot(phantom);
    strike(phantom);
    for (int tick = 0; tick < 5; tick++) {
      phantom.setVelocity(new Vec3(0D, 0.3D, 0D));
      axes.bench.advance(1);
      assertThat(phantom.velocity().y()).isEqualTo(-1.5D);
    }
    phantom.setOnGround(true);
    axes.bench.advance(1);

    assertThat(phantom.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aSlamThatNeverLandsIsDealtWhenTheWaitRunsOut() {
    learn(1);
    FakeLiving phantom = mob("phantom", 64D);

    shoot(phantom);
    strike(phantom);
    axes.bench.advance(59);
    assertThat(phantom.damageTaken()).isZero();
    axes.bench.advance(2);

    assertThat(phantom.damageTaken()).isEqualTo(3D);
  }

  @Test
  void aMarkedMobOverDeepWaterTakesTheSlamOnHittingTheWater() {
    learn(1);
    FakeLiving phantom = mob("phantom", 64D);

    shoot(phantom);
    strike(phantom);
    phantom.setInWater(true);
    axes.bench.advance(1);

    assertThat(phantom.damageTaken()).isEqualTo(3D);
  }

  @Test
  void anAxeHitOnAnAirborneMobThePlayerNeverShotDoesNothing() {
    learn(3);
    FakeLiving phantom = mob("phantom", 64D);

    strike(phantom);
    phantom.setOnGround(true);
    axes.bench.advance(2);

    assertThat(phantom.damageTaken()).isZero();
  }

  @Test
  void aMarkRunsOut() {
    learn(3);
    axes.bench.handler("axes", "ranged", AbilitySlot.THIRD, FellingBlow.class).getConfig().markMillis = -1L;
    FakeLiving phantom = mob("phantom", 64D);

    shoot(phantom);
    strike(phantom);
    phantom.setOnGround(true);
    axes.bench.advance(2);

    assertThat(phantom.damageTaken()).isZero();
  }

  @Test
  void anArrowHitOnAGroundedMobLeavesNoMark() {
    learn(3);
    FakeLiving husk = mob("husk", 61D);
    husk.setOnGround(true);

    shoot(husk);
    strike(husk);
    axes.bench.advance(2);

    assertThat(husk.damageTaken()).isZero();
  }

  @Test
  void aGroundedMobIsNotSlammed() {
    learn(3);
    zombie.removeEffect(LEVITATION);
    zombie.setOnGround(true);

    strike(zombie);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aBossIsNeverMarked() {
    learn(3);
    FakeLiving wither = mob("wither", 64D);
    wither.trait(EntityTrait.BOSS);

    shoot(wither);
    strike(wither);
    wither.setOnGround(true);
    axes.bench.advance(2);

    assertThat(wither.damageTaken()).isZero();
  }

  @Test
  void aSecondFellInsideTheCooldownDoesNothing() {
    learn(3);
    FakeLiving phantom = mob("phantom", 64D);

    strike(zombie);
    zombie.setOnGround(true);
    axes.bench.advance(2);
    shoot(phantom);
    strike(phantom);
    phantom.setOnGround(true);
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isEqualTo(7D);
    assertThat(phantom.damageTaken()).isZero();
  }

  private void learn(int level) {
    axes.bench.ability("axes", "ranged", AbilitySlot.THIRD, level);
  }

  private FakeLiving mob(String type, double y) {
    FakeLiving mob = axes.bench.world.add(new Struck(Id.minecraft(type), new Loc(axes.bench.world, 0.5D, y, 2.5D)));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    mob.setOnGround(false);
    return mob;
  }

  /** The player's arrow striking {@code target}. */
  private void shoot(FakeLiving target) {
    FakeProjectile arrow = axes.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), target.location()));
    arrow.trait(EntityTrait.ARROW);
    arrow.setShooter(axes.bench.player);
    axes.bench.adapt.post(new ProjectileHitEvent((ProjectileRef) arrow, target, null, null));
  }

  /** The axe hit, which leaves the mob in its hurt-immunity window as the game does. */
  private void strike(FakeLiving target) {
    axes.bench.kit.hit(axes.bench.player, target, 1D, false);
    target.setNoDamageTicks(target.maxNoDamageTicks());
  }

  /** A mob that shrugs off damage in the first half of its hurt-immunity window, as the game does. */
  private static final class Struck extends FakeLiving {
    Struck(Id type, Loc at) {
      super(type, at);
    }

    @Override
    public void damage(double amount, EntityRef source) {
      if (noDamageTicks() <= maxNoDamageTicks() / 2) {
        super.damage(amount, source);
      }
    }
  }
}
