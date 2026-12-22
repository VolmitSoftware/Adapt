package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Axes leading Architect, first ability: Transplant remembers felled trees and sets them down again, paid. */
class TransplantTest {
  private static final Id OAK_LOG = Id.minecraft("oak_log");
  private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");
  private static final Id OAK_SAPLING = Id.minecraft("oak_sapling");
  private static final Id BIRCH_LOG = Id.minecraft("birch_log");
  private static final int LOGS = 6;
  private static final int LEAVES = 17;
  private static final int CAPTURE_TICKS = 100;
  private static final int SETTLE_TICKS = 40 + 40;

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillArchitect.class));
    for (int x = -8; x <= 8; x++) {
      for (int z = -12; z <= 8; z++) {
        axes.bench.world.set(x, 60, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aFelledTreeIsSetDownAgainPaidLogForLogWithItsBankedCanopy() {
    transplant(1);
    fellTree(3, 3, "oak");
    int before = held(OAK_LOG);

    setDown(0, -6);

    for (int y = 61; y <= 66; y++) {
      assertThat(axes.bench.world.blockAt(0, y, -6).type()).as("log at y " + y).isEqualTo(OAK_LOG);
    }
    assertThat(leavesAround(0, -6)).isEqualTo(LEAVES);
    assertThat(held(OAK_LOG)).isEqualTo(before - LOGS);
  }

  @Test
  void aBankingFellKeepsOneSaplingAndDropsNoOtherLeafLoot() {
    transplant(1);
    plantTree(3, 3, "oak");
    fell(3, 3);
    BlockRef leaf = axes.bench.world.blockAt(2, 67, 2);
    List<ItemEntityRef> drops = new ArrayList<>(List.of(
        axes.bench.world.createItemEntity(leaf.center().position(), FakeItem.of("oak_sapling")),
        axes.bench.world.createItemEntity(leaf.center().position(), FakeItem.of("stick")),
        axes.bench.world.createItemEntity(leaf.center().position(), FakeItem.of("oak_sapling"))));

    BlockDropItemEvent event = axes.bench.adapt.post(new BlockDropItemEvent(axes.bench.player, leaf, FakeBlockState.of("oak_leaves"), drops));
    axes.bench.advance(CAPTURE_TICKS + 2);

    assertThat(event.items()).allMatch((ItemEntityRef drop) -> drop.item().type().equals(OAK_SAPLING));
    assertThat(event.items().size() + held(OAK_SAPLING)).isEqualTo(1);
  }

  @Test
  void aFellWithNoSaplingDropGivesOneSapling() {
    transplant(1);
    fellTree(3, 3, "oak");

    assertThat(held(OAK_SAPLING)).isEqualTo(1);
  }

  @Test
  void aPlayerPlacedTrunkIsNotRemembered() {
    transplant(1);
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      fellTree(3, 3, "oak");
    }
    int before = held(OAK_LOG);

    setDown(0, -6);

    assertThat(axes.bench.world.blockAt(0, 61, -6).isAir()).isTrue();
    assertThat(held(OAK_LOG)).isEqualTo(before);
  }

  @Test
  void carriedLeavesPayFirstAndTheBankIsSpentByOnePlacement() throws ReflectiveOperationException {
    transplant(1);
    fellTree(3, 3, "oak");
    axes.bench.player.inventory().addItem(new FakeItem(OAK_LEAVES, 5));
    int before = held(OAK_LOG);

    setDown(0, -6);
    assertThat(leavesAround(0, -6)).isEqualTo(LEAVES);
    assertThat(held(OAK_LEAVES)).isZero();

    ThrownWallTest.clearCooldowns(axes.bench.player);
    setDown(-5, -6);

    assertThat(axes.bench.world.blockAt(-5, 66, -6).type()).isEqualTo(OAK_LOG);
    assertThat(leavesAround(-5, -6)).isZero();
    assertThat(held(OAK_LOG)).isEqualTo(before - 2 * LOGS);
  }

  @Test
  void protectedAndOccupiedCellsAreSkippedAndNotPaid() {
    transplant(1);
    fellTree(3, 3, "oak");
    AxesMob.animal(axes.bench.platform, Id.minecraft("pig"), 0.5D, -5.5D);
    Protector claim = ThrownWallTest.refusing(axes.bench.world.blockAt(0, 63, -6));
    int before = held(OAK_LOG);
    AdaptApi.protection().register(claim);
    try {
      setDown(0, -6);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(axes.bench.world.blockAt(0, 61, -6).isAir()).isTrue();
    assertThat(axes.bench.world.blockAt(0, 63, -6).isAir()).isTrue();
    int placed = 0;
    for (int y = 61; y <= 66; y++) {
      placed += axes.bench.world.blockAt(0, y, -6).type().equals(OAK_LOG) ? 1 : 0;
    }
    for (int y = 64; y <= 66; y++) {
      assertThat(axes.bench.world.blockAt(0, y, -6).type()).as("log at y " + y).isEqualTo(OAK_LOG);
    }
    assertThat(held(OAK_LOG)).isEqualTo(before - placed);
  }

  @Test
  void theShapeAndBankSurviveARestart() {
    transplant(1);
    fellTree(3, 3, "oak");

    axes.bench.restart();
    setDown(0, -6);

    assertThat(axes.bench.world.blockAt(0, 66, -6).type()).isEqualTo(OAK_LOG);
    assertThat(leavesAround(0, -6)).isEqualTo(LEAVES);
  }

  @Test
  void theTreeTurnsToThePlayersFacing() {
    transplant(1);
    plantTree(3, 3, "oak");
    axes.bench.world.set(new BlockPos(4, 64, 3), FakeBlockState.of("oak_log").with("axis", "x"));
    fell(3, 3);
    axes.bench.advance(CAPTURE_TICKS + 2);
    axes.bench.player.teleport(new Loc(axes.bench.world, 0.5D, 61D, 0.5D, 90F, 0F), null);

    setDown(0, -6);

    BlockRef branch = axes.bench.world.blockAt(0, 64, -5);
    assertThat(branch.type()).isEqualTo(OAK_LOG);
    assertThat(branch.state().properties().get("axis")).isEqualTo("z");
    assertThat(axes.bench.world.blockAt(1, 64, -6).isAir()).isTrue();
  }

  @Test
  void levelOneRemembersOnlyTheNewestTree() {
    transplant(1);
    fellTree(3, 3, "oak");
    fellTree(-6, 4, "birch");
    pickSecondAndSetDown(0, -6);
    assertThat(axes.bench.world.blockAt(0, 61, -6).type()).isEqualTo(BIRCH_LOG);
  }

  @Test
  void theTopLevelPicksTheOlderTreeOnASecondClick() {
    transplant(2);
    fellTree(3, 3, "oak");
    fellTree(-6, 4, "birch");
    pickSecondAndSetDown(0, -6);
    assertThat(axes.bench.world.blockAt(0, 61, -6).type()).isEqualTo(OAK_LOG);
  }

  @Test
  void noPlacementWithoutSneaking() {
    transplant(1);
    fellTree(3, 3, "oak");
    axes.bench.player.setSneaking(false);

    click(0, -6);
    axes.bench.advance(SETTLE_TICKS);

    assertThat(axes.bench.world.blockAt(0, 61, -6).isAir()).isTrue();
  }

  private MutationAdaptation transplant(int level) {
    MutationAdaptation ability = axes.bench.ability("axes", "architect", AbilitySlot.FIRST, level);
    axes.bench.upgrade("axes", Timberfall.class, 1);
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    axes.bench.player.inventory().addItem(new FakeItem(OAK_LOG, 64));
    axes.bench.player.inventory().addItem(new FakeItem(BIRCH_LOG, 64));
    return ability;
  }

  /** Plants a six-log tree at {@code x, z}, fells it with a sneaking Timberfall swing and waits out the leaf capture. */
  private void fellTree(int x, int z, String wood) {
    plantTree(x, z, wood);
    fell(x, z);
    axes.bench.advance(CAPTURE_TICKS + 2);
  }

  private void fell(int x, int z) {
    axes.bench.player.setSneaking(true);
    BlockRef base = axes.bench.world.blockAt(x, 61, z);
    axes.bench.breakBlock(base);
    axes.bench.world.set(x, 61, z, "air");
    axes.bench.advance(4);
  }

  private void plantTree(int x, int z, String wood) {
    for (int y = 61; y <= 66; y++) {
      axes.bench.world.set(x, y, z, wood + "_log");
    }
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        axes.bench.world.set(x + dx, 67, z + dz, wood + "_leaves");
        if (dx != 0 || dz != 0) {
          axes.bench.world.set(x + dx, 66, z + dz, wood + "_leaves");
        }
      }
    }
  }

  private void setDown(int x, int z) {
    axes.bench.player.setSneaking(true);
    click(x, z);
    axes.bench.advance(SETTLE_TICKS);
  }

  private void pickSecondAndSetDown(int x, int z) {
    axes.bench.player.setSneaking(true);
    click(x, z);
    axes.bench.advance(10);
    click(x, z);
    axes.bench.advance(SETTLE_TICKS);
  }

  /** Right-clicks the top of the floor block under {@code x, z} with the held axe. */
  private void click(int x, int z) {
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        axes.bench.player.inventory().mainHand(), axes.bench.world.blockAt(x, 60, z), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
  }

  /** Leaves of any kind in the two crown layers over {@code x, z}. */
  private int leavesAround(int x, int z) {
    int count = 0;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        for (int y = 66; y <= 67; y++) {
          count += axes.bench.world.blockAt(x + dx, y, z + dz).type().path().endsWith("_leaves") ? 1 : 0;
        }
      }
    }
    return count;
  }

  /** Items of {@code type} in the player's inventory only. */
  private int held(Id type) {
    int count = 0;
    for (ItemRef item : axes.bench.player.inventory().contents()) {
      if (item != null && !item.isEmpty() && item.type().equals(type)) {
        count += item.amount();
      }
    }
    return count;
  }
}
