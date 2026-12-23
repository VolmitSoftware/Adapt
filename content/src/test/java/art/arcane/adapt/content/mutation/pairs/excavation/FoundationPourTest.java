package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Excavation leading Architect, first ability: Grading Stakes with a block in the off hand pour what they stake. */
class FoundationPourTest {
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillArchitect.class));
    for (int x = 0; x <= 11; x++) {
      for (int z = 0; z <= 11; z++) {
        for (int y = 56; y <= 60; y++) {
          bench.world.set(x, y, z, "dirt");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private FoundationPour learn(int level) {
    Ground.setUp(bench, "architect", AbilitySlot.FIRST, level, Map.of());
    bench.upgrade("excavation", Landshaper.class, 1);
    bench.upgrade("architect", MasterBuilder.class, 1);
    Stakes.hold(bench);
    bench.player.inventory().setOffHand(new FakeItem(COBBLE, 64));
    return bench.handler("excavation", "architect", AbilitySlot.FIRST, FoundationPour.class);
  }

  /** Plants the first stake at (0, 60, 0) and the second at (3, 60, 3): a 4 by 4 square. */
  private void stake() {
    Stakes.click(bench, bench.world.blockAt(0, 60, 0), BlockFace.UP);
    Stakes.click(bench, bench.world.blockAt(3, 60, 3), BlockFace.UP);
    bench.advance(30);
  }

  private List<BlockRef> square(int y) {
    List<BlockRef> blocks = new ArrayList<>();
    for (int x = 0; x <= 3; x++) {
      for (int z = 0; z <= 3; z++) {
        blocks.add(bench.world.blockAt(x, y, z));
      }
    }
    return blocks;
  }

  private void guide() {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    ChalkWandItem.writePlan(wand, new Plan(bench.world.uid(), List.of(new Point(2, 60, 8), new Point(9, 60, 8)), Plane.XZ));
    bench.player.inventory().setItem(3, wand);
  }

  private List<BlockRef> line(int y) {
    List<BlockRef> blocks = new ArrayList<>();
    for (int x = 2; x <= 9; x++) {
      blocks.add(bench.world.blockAt(x, y, 8));
    }
    return blocks;
  }

  @Test
  void theSecondStakeWithAnOffHandBlockPoursTheSquareInsteadOfGrading() {
    learn(1);
    bench.world.set(1, 61, 1, "dirt");

    stake();

    assertThat(bench.placed(COBBLE, square(60))).isEqualTo(16);
    assertThat(bench.placed(COBBLE, square(59))).isEqualTo(16);
    assertThat(bench.placed(COBBLE, square(58))).isZero();
    assertThat(bench.world.blockAt(1, 61, 1).type()).isEqualTo(DIRT);
    assertThat(bench.count(COBBLE)).isEqualTo(32);
    assertThat(bench.count(DIRT)).isEqualTo(32);
  }

  @Test
  void aStakeClickDoesNotAlsoSetTheOffHandBlock() {
    learn(1);

    assertThat(offHandClick().useItem()).isEqualTo(UseResult.DENY);

    bench.player.inventory().setHeldSlot(1);
    assertThat(offHandClick().useItem()).isEqualTo(UseResult.DEFAULT);
  }

  private PlayerInteractEvent offHandClick() {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.OFF_HAND,
        bench.player.inventory().offHand(), bench.world.blockAt(3, 60, 3), BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  @Test
  void theSecondStakeWithAnEmptyOffHandGradesAsBefore() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.empty());
    bench.world.set(1, 61, 1, "dirt");

    stake();
    bench.advance(100);

    assertThat(bench.world.blockAt(1, 61, 1).isAir()).isTrue();
    assertThat(bench.placed(COBBLE, square(60))).isZero();
  }

  @Test
  void aSneakRightClickWithAFinishedChalkGuidePoursAlongIt() {
    learn(1);
    guide();

    bench.player.setSneaking(true);
    Stakes.air(bench);
    bench.advance(20);

    assertThat(bench.placed(COBBLE, line(60))).isEqualTo(8);
    assertThat(bench.placed(COBBLE, line(59))).isEqualTo(8);
    assertThat(bench.count(COBBLE)).isEqualTo(48);
  }

  @Test
  void aPourSitsFlushAtTheFirstStakesLevelOnUnevenGround() {
    learn(2);
    bench.world.set(2, 60, 2, "air").set(2, 59, 2, "air");
    bench.world.set(1, 60, 1, "air");

    stake();

    assertThat(bench.placed(COBBLE, square(60))).isEqualTo(16);
    assertThat(bench.world.blockAt(2, 59, 2).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(2, 58, 2).type()).isEqualTo(COBBLE);
  }

  @Test
  void stoneIsKeptAndThePourSitsOnIt() {
    learn(2);
    bench.world.set(1, 59, 1, "stone");

    stake();

    assertThat(bench.world.blockAt(1, 60, 1).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(1, 59, 1).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(1, 58, 1).type()).isEqualTo(DIRT);
  }

  @Test
  void aPourPaysFromTheInventoryThenFromSupplyLineSources() {
    learn(1);
    bench.player.inventory().setOffHand(new FakeItem(COBBLE, 10));
    Id source = Id.adapt("test/supply");
    int[] left = {40};
    ArchitectSupplyPayment.addSource(source, (art.arcane.adapt.platform.entity.PlayerRef who, ItemRef unit) -> new BuildPayment() {
      @Override
      public ItemRef take(ItemRef wanted) {
        if (left[0] <= 0) {
          return null;
        }
        left[0]--;
        return wanted.copyWithAmount(1);
      }

      @Override
      public void giveBack(ItemRef taken) {
        left[0]++;
      }
    });
    try {
      stake();
    } finally {
      ArchitectSupplyPayment.removeSource(source);
    }

    assertThat(bench.placed(COBBLE, square(60)) + bench.placed(COBBLE, square(59))).isEqualTo(32);
    assertThat(left[0]).isEqualTo(18);
  }

  @Test
  void aLeftClickWithTheStakesIsLeftAlone() {
    learn(1);
    PlayerInteractEvent click = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), bench.world.blockAt(2, 60, 2), BlockFace.UP, null,
        UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(20);

    assertThat(click.isCancelled()).isFalse();
    assertThat(bench.placed(COBBLE, square(60))).isZero();
  }

  @Test
  void aLevelPoursDeeperAndFartherThanTheOneBefore() {
    FoundationPour pour = learn(3);

    stake();

    assertThat(pour.depth(1)).isEqualTo(2);
    assertThat(pour.depth(3)).isEqualTo(4);
    assertThat(pour.blocks(3)).isEqualTo(1536);
    assertThat(bench.placed(COBBLE, square(57))).isEqualTo(16);
    assertThat(bench.placed(COBBLE, square(56))).isZero();
  }

  @Test
  void aPourStopsAtTheLevelsBlockCap() {
    FoundationPour pour = learn(1);
    pour.getConfig().maxBlocksByLevel = new int[]{20, 20, 20};

    stake();

    int poured = bench.placed(COBBLE, square(60)) + bench.placed(COBBLE, square(59));
    assertThat(poured).isLessThanOrEqualTo(20).isPositive();
  }

  @Test
  void placedGroundIsNeverDug() {
    learn(1);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      stake();
    }

    assertThat(bench.placed(DIRT, square(60))).isEqualTo(16);
    assertThat(bench.count(COBBLE)).isEqualTo(64);
  }

  @Test
  void aPourWithoutALearnedAbilityGradesAsBefore() {
    bench.kit.mutate("excavation", "architect");
    bench.upgrade("excavation", Landshaper.class, 1);
    Stakes.hold(bench);
    bench.player.inventory().setOffHand(new FakeItem(COBBLE, 64));

    stake();

    assertThat(bench.placed(COBBLE, square(60))).isZero();
  }

  @Test
  void theAbilityNamesLandshaperAndChalkLineAsWhatItNeeds() {
    FoundationPour pour = learn(1);

    assertThat(pour.getRequired()).containsExactly(Landshaper.ID, ArchitectChalkLine.ID);
  }
}
