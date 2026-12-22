package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.xp.XpProvenanceListener;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.event.block.StructureGrowEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, third ability: Clearcut fells every natural tree whose base stands inside the chalk guide. */
class ClearcutTest {
  private static final int Y = SignatureBench.Y;
  private static final int HEIGHT = 5;
  private static final Id LOG = Id.minecraft("oak_log");
  private static final Id SAPLING = Id.minecraft("oak_sapling");

  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    rig.bench.player.teleport(new Loc(rig.bench.world, 0.5D, Y, 0.5D, 0F, 0F), null);
    rig.bench.player.holding(FakeItem.tool("iron_axe", 250));
    rig.bench.player.setSneaking(true);
    for (int x = -2; x <= 14; x++) {
      for (int z = -2; z <= 14; z++) {
        rig.block(x, Y - 1, z, "stone");
      }
    }
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(rig.bench.world.uid(),
        List.of(new ChalkWandItem.Point(2, Y, 2), new ChalkWandItem.Point(10, Y, 10)), ChalkWandItem.Plane.XZ));
    rig.bench.player.inventory().setItem(8, wand);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(WorldDataPort.class);
    rig.close();
  }

  private Clearcut learn(int level) {
    return rig.learn(AbilitySlot.THIRD, level, Clearcut.class);
  }

  private void tree(int x, int z) {
    for (int y = Y; y < Y + HEIGHT; y++) {
      rig.bench.world.set(new BlockPos(x, y, z), new FakeBlockState(LOG, Map.of("axis", "y")));
    }
  }

  /** Trees on every other column of the guide, row by row from its near corner, {@code count} of them. */
  private List<BlockPos> grove(int count) {
    List<BlockPos> stumps = new ArrayList<>();
    for (int z = 2; z <= 10 && stumps.size() < count; z += 2) {
      for (int x = 2; x <= 10 && stumps.size() < count; x += 2) {
        tree(x, z);
        stumps.add(new BlockPos(x, Y, z));
      }
    }
    return stumps;
  }

  private boolean standing(int x, int z) {
    for (int y = Y; y < Y + HEIGHT; y++) {
      if (!rig.bench.world.blockAt(x, y, z).type().equals(LOG)) {
        return false;
      }
    }
    return true;
  }

  private boolean cleared(int x, int z) {
    for (int y = Y; y < Y + HEIGHT; y++) {
      if (!rig.bench.world.blockAt(x, y, z).isAir()) {
        return false;
      }
    }
    return true;
  }

  private BlockBreakEvent chop(int x, int z) {
    return rig.bench.breakBlock(rig.bench.world.blockAt(x, Y + 1, z));
  }

  private int fallen(List<BlockPos> stumps) {
    int fallen = 0;
    for (BlockPos stump : stumps) {
      fallen += cleared(stump.x(), stump.z()) ? 1 : 0;
    }
    return fallen;
  }

  private Protector refusing(ProtectionCheck refused, int x, int y, int z) {
    Protector claim = new Protector() {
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
        return check != refused || location.blockX() != x || location.blockY() != y || location.blockZ() != z;
      }
    };
    AdaptApi.protection().register(claim);
    return claim;
  }

  @Test
  void onlyTreesWithBasesInsideTheGuideFall() {
    learn(1);
    tree(4, 4);
    tree(8, 8);
    tree(12, 12);

    BlockBreakEvent e = chop(4, 4);
    rig.bench.advance(5);

    assertThat(e.isCancelled()).isTrue();
    assertThat(cleared(4, 4)).isTrue();
    assertThat(cleared(8, 8)).isTrue();
    assertThat(standing(12, 12)).isTrue();
    assertThat(rig.bench.count(LOG)).isEqualTo(2 * HEIGHT);
    assertThat(rig.bench.profile.getData().getStat("architect.clearcut.trees")).isEqualTo(2D);
  }

  @Test
  void aTreeWithOneProtectedBlockIsLeftWhole() {
    learn(1);
    tree(4, 4);
    tree(8, 8);
    Protector claim = refusing(ProtectionCheck.BLOCK_BREAK, 8, Y + 2, 8);
    try {
      chop(4, 4);
      rig.bench.advance(5);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(cleared(4, 4)).isTrue();
    assertThat(standing(8, 8)).isTrue();
  }

  @Test
  void placedLogTowersAreSkipped() {
    learn(1);
    tree(4, 4);
    tree(8, 8);
    for (int y = Y; y < Y + HEIGHT; y++) {
      XpProvenance.recordPlacement(rig.bench.world.blockAt(8, y, 8), rig.bench.player);
    }

    chop(4, 4);
    rig.bench.advance(5);

    assertThat(cleared(4, 4)).isTrue();
    assertThat(standing(8, 8)).isTrue();
  }

  @Test
  void aStruckPlacedTowerDoesNotStartAClearcut() {
    Clearcut cut = learn(1);
    tree(4, 4);
    tree(8, 8);
    for (int y = Y; y < Y + HEIGHT; y++) {
      XpProvenance.recordPlacement(rig.bench.world.blockAt(4, y, 4), rig.bench.player);
    }

    BlockBreakEvent e = chop(4, 4);
    rig.bench.advance(5);

    assertThat(e.isCancelled()).isFalse();
    assertThat(standing(8, 8)).isTrue();
    assertThat(rig.bench.ready(cut)).isTrue();
  }

  @Test
  void aTreeGrownFromAPlantedSaplingFalls() {
    learn(1);
    tree(4, 4);
    BlockRef sapling = rig.bench.world.blockAt(8, Y, 8);
    XpProvenance.recordPlacement(sapling, rig.bench.player);
    tree(8, 8);
    List<BlockChange> grown = new ArrayList<>();
    for (int y = Y; y < Y + HEIGHT; y++) {
      BlockRef log = rig.bench.world.blockAt(8, y, 8);
      grown.add(new BlockChange(log, log.state()));
    }
    new XpProvenanceListener().on(new StructureGrowEvent(sapling, rig.bench.player, true, grown));

    chop(4, 4);
    rig.bench.advance(5);

    assertThat(cleared(8, 8)).isTrue();
  }

  @Test
  void onlyTheFirstTreePaysAxesXp() {
    learn(1);
    tree(4, 4);
    tree(8, 8);
    tree(6, 10);

    chop(4, 4);
    rig.bench.advance(5);

    assertThat(cleared(6, 10)).isTrue();
    assertThat(rig.bench.profile.getData().getStat("axes.blocks.broken")).isEqualTo((double) HEIGHT);
  }

  @Test
  void replantingPutsSaplingsOnlyWhereThePlayerMayBuild() {
    MutationAdaptation adaptation = rig.bench.ability("architect", "axes", AbilitySlot.THIRD, 1);
    assertThat(PlayerPreferences.set(adaptation, rig.bench.profile, Clearcut.REPLANT, CommonPreferences.Toggle.ON)).isTrue();
    rig.bench.player.inventory().setItem(3, new FakeItem(SAPLING, 2));
    tree(4, 4);
    tree(8, 8);
    Protector claim = refusing(ProtectionCheck.BLOCK_PLACE, 8, Y, 8);
    try {
      chop(4, 4);
      rig.bench.advance(5);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(rig.bench.world.blockAt(4, Y, 4).type()).isEqualTo(SAPLING);
    assertThat(rig.bench.world.blockAt(8, Y, 8).isAir()).isTrue();
    assertThat(rig.bench.count(SAPLING)).isEqualTo(1);
  }

  @Test
  void stumpsStayBareWithReplantingOff() {
    learn(1);
    rig.bench.player.inventory().setItem(3, new FakeItem(SAPLING, 2));
    tree(4, 4);

    chop(4, 4);
    rig.bench.advance(5);

    assertThat(rig.bench.world.blockAt(4, Y, 4).isAir()).isTrue();
    assertThat(rig.bench.count(SAPLING)).isEqualTo(2);
  }

  @Test
  void eachTickBreaksNoMoreThanTheLevelBudgetAndTheCooldownStarts() {
    Clearcut cut = learn(1);
    List<BlockPos> stumps = grove(8);

    chop(2, 2);
    rig.bench.advance(1);

    int broken = 0;
    for (BlockPos stump : stumps) {
      for (int y = Y; y < Y + HEIGHT; y++) {
        broken += rig.bench.world.blockAt(stump.x(), y, stump.z()).isAir() ? 1 : 0;
      }
    }
    assertThat(broken).isEqualTo(32);
    assertThat(rig.bench.ready(cut)).isFalse();

    rig.bench.advance(5);

    assertThat(fallen(stumps)).isEqualTo(8);
  }

  @Test
  void aFirstLevelClearcutFellsAtMostEightTrees() {
    learn(1);
    List<BlockPos> stumps = grove(10);

    chop(2, 2);
    rig.bench.advance(10);

    assertThat(fallen(stumps)).isEqualTo(8);
  }

  @Test
  void theTreeCountGrowsWithTheLevel() {
    learn(2);
    List<BlockPos> stumps = grove(10);

    chop(2, 2);
    rig.bench.advance(10);

    assertThat(fallen(stumps)).isEqualTo(10);
  }

  @Test
  void noFinishedGuideMeansAnOrdinaryBreak() {
    Clearcut cut = learn(1);
    rig.bench.player.inventory().clear(8);
    tree(4, 4);
    tree(8, 8);

    BlockBreakEvent e = chop(4, 4);

    assertThat(e.isCancelled()).isFalse();
    assertThat(standing(8, 8)).isTrue();
    assertThat(rig.bench.ready(cut)).isTrue();
  }
}
