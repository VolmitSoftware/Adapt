package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemTaskBoard;
import art.arcane.adapt.content.golem.GolemWorkStats;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeContainer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BasaltBreakersTest extends GolemAbilityTest {
  private static final int ROW_Z = 2;
  private NodeKey node;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillNether.class;
  }

  @Override
  String partner() {
    return "nether";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void atTheTopLevelFourBreaksInTheNetherBringDownThreeMoreRocks() {
    learn(3);
    assertThat(handler(BasaltBreakers.class)).isNotNull();
    bench.world.environment(Environment.NETHER, 0L);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 1.5D);
    FakeContainer chest = rig.homeChest(breaker, 8, 8);
    GolemTaskBoard board = rockRow("netherrack");

    for (int i = 0; i < 4; i++) {
      done(breaker);
    }

    assertThat(rocksLeft()).isEqualTo(3);
    assertThat(board.tasks(node)).hasSize(3);
    assertThat(chest.contains(Id.minecraft("netherrack"), 3)).isTrue();
  }

  @Test
  void breaksTheBreakersOwnWorkFinishesReachTheAbility() {
    learn(3);
    bench.world.environment(Environment.NETHER, 0L);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 1.5D);
    rig.homeChest(breaker, 8, 8);
    rockRow("netherrack");

    for (int i = 0; i < 4; i++) {
      GolemWorkStats.completed(breaker.handle(), GolemTask.builder(node, NodeType.BREAKER, GolemWork.BREAK,
          GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 4)).build());
      bench.advance(2);
    }

    assertThat(rocksLeft()).isEqualTo(3);
  }

  @Test
  void overworldBreakersBringDownExtraRocksToo() {
    learn(3);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 1.5D);
    rig.homeChest(breaker, 8, 8);
    rockRow("netherrack");

    for (int i = 0; i < 4; i++) {
      done(breaker);
    }

    assertThat(rocksLeft()).isEqualTo(3);
  }

  @Test
  void theFirstLevelBringsDownOneMoreRockForEveryFourBreaks() {
    learn(1);
    bench.world.environment(Environment.NETHER, 0L);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 1.5D);
    rig.homeChest(breaker, 8, 8);
    rockRow("basalt");

    for (int i = 0; i < 4; i++) {
      done(breaker);
    }

    assertThat(rocksLeft()).isEqualTo(5);
  }

  @Test
  void onlyNetherRockOfTheNodesOpenTasksComesDown() {
    learn(3);
    bench.world.environment(Environment.NETHER, 0L);
    GolemRig.Golem breaker = rig.golem(GolemBody.IRON, GolemCoreType.BREAKER, 3.5D, 1.5D);
    rig.homeChest(breaker, 8, 8);
    GolemTaskBoard board = rockRow("nether_quartz_ore");
    bench.world.set(3, SignatureBench.Y, 0, "netherrack");

    for (int i = 0; i < 4; i++) {
      done(breaker);
    }

    assertThat(board.tasks(node)).hasSize(6);
    assertThat(bench.world.blockAt(new BlockPos(3, SignatureBench.Y, 0)).type()).isEqualTo(Id.minecraft("netherrack"));
  }

  @Test
  void anotherCoreBreaksNothingExtra() {
    learn(3);
    rockRow("netherrack");
    GolemRig.Golem gatherer = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 3.5D, 1.5D);
    for (int i = 0; i < 4; i++) {
      done(gatherer);
    }
    assertThat(rocksLeft()).isEqualTo(6);
  }

  /** Six blocks of {@code type} in a row beside the golem, each an open break task of one Breaker Node. */
  private GolemTaskBoard rockRow(String type) {
    node = new NodeKey(bench.world.uid(), 3, SignatureBench.Y - 1, 6, BlockFace.UP);
    GolemTaskBoard board = rig.boards().board(bench.world.uid());
    for (int x = 1; x <= 6; x++) {
      bench.world.set(x, SignatureBench.Y, ROW_Z, type);
      board.offer(GolemTask.builder(node, NodeType.BREAKER, GolemWork.BREAK,
          GolemTarget.block(bench.world.uid(), x, SignatureBench.Y, ROW_Z)).build(), 64);
    }
    return board;
  }

  private int rocksLeft() {
    int left = 0;
    for (int x = 1; x <= 6; x++) {
      if (!bench.world.blockAt(new BlockPos(x, SignatureBench.Y, ROW_Z)).isAir()) {
        left++;
      }
    }
    return left;
  }

  /** The Breaker finished a break of a block off the row, as its own work does between the row's blocks. */
  private void done(GolemRig.Golem golem) {
    GolemTask task = GolemTask.builder(node, NodeType.BREAKER, GolemWork.BREAK,
        GolemTarget.block(bench.world.uid(), 3, SignatureBench.Y, 4)).build();
    bench.adapt.post(new GolemTaskDoneEvent(bench.player, golem.handle(), golem.mob().location(), task));
    bench.advance(2);
  }
}
