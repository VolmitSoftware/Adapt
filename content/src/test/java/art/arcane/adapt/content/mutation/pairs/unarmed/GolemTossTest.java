package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Golemancy, third ability: Golem Toss lifts your golem and drops it as a quake. */
class GolemTossTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillGolemancy.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 6.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GolemToss learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.THIRD, GolemToss.class);
  }

  private void lift(GolemRig.Golem golem) {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, null));
  }

  private void letGo() {
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));
  }

  /** Lifts, throws, and lets the golem come down where the zombie stands. */
  private void toss(GolemRig.Golem golem) {
    lift(golem);
    bench.advance(2);
    letGo();
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 2D, 6.5D));
    golem.mob().setOnGround(false);
    bench.advance(1);
    golem.mob().moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 6.5D));
    golem.mob().setOnGround(true);
    bench.advance(2);
  }

  @Test
  void anIronGolemTossedLandsAQuakeForItsAttackAtTheFirstLevel() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      toss(golem);

      assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
      assertThat(zombie.velocity().y()).isGreaterThan(0D);
    }
  }

  @Test
  void theTopLevelQuakesForOneAndAHalfTimesTheAttack() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      toss(golem);

      assertThat(zombie.damageTaken()).isCloseTo(15D, within(1.0E-9D));
    }
  }

  @Test
  void aCopperGolemCanBeTossedToo() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      toss(golem);

      assertThat(zombie.damageTaken()).isGreaterThan(0D);
    }
  }

  @Test
  void theLevelOneQuakeStopsShortOfFourBlocks() {
    FakeLiving far = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 6.5D);
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      toss(rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D));
      assertThat(far.damageTaken()).isZero();
    }
  }

  @Test
  void theLevelTwoQuakeReachesFourBlocks() {
    FakeLiving far = MutationKit.zombie(bench.world, 4.5D, SignatureBench.Y, 6.5D);
    learn(2);
    try (GolemRig rig = new GolemRig(bench)) {
      toss(rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D));
      assertThat(far.damageTaken()).isGreaterThan(0D);
    }
  }

  @Test
  void theTossedGolemTakesNoFallDamage() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);
      toss(golem);

      EntityDamageEvent fall = bench.adapt.post(new EntityDamageEvent(golem.mob(), DamageCause.FALL, Id.minecraft("fall"), 12D, FinalDamage.IDENTITY));

      assertThat(fall.isCancelled()).isTrue();
    }
  }

  @Test
  void aSecondTossWaitsOutTheCooldown() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);
      toss(golem);
      double first = zombie.damageTaken();

      toss(golem);

      assertThat(zombie.damageTaken()).isCloseTo(first, within(1.0E-9D));
    }
  }

  @Test
  void anotherPlayersGolemCannotBeLifted() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      FakePlayer other = new FakePlayer("Other", new Loc(bench.world, 20D, SignatureBench.Y, 20D));
      GolemRig.Golem golem = rig.golem(other, GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      toss(golem);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void fullHandsLiftNothing() {
    learn(3);
    bench.player.holding(FakeItem.of("stick"));
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D);

      toss(golem);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void theLiftAndLandingSendTheirCues() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); GolemRig rig = new GolemRig(bench)) {
      toss(rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 1.5D));

      assertThat(spy.sent("golem_toss")).isTrue();
      assertThat(spy.sent("golem_quake")).isTrue();
    }
  }
}
