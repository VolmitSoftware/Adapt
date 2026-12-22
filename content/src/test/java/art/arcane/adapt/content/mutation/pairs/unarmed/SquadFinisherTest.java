package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Golemancy, second ability: Squad Finisher has your golems slam on your finisher and feed your combo. */
class SquadFinisherTest {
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

  private SquadFinisher learn(int level) {
    bench.ability("unarmed", "golemancy", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "golemancy", AbilitySlot.SECOND, SquadFinisher.class);
  }

  private FakeLiving pillager(double x, double z) {
    return MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
  }

  @Test
  void aFinisherMakesAGolemSlamItsOwnTargetAtTheFirstLevel() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);
      FakeLiving foe = pillager(6.5D, 2.5D);
      golem.mob().setTarget(foe);

      moves.finish(zombie, 1);

      assertThat(foe.damageTaken()).isCloseTo(15D, within(1.0E-9D));
      assertThat(foe.hasEffect(Id.minecraft("weakness"))).isTrue();
      assertThat(foe.hasEffect(Id.minecraft("slowness"))).isTrue();
    }
  }

  @Test
  void theTopLevelSlamsForTwoAndAHalfTimesTheGolemsAttack() {
    learn(3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);
      FakeLiving foe = pillager(6.5D, 2.5D);
      golem.mob().setTarget(foe);

      moves.finish(zombie, 1);

      assertThat(foe.damageTaken()).isCloseTo(25D, within(1.0E-9D));
    }
  }

  @Test
  void aGolemWithNoTargetSlamsTheFinishersTarget() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);

      moves.finish(zombie, 1);

      assertThat(zombie.damageTaken()).isGreaterThanOrEqualTo(15D);
    }
  }

  @Test
  void onlyFourGolemsSlam() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      List<FakeLiving> foes = new java.util.ArrayList<>();
      for (int i = 0; i < 5; i++) {
        GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D + i, 1.5D);
        FakeLiving foe = pillager(2.5D + i, 5.5D);
        golem.mob().setTarget(foe);
        foes.add(foe);
      }

      moves.finish(zombie, 1);

      assertThat(foes.stream().filter((FakeLiving foe) -> foe.damageTaken() > 0D).count()).isEqualTo(4L);
    }
  }

  @Test
  void aGolemBeyondSixteenBlocksStaysOut() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 30D);
      FakeLiving foe = pillager(0.5D, 31D);
      golem.mob().setTarget(foe);

      moves.finish(zombie, 1);

      assertThat(foe.damageTaken()).isZero();
    }
  }

  @Test
  void anotherPlayersGolemDoesNotSlam() {
    learn(1);
    try (GolemRig rig = new GolemRig(bench)) {
      FakePlayer other = new FakePlayer("Other", new Loc(bench.world, 20D, SignatureBench.Y, 20D));
      GolemRig.Golem golem = rig.golem(other, GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);
      FakeLiving foe = pillager(6.5D, 2.5D);
      golem.mob().setTarget(foe);

      moves.finish(zombie, 1);

      assertThat(foe.damageTaken()).isZero();
    }
  }

  @Test
  void aGolemHitOnACreatureAddsAComboStack() {
    learn(1);
    bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);

      rig.hit(zombie, golem.mob(), 10D);

      assertThat(UnarmedKit.stacks(bench.player)).isEqualTo(1);
    }
  }

  @Test
  void aGolemOfAnotherPlayerAddsNoStack() {
    learn(1);
    bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    try (GolemRig rig = new GolemRig(bench)) {
      FakePlayer other = new FakePlayer("Other", new Loc(bench.world, 20D, SignatureBench.Y, 20D));
      GolemRig.Golem golem = rig.golem(other, GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);

      rig.hit(zombie, golem.mob(), 10D);

      assertThat(UnarmedKit.stacks(bench.player)).isZero();
    }
  }

  @Test
  void aGolemHitFartherThanSixteenBlocksFromYouAddsNoStack() {
    learn(1);
    bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 0.5D, 30D);

      rig.hit(zombie, golem.mob(), 10D);

      assertThat(UnarmedKit.stacks(bench.player)).isZero();
    }
  }

  @Test
  void aGolemHitOnAnotherGolemAddsNoStack() {
    learn(1);
    bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    try (GolemRig rig = new GolemRig(bench)) {
      GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);
      GolemRig.Golem other = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 5.5D, 2.5D);

      rig.hit(other.mob(), golem.mob(), 10D);

      assertThat(UnarmedKit.stacks(bench.player)).isZero();
    }
  }

  @Test
  void theSquadSendsItsCue() {
    learn(1);
    try (UnarmedCueSpy spy = new UnarmedCueSpy(); GolemRig rig = new GolemRig(bench)) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 2.5D);

      moves.finish(zombie, 1);

      assertThat(spy.sent("squad_finisher")).isTrue();
    }
  }
}
