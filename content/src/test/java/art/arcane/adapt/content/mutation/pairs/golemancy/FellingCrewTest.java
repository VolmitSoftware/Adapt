package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.adaptation.golemancy.GolemFirstChopEvent;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/** Golemancy leading Axes, first ability: Felling Crew sends your golems to fell the trees around the one you fell. */
class FellingCrewTest extends GolemAbilityTest {
  private static final int Y = SignatureBench.Y;
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id LEAVES = Id.minecraft("oak_leaves");
  private static final int[][] GROVE = {{4, 0}, {0, 5}, {-5, 2}, {6, 5}, {2, -6}, {-3, -7}, {11, 0}};
  private final Set<Integer> refused = new HashSet<>();

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAxes.class;
  }

  @Override
  String partner() {
    return "axes";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  private void ready(int level) {
    learn(level);
    bench.upgrade("axes", Timberfall.class, 1);
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setSneaking(true);
    Adaptation<?> policy = mock(Adaptation.class, (InvocationOnMock call) -> call.getMethod().getReturnType() == boolean.class ? Boolean.TRUE : null);
    lenient().when(policy.canBlockBreak(any(PlayerRef.class), any(Loc.class))).thenAnswer(invocation -> !refused.contains(((Loc) invocation.getArgument(1)).blockX()));
    GolemancyRuntime.setProtectionPolicy(policy);
    for (int x = -20; x <= 20; x++) {
      for (int z = -20; z <= 20; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("grass_block"));
      }
    }
  }

  private void tree(int x, int z) {
    for (int y = Y; y < Y + 5; y++) {
      bench.world.set(new BlockPos(x, y, z), new FakeBlockState(LOG, java.util.Map.of("axis", "y")));
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        for (int y = Y + 4; y <= Y + 5; y++) {
          if (dx != 0 || dz != 0 || y == Y + 5) {
            bench.world.set(new BlockPos(x + dx, y, z + dz), FakeBlockState.of("oak_leaves"));
          }
        }
      }
    }
  }

  private boolean standing(int x, int z) {
    return LOG.equals(bench.world.blockAt(x, Y + 2, z).type());
  }

  private int standingGrove() {
    int standing = 0;
    for (int[] at : GROVE) {
      standing += standing(at[0], at[1]) ? 1 : 0;
    }
    return standing;
  }

  private void crew(int golems) {
    for (int index = 0; index < golems; index++) {
      rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D + index, 2.5D);
    }
  }

  /** Fells the tree at the origin with a sneaking Timberfall swing and lets the grove come down. */
  private void fell() {
    bench.breakBlock(bench.world.blockAt(0, Y, 0));
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("air"));
    bench.advance(120);
  }

  private void grove() {
    tree(0, 0);
    for (int[] at : GROVE) {
      tree(at[0], at[1]);
    }
  }

  @Test
  void aWoodMinerFellWithThreeGolemsNearFellsThreeMoreTrees() {
    ready(1);
    assertThat(handler(FellingCrew.class)).isNotNull();
    grove();
    crew(3);

    fell();

    assertThat(standingGrove()).isEqualTo(GROVE.length - 3);
    assertThat(standing(4, 0)).isFalse();
    assertThat(standing(0, 5)).isFalse();
    assertThat(standing(-5, 2)).isFalse();
    assertThat(bench.count(LOG)).isGreaterThanOrEqualTo(15);
  }

  @Test
  void aHigherLevelFellsMoreTreesFartherOut() {
    ready(3);
    grove();
    crew(3);

    fell();

    assertThat(standingGrove()).isZero();
  }

  @Test
  void treesFartherThanTheLevelReachStand() {
    ready(1);
    grove();
    crew(3);

    fell();

    assertThat(standing(11, 0)).isTrue();
  }

  @Test
  void withoutGolemsNearNothingElseFalls() {
    ready(1);
    grove();

    fell();

    assertThat(standingGrove()).isEqualTo(GROVE.length);
  }

  @Test
  void logsAPlayerPlacedAreNeverFelled() {
    ready(1);
    grove();
    crew(3);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenAnswer(invocation -> ((BlockRef) invocation.getArgument(0)).x() != 0);
      fell();
    }

    assertThat(standingGrove()).isEqualTo(GROVE.length);
  }

  @Test
  void aTreeTheOwnerMayNotBreakStandsAndAnotherTakesItsPlace() {
    ready(1);
    refused.add(4);
    grove();
    crew(3);

    fell();

    assertThat(standing(4, 0)).isTrue();
    assertThat(standingGrove()).isEqualTo(GROVE.length - 3);
  }

  @Test
  void aSecondGroveFellWaitsForTheCooldown() {
    ready(1);
    grove();
    tree(0, 9);
    crew(3);
    fell();
    int after = standingGrove();

    bench.world.set(new BlockPos(0, Y, 9), new FakeBlockState(LOG, java.util.Map.of("axis", "y")));
    bench.breakBlock(bench.world.blockAt(0, Y, 9));
    bench.world.set(new BlockPos(0, Y, 9), FakeBlockState.of("air"));
    bench.advance(120);

    assertThat(standingGrove()).isEqualTo(after);
  }

  @Test
  void theCrewFellsWithTheOwnCueAtEachTree() {
    ready(1);
    grove();
    crew(2);
    List<AdaptEffectEvent> cues = watchCues();

    fell();

    assertThat(named(cues, GolemancyDeclarations.CUE_FELLING_CREW)).hasSize(3).allSatisfy((AdaptEffectEvent cue) -> {
      assertThat(cue.args().vector("golem", null)).isNotNull();
      assertThat(cue.args().id("log", null)).isEqualTo(LOG);
    });
  }

  @Test
  void aLumberGolemFellsTheWholeTreeAtItsFirstChopAndPaysTheHomeChest() {
    ready(1);
    tree(5, 5);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);

    firstChop(golem);

    assertThat(standing(5, 5)).isFalse();
    assertThat(bench.world.blockAt(5, Y + 4, 5).isAir()).isTrue();
    assertThat(chest.contains(LOG, 5)).isTrue();
  }

  @Test
  void aLumberGolemWithoutTheAbilityLeavesTheTreeToItsOwnWork() {
    mutateOnly();
    bench.upgrade("axes", Timberfall.class, 1);
    tree(5, 5);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.LUMBER, 3.5D, 0.5D);
    rig.homeChest(golem, 8, 8);

    firstChop(golem);

    assertThat(standing(5, 5)).isTrue();
  }

  private void firstChop(GolemRig.Golem golem) {
    for (int x = 3; x <= 7; x++) {
      for (int z = 3; z <= 7; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("grass_block"));
      }
    }
    GolemTask task = GolemTask.builder("fell", GolemTarget.block(bench.world.uid(), 5, Y, 5)).build();
    bench.adapt.post(new GolemFirstChopEvent(bench.player, golem.handle(), task));
    bench.advance(4);
  }
}
