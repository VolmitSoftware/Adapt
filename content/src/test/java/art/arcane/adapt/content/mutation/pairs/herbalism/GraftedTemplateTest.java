package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismArchitectBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, first ability: a Mason's Template stamp grows the living blocks you lack. */
class GraftedTemplateTest {
  @TempDir
  Path data;

  private HerbalismArchitectBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismArchitectBench(data);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void aStampGrowsSixLogsForOneSaplingAndTwoBoneMeal() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    MasonsTemplate.Data copy = column("oak_log", 6);
    pair.give(9, "oak_sapling", 1);
    pair.give(10, "bone_meal", 2);

    List<BlockRef> grown;
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      grown = stamp(copy, 10);
      assertThat(cues.sent(GraftedTemplate.CUE)).isTrue();
    }

    assertThat(pair.bench.placed(Id.minecraft("oak_log"), grown)).isEqualTo(6);
    assertThat(pair.count("oak_sapling") + pair.count("bone_meal") + pair.count("oak_log")).isZero();
  }

  @Test
  void theSeventhLogNeedsASecondSaplingAndTheThirdBoneMealGroup() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    MasonsTemplate.Data copy = column("oak_log", 7);
    pair.give(9, "oak_sapling", 1);
    pair.give(10, "bone_meal", 3);

    List<BlockRef> grown = stamp(copy, 10);

    assertThat(pair.bench.placed(Id.minecraft("oak_log"), grown)).isEqualTo(6);
    assertThat(grown.get(6).isAir()).isTrue();
    assertThat(pair.count("bone_meal")).isOne();
  }

  @Test
  void grownLeavesArePersistentSoTheyNeverDecay() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    for (int y = 0; y < 3; y++) {
      pair.set(0, Y + y, 0, "oak_leaves", Map.of("persistent", "false"));
    }
    MasonsTemplate.Data copy = copy(0, 0, 2);
    pair.give(10, "bone_meal", 1);

    List<BlockRef> grown = stamp(copy, 10);

    assertThat(pair.bench.placed(Id.minecraft("oak_leaves"), grown)).isEqualTo(3);
    for (BlockRef leaf : grown) {
      assertThat(leaf.state().property("persistent")).isEqualTo("true");
    }
    assertThat(pair.count("bone_meal")).isZero();
  }

  @Test
  void flowersBoneMealCannotMakeAreNeverGrown() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    pair.set(0, Y, 0, "wither_rose");
    pair.set(0, Y + 1, 0, "torchflower");
    MasonsTemplate.Data copy = copy(0, 0, 1);
    pair.give(10, "bone_meal", 4);

    List<BlockRef> grown = stamp(copy, 10);

    assertThat(grown).allMatch(BlockRef::isAir);
    assertThat(pair.count("bone_meal")).isEqualTo(4);
  }

  @Test
  void aHigherLevelGrowsMoreFlowersPerBoneMeal() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    MasonsTemplate.Data copy = column("dandelion", 6);
    pair.give(10, "bone_meal", 1);
    assertThat(pair.bench.placed(Id.minecraft("dandelion"), stamp(copy, 10))).isEqualTo(4);

    pair.learn(AbilitySlot.FIRST, 2, GraftedTemplate.class);
    pair.give(10, "bone_meal", 1);
    assertThat(pair.bench.placed(Id.minecraft("dandelion"), stamp(copy, 20))).isEqualTo(6);
  }

  @Test
  void theGrownCapLimitsEachStampAndRisesWithLevel() {
    GraftedTemplate grafted = pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    grafted.getConfig().grownCapByLevel = new int[]{2, 3, 4};
    MasonsTemplate.Data copy = column("oak_leaves", 5);
    pair.give(10, "bone_meal", 4);
    assertThat(pair.bench.placed(Id.minecraft("oak_leaves"), stamp(copy, 10))).isEqualTo(2);

    pair.learn(AbilitySlot.FIRST, 2, GraftedTemplate.class);
    assertThat(pair.bench.placed(Id.minecraft("oak_leaves"), stamp(copy, 20))).isEqualTo(3);
  }

  @Test
  void undoReturnsTheSaplingAndBoneMealButNeverTheLogs() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    MasonsTemplate.Data copy = column("oak_log", 6);
    pair.give(9, "oak_sapling", 1);
    pair.give(10, "bone_meal", 2);
    List<BlockRef> grown = stamp(copy, 10);

    assertThat(pair.wrecking.undo(pair.bench.player, Set.of(Skyhook.ID, WreckingHand.ID))).isTrue();
    pair.bench.advance(20);

    assertThat(grown).allMatch(BlockRef::isAir);
    assertThat(pair.count("oak_sapling")).isOne();
    assertThat(pair.count("bone_meal")).isEqualTo(2);
    assertThat(pair.count("oak_log")).isZero();
  }

  @Test
  void eachGroupIsCarriedByTheBlockThatCompletesItSoTheEraserReturnsOnlyWhatWasUsed() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    MasonsTemplate.Data copy = column("oak_log", 6);
    pair.give(9, "oak_sapling", 1);
    pair.give(10, "bone_meal", 2);
    List<BlockRef> grown = stamp(copy, 10);

    assertThat(types(GrownLedger.build(grown.get(0)).paid())).isEmpty();
    assertThat(types(GrownLedger.build(grown.get(2)).paid())).containsExactly("bone_meal");
    assertThat(types(GrownLedger.build(grown.get(5)).paid())).containsExactlyInAnyOrder("oak_sapling", "bone_meal");
  }

  @Test
  void aClaimStopsTheStampWhereItLiesAndChargesNothingThere() {
    pair.learn(AbilitySlot.FIRST, 1, GraftedTemplate.class);
    for (int x = 0; x < 4; x++) {
      pair.set(x, Y, 0, "oak_leaves");
    }
    MasonsTemplate.Data copy = copyBox(0, 3, 0, 0);
    pair.give(10, "bone_meal", 2);
    HerbalismArchitectBench.ClaimEastOf claim = new HerbalismArchitectBench.ClaimEastOf(12D);
    AdaptApi.protection().register(claim);
    List<BlockRef> grown;
    try {
      grown = stamp(copy, 10);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(pair.bench.placed(Id.minecraft("oak_leaves"), grown.subList(0, 2))).isEqualTo(2);
    assertThat(grown.subList(2, 4)).allMatch(BlockRef::isAir);
    assertThat(pair.count("bone_meal")).isOne();
  }

  @Test
  void withoutTheAbilityAStampGrowsNothing() {
    MasonsTemplate.Data copy = column("oak_log", 3);
    pair.give(9, "oak_sapling", 1);
    pair.give(10, "bone_meal", 2);

    assertThat(stamp(copy, 10)).allMatch(BlockRef::isAir);
    assertThat(pair.count("oak_sapling")).isOne();
    assertThat(pair.count("bone_meal")).isEqualTo(2);
  }

  /** A copy of a column of {@code height} blocks of {@code type} at the origin. */
  private MasonsTemplate.Data column(String type, int height) {
    for (int y = 0; y < height; y++) {
      pair.set(0, Y + y, 0, type);
    }
    return copy(0, 0, height - 1);
  }

  private MasonsTemplate.Data copy(int x, int fromY, int toY) {
    MasonsTemplate.Data copy = new MasonsTemplate.Data();
    copy.pattern = ArchitectPattern.copy(pair.bench.world, x, Y + fromY, 0, x, Y + toY, 0);
    return copy;
  }

  private MasonsTemplate.Data copyBox(int fromX, int toX, int fromY, int toY) {
    MasonsTemplate.Data copy = new MasonsTemplate.Data();
    copy.pattern = ArchitectPattern.copy(pair.bench.world, fromX, Y + fromY, 0, toX, Y + toY, 0);
    return copy;
  }

  /** Stamps {@code copy} with its bottom corner at x {@code x}, as two right-clicks do, and lets the batches run. */
  private List<BlockRef> stamp(MasonsTemplate.Data copy, int x) {
    BlockRef clicked = pair.at(x, Y - 1, 10);
    ItemRef template = MasonsTemplate.find().create(new MasonsTemplate.Data());
    ToolUse use = new ToolUse(pair.bench.player, template, 1, InteractAction.RIGHT_CLICK_BLOCK, clicked, BlockFace.UP, null);
    pair.skyhook.use(use, copy);
    pair.skyhook.use(use, copy);
    pair.bench.advance(40);
    List<BlockRef> cells = new ArrayList<>();
    for (int dy = 0; dy < copy.pattern.height(); dy++) {
      for (int dx = 0; dx < copy.pattern.width(); dx++) {
        cells.add(pair.at(x + dx, Y + dy, 10));
      }
    }
    return cells;
  }

  private static List<String> types(List<ItemRef> items) {
    List<String> types = new ArrayList<>();
    for (ItemRef item : items) {
      for (int index = 0; index < item.amount(); index++) {
        types.add(item.type().path());
      }
    }
    return types;
  }
}
