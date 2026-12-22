package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

/** Unarmed leading Golemancy, first ability: Golem Catch curves a thrown mob to your golem, which slams it. */
class GolemCatchTest {
  private static final double GOLEM_Z = 4D;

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
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GolemCatch learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.FIRST, GolemCatch.class);
  }

  /** Throws the zombie and brings it to the golem on the next tick, as a flight that curved would. */
  private void throwAtGolem() {
    moves.hurl(zombie);
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, GOLEM_Z - 0.5D));
    moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);
  }

  @Test
  void aCreatureThrownWithAGolemNearIsSlammedForTheGolemsAttackAtTheFirstLevel() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(zombie.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    }
  }

  @Test
  void theSlamWaitsOutTheCatchHold() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(6);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void theTopLevelSlamsForTwiceTheGolemsAttack() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(zombie.damageTaken()).isCloseTo(20D, within(1.0E-9D));
    }
  }

  @Test
  void theFlightBendsTowardTheGolemWithoutAiming() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);
      moves.hurl(zombie);

      moves.fly(zombie, new Vec3(1D, 0.2D, 0D), false);

      assertThat(zombie.velocity().z()).isPositive();
      assertThat(Math.hypot(zombie.velocity().x(), zombie.velocity().z())).isCloseTo(1D, within(1.0E-6D));
    }
  }

  @Test
  void theCatchAddsTwoComboStacks() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);
      throwAtGolem();
      bench.upgrade("unarmed", UnbrokenCombo.class, 3);

      bench.advance(12);

      assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(2);
    }
  }

  @Test
  void theSlamSetsOffSeismicThrowsWaveAtTheGolem() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);
      FakeLiving bystander = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(bystander.damageTaken()).isPositive();
    }
  }

  @Test
  void aGolemBeyondTheLevelsRangeDoesNotCatch() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 11D);

      moves.hurl(zombie);
      zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 10.5D));
      moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);
      bench.advance(12);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void theNextLevelReachesTheSameGolem() {
    learn(2);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 11D);

      moves.hurl(zombie);
      zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 1D, 10.5D));
      moves.fly(zombie, new Vec3(0D, 0.2D, 0.6D), false);
      bench.advance(12);

      assertThat(zombie.damageTaken()).isCloseTo(15D, within(1.0E-9D));
    }
  }

  @Test
  void aCopperGolemDoesNotCatch() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.COPPER, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void anotherPlayersGolemDoesNotCatch() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      FakePlayer other = new FakePlayer("Other", new Loc(bench.world, 20D, SignatureBench.Y, 20D));
      rig.golem(other, GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(zombie.damageTaken()).isZero();
    }
  }

  @Test
  void theCatchSendsItsCuesAndNothingFiresWithoutAGolem() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, GOLEM_Z);

      throwAtGolem();
      bench.advance(12);

      assertThat(spy.sent("golem_catch")).isTrue();
      assertThat(spy.sent("golem_catch_slam")).isTrue();
    }
  }

  @Test
  void aThrowWithNoGolemAroundSendsNothing() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); GolemRig rig = new GolemRig(bench)) {
      throwAtGolem();
      bench.advance(12);

      assertThat(spy.sent("golem_catch")).isFalse();
      assertThat(zombie.damageTaken()).isZero();
    }
  }
}
