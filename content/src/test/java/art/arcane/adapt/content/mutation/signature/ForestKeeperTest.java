package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.withSettings;

/**
 * Axes leading Herbalism, first ability: a natural Timberfall fell replants the stump and grows the saplings nearest it
 * into full trees. The world is a spy of the bench world whose tree features place a five-log trunk with a leaf cap.
 */
class ForestKeeperTest {
  private static final Id SAPLING = Id.minecraft("oak_sapling");
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id LEAVES = Id.minecraft("oak_leaves");
  private static final int TRUNK = 5;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeWorld trees;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAxes.class, SkillHerbalism.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    bench.player.setSneaking(true);
    for (int x = -14; x <= 20; x++) {
      for (int z = -14; z <= 20; z++) {
        bench.world.set(x, 60, z, "dirt");
      }
    }
    trees = mock(FakeWorld.class, withSettings().spiedInstance(bench.world).defaultAnswer(CALLS_REAL_METHODS));
    doAnswer((InvocationOnMock call) -> plan(call.getArgument(1))).when(trees).planTree(any(Id.class), any(BlockPos.class), anyLong());
    doAnswer((InvocationOnMock call) -> {
      for (BlockChange change : plan(call.getArgument(1))) {
        bench.world.set(change.block().pos(), change.state());
      }
      return true;
    }).when(trees).growTree(any(Id.class), any(BlockPos.class), anyLong());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    bench.close();
  }

  @Test
  void aNaturalFellReplantsTheStumpFromACarriedSapling() {
    learn(1);
    bench.player.inventory().setItem(20, new FakeItem(SAPLING, 2));

    fell(bench.world, 3, 3);

    assertThat(bench.world.blockAt(3, 61, 3).type()).isEqualTo(SAPLING);
    assertThat(bench.count(SAPLING)).isEqualTo(1);
  }

  @Test
  void aNaturalFellGrowsTheNearestSaplingIntoATreeAtLevelOne() {
    learn(1);
    BlockRef near = sapling(6, 3);
    BlockRef far = sapling(10, 3);

    fell(3, 3);

    assertThat(near.type()).isEqualTo(LOG);
    assertThat(bench.world.blockAt(6, 61 + TRUNK, 3).type()).isEqualTo(LEAVES);
    assertThat(far.type()).isEqualTo(SAPLING);
  }

  @Test
  void eachLevelGrowsOneMoreTree() {
    ForestKeeper keeper = learn(3);
    List<BlockRef> young = List.of(sapling(5, 1), sapling(5, 5), sapling(1, 5), sapling(1, 1));

    fell(3, 3);

    long grown = young.stream().filter((BlockRef block) -> block.type().equals(LOG)).count();
    assertThat(grown).isEqualTo(3L);
    assertThat(keeper.trees(1)).isEqualTo(1);
    assertThat(keeper.trees(2)).isEqualTo(2);
  }

  @Test
  void theGrownTreeIsStampedAsForcedGrowth() {
    learn(1);
    sapling(6, 3);

    fell(3, 3);

    BlockRef trunk = bench.world.blockAt(6, 62, 3);
    assertThat(trunk.type()).isEqualTo(LOG);
    assertThat(GrownLedger.isGrown(trunk)).isTrue();
    assertThat(Mutations.farmed(trunk)).isTrue();
  }

  @Test
  void fellingAGrownTreeGrowsNothing() {
    learn(3);
    sapling(6, 3);
    fell(3, 3);
    BlockRef next = sapling(9, 3);

    bench.breakBlock(trees.blockAt(6, 61, 3));
    bench.advance(10);

    assertThat(next.type()).isEqualTo(SAPLING);
  }

  @Test
  void aTreeOfPlacedLogsGrowsNothing() {
    learn(3);
    bench.player.inventory().setItem(20, new FakeItem(SAPLING, 2));
    BlockRef young = sapling(6, 3);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      fell(3, 3);
    }

    assertThat(young.type()).isEqualTo(SAPLING);
    assertThat(bench.count(SAPLING)).isEqualTo(2);
  }

  @Test
  void aSaplingInProtectedLandDoesNotGrow() {
    learn(1);
    BlockRef young = sapling(6, 3);
    Protector claim = refusing(bench.world.blockAt(6, 63, 3));
    AdaptApi.protection().register(claim);
    try {
      fell(3, 3);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(young.type()).isEqualTo(SAPLING);
    assertThat(bench.world.blockAt(6, 63, 3).isAir()).isTrue();
  }

  @Test
  void nothingGrowsWithoutTheLearnedSignature() {
    bench.kit.mutate("axes", "herbalism");
    bench.upgrade("axes", Timberfall.class, 1);
    bench.player.inventory().setItem(20, new FakeItem(SAPLING, 2));
    BlockRef young = sapling(6, 3);

    fell(3, 3);

    assertThat(bench.world.blockAt(3, 61, 3).isAir()).isTrue();
    assertThat(young.type()).isEqualTo(SAPLING);
  }

  @Test
  void saplingsPastTheReachStayYoung() {
    learn(3);
    BlockRef far = sapling(3, 16);

    fell(3, 3);

    assertThat(far.type()).isEqualTo(SAPLING);
  }

  private ForestKeeper learn(int level) {
    bench.signature("axes", "herbalism", level);
    bench.upgrade("axes", Timberfall.class, 1);
    return bench.handler("axes", "herbalism", ForestKeeper.class);
  }

  /** A five-log oak trunk from the sapling with one leaf block on top. */
  private List<BlockChange> plan(BlockPos origin) {
    List<BlockChange> plan = new ArrayList<>();
    for (int y = 0; y < TRUNK; y++) {
      plan.add(new BlockChange(trees.blockAt(origin.x(), origin.y() + y, origin.z()), new FakeBlockState(LOG, Map.of())));
    }
    plan.add(new BlockChange(trees.blockAt(origin.x(), origin.y() + TRUNK, origin.z()), new FakeBlockState(LEAVES, Map.of())));
    return plan;
  }

  private BlockRef sapling(int x, int z) {
    bench.world.set(new BlockPos(x, 61, z), new FakeBlockState(SAPLING, Map.of("stage", "0")));
    return bench.world.blockAt(x, 61, z);
  }

  /** Fells a six-log oak at {@code x, z} through the tree world and lets the trees grow. */
  private void fell(int x, int z) {
    fell(trees, x, z);
  }

  /** Fells a six-log oak at {@code x, z}, breaking its base through {@code world}. */
  private void fell(FakeWorld world, int x, int z) {
    for (int y = 61; y <= 66; y++) {
      bench.world.set(x, y, z, "oak_log");
    }
    bench.breakBlock(world.blockAt(x, 61, z));
    bench.world.set(x, 61, z, "air");
    bench.advance(10);
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
