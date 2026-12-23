package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Blocking, second ability: Bulwark Rush charges from a shield brace behind a frontal guard. */
class BulwarkRushTest {
  private static final int SHIELD_DURABILITY = 336;

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillBlocking.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().setOffHand(FakeItem.tool("shield", SHIELD_DURABILITY));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aBraceShorterThanHalfASecondArmsNothing() {
    BulwarkRush rush = learn(1);

    brace();
    axes.bench.advance(5);
    lower(5);
    swing();

    assertThat(axes.bench.ready(rush)).isTrue();
    assertThat(shieldWear()).isZero();
  }

  @Test
  void movingDuringTheBraceStartsItOver() {
    BulwarkRush rush = learn(1);

    brace();
    axes.bench.advance(6);
    Loc at = axes.bench.player.location();
    axes.bench.adapt.post(new PlayerMoveEvent(axes.bench.player, at, at.add(0.5D, 0D, 0D)));
    axes.bench.advance(6);
    lower(12);
    swing();

    assertThat(axes.bench.ready(rush)).isTrue();
  }

  @Test
  void aSwingWithinTenTicksOfLoweringRushesAndSpendsTheShield() {
    BulwarkRush rush = learn(1);

    brace();
    axes.bench.advance(10);
    lower(10);
    axes.bench.advance(5);
    swing();

    assertThat(axes.bench.ready(rush)).isFalse();
    assertThat(shieldWear()).isEqualTo(10);
  }

  @Test
  void aSwingAfterTheWindowDoesNothing() {
    BulwarkRush rush = learn(1);

    brace();
    axes.bench.advance(10);
    lower(10);
    axes.bench.advance(11);
    swing();

    assertThat(axes.bench.ready(rush)).isTrue();
    assertThat(shieldWear()).isZero();
  }

  @Test
  void theFirstStepHurtsWhatStandsInThePathByLevel() {
    learn(1);
    FakeLiving low = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 1.5D);
    rush();
    assertThat(low.damageTaken()).isCloseTo(2D, within(1.0E-6D));
  }

  @Test
  void theTopLevelPathHitsHarder() {
    learn(3);
    FakeLiving high = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 1.5D);
    rush();
    assertThat(high.damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void frontalHitsAreCancelledDuringTheRushOnly() {
    learn(1);
    FakeLiving front = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 4.5D);
    rush();

    assertThat(hit(front).isCancelled()).isTrue();

    axes.bench.advance(12);
    assertThat(hit(front).isCancelled()).isFalse();
  }

  @Test
  void hitsFromBehindLand() {
    learn(1);
    FakeLiving behind = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, -2.5D);
    rush();

    assertThat(hit(behind).isCancelled()).isFalse();
  }

  @Test
  void theRushEndsInASwingAtTheCreatureAhead() {
    learn(1);
    FakeLiving ahead = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 3.0D);
    rush();
    double path = ahead.damageTaken();

    axes.bench.advance(10);

    assertThat(ahead.damageTaken()).isGreaterThan(path);
  }

  @Test
  void theEndSwingHitsAtFullStrengthWhereTheServerCannotRefillIt() {
    learn(1);
    FakeLiving ahead = MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, 3.0D);
    rush();
    double path = ahead.damageTaken();
    axes.bench.player.attackStrength(0.1F, false);

    axes.bench.advance(10);

    assertThat(ahead.damageTaken() - path).isGreaterThan(8D);
  }

  private BulwarkRush learn(int level) {
    axes.bench.ability("axes", "blocking", AbilitySlot.SECOND, level);
    return axes.bench.handler("axes", "blocking", AbilitySlot.SECOND, BulwarkRush.class);
  }

  private void rush() {
    brace();
    axes.bench.advance(10);
    lower(10);
    swing();
  }

  /** Sneaks and raises the shield. */
  private void brace() {
    axes.bench.player.setSneaking(true);
    axes.bench.player.setBlocking(true);
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.OFF_HAND,
        axes.bench.player.inventory().offHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void lower(int heldTicks) {
    axes.bench.player.setBlocking(false);
    axes.bench.adapt.post(new PlayerStopUsingItemEvent(axes.bench.player, axes.bench.player.inventory().offHand(), heldTicks));
  }

  private void swing() {
    axes.bench.adapt.post(new PlayerAnimationEvent(axes.bench.player, PlayerAnimationEvent.Animation.ARM_SWING));
  }

  private EntityDamageByEntityEvent hit(LivingRef from) {
    return BridgedPost.post(axes.bench.adapt.bus(), () -> new EntityDamageByEntityEvent(axes.bench.player, from, from,
        DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 4D, false, FinalDamage.IDENTITY));
  }

  private int shieldWear() {
    return axes.bench.player.inventory().offHand().damage();
  }
}
