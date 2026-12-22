package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismArchitectBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, second ability: living palettes for Wrecking Hand's replace brush. */
class OvergrowthTest {
  private static final Id GRASS = Id.minecraft("grass_block");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private HerbalismArchitectBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismArchitectBench(data);
    MasonsTemplate.Data brush = new MasonsTemplate.Data();
    brush.replace = true;
    pair.bench.player.inventory().setItem(1, MasonsTemplate.find().create(brush));
    pair.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void sneakingBoneMealIntoTheAirStepsThroughThePalettes() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    pair.bench.player.holding(new FakeItem(Id.minecraft("bone_meal"), 1));

    rightClickAir();
    assertThat(WreckingHand.chosenPalette(pair.bench.player).id()).isEqualTo(Overgrowth.PALETTES.get(0));
    for (int step = 1; step < Overgrowth.PALETTES.size(); step++) {
      rightClickAir();
    }
    assertThat(WreckingHand.chosenPalette(pair.bench.player).id()).isEqualTo(Overgrowth.PALETTES.get(3));
    rightClickAir();
    assertThat(WreckingHand.chosenPalette(pair.bench.player)).isNull();
  }

  @Test
  void meadowGreensDirtTopsForOneBoneMealPerFourBlocks() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    List<BlockRef> build = row("dirt", 8, 0);
    pair.give(10, "bone_meal", 5);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      paint(0, build);
      assertThat(cues.sent(Overgrowth.CUE)).isTrue();
    }

    assertThat(pair.bench.placed(GRASS, build)).isEqualTo(8);
    assertThat(pair.count("bone_meal")).isEqualTo(3);
  }

  @Test
  void aHigherLevelChangesMoreBlocksPerBoneMeal() {
    pair.learn(AbilitySlot.SECOND, 3, Overgrowth.class);
    List<BlockRef> build = row("dirt", 8, 0);
    pair.give(10, "bone_meal", 5);

    paint(0, build);

    assertThat(pair.bench.placed(GRASS, build)).isEqualTo(8);
    assertThat(pair.count("bone_meal")).isEqualTo(4);
  }

  @Test
  void eachPaletteChangesOnlyItsOwnBlocks() {
    Overgrowth overgrowth = pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    overgrowth.getConfig().ruinDensityByLevel = new double[]{1D, 1D, 1D};
    overgrowth.getConfig().mossBlockShare = 1D;
    overgrowth.getConfig().vineDensity = 1D;
    overgrowth.getConfig().sprigShare = 0D;
    overgrowth.getConfig().overgrownTopDensity = 0D;
    pair.give(10, "bone_meal", 64);

    List<BlockRef> ruin = mixed("stone_bricks", "oak_planks", 0);
    paint(3, ruin);
    assertThat(ruin.get(0).type().path()).isIn("mossy_stone_bricks", "cracked_stone_bricks");
    assertThat(ruin.get(1).type().path()).isEqualTo("oak_planks");

    List<BlockRef> moss = mixed("stone", "dirt", 4);
    paint(1, moss);
    assertThat(moss.get(0).type().path()).isEqualTo("moss_block");
    assertThat(moss.get(1).type()).isEqualTo(DIRT);

    List<BlockRef> meadow = mixed("dirt", "stone", 8);
    paint(0, meadow);
    assertThat(meadow.get(0).type()).isEqualTo(GRASS);
    assertThat(meadow.get(1).type().path()).isEqualTo("stone");

    BlockRef wall = pair.set(12, Y + 2, 12, "stone_bricks");
    pair.set(12, Y + 1, 12, "stone_bricks");
    paint(2, List.of(wall, pair.at(12, Y + 1, 12)));
    int vines = 0;
    for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
      vines += wall.relative(face).type().path().equals("vine") ? 1 : 0;
    }
    assertThat(vines).isOne();
    assertThat(wall.type().path()).isEqualTo("stone_bricks");
  }

  @Test
  void undoPutsTheDirtBackAndReturnsTheBoneMeal() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    List<BlockRef> build = row("dirt", 8, 0);
    pair.give(10, "bone_meal", 2);
    paint(0, build);
    assertThat(pair.count("bone_meal")).isZero();

    assertThat(pair.wrecking.undo(pair.bench.player, Set.of(WreckingHand.ID))).isTrue();
    pair.bench.advance(10);

    assertThat(pair.bench.placed(DIRT, build)).isEqualTo(8);
    assertThat(pair.count("bone_meal")).isEqualTo(2);
  }

  @Test
  void aWeatheredBlockIsRecordedSoTheEraserReturnsWhatItWasNeverTheWeatheredBlock() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    List<BlockRef> build = row("dirt", 4, 0);
    pair.give(10, "bone_meal", 1);

    paint(0, build);

    GrownLedger.Build record = GrownLedger.build(build.getFirst());
    assertThat(record).isNotNull();
    assertThat(record.paid()).extracting(ItemRef::type).containsExactly(DIRT);
  }

  @Test
  void claimedBlocksAreSkippedAndNotCharged() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    List<BlockRef> build = row("dirt", 8, 0);
    pair.give(10, "bone_meal", 5);
    HerbalismArchitectBench.ClaimEastOf claim = new HerbalismArchitectBench.ClaimEastOf(4D);
    AdaptApi.protection().register(claim);
    try {
      paint(0, build);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(pair.bench.placed(GRASS, build.subList(0, 4))).isEqualTo(4);
    assertThat(pair.bench.placed(DIRT, build.subList(4, 8))).isEqualTo(4);
    assertThat(pair.count("bone_meal")).isEqualTo(4);
  }

  @Test
  void aStrokeChangesNoMoreThanWreckingHandsBudgetEachTick() {
    pair.learn(AbilitySlot.SECOND, 3, Overgrowth.class);
    List<BlockRef> build = row("dirt", 24, 0);
    pair.give(10, "bone_meal", 10);
    WreckingHand.choosePalette(pair.bench.player, Overgrowth.PALETTES.get(0));

    leftClick(build.getFirst());
    pair.bench.advance(1);
    int first = pair.bench.placed(GRASS, build);
    pair.bench.advance(10);

    assertThat(first).isPositive().isLessThanOrEqualTo(8);
    assertThat(pair.bench.placed(GRASS, build)).isEqualTo(24);
  }

  @Test
  void tooLittleBoneMealChangesNothing() {
    pair.learn(AbilitySlot.SECOND, 1, Overgrowth.class);
    List<BlockRef> build = row("dirt", 8, 0);
    pair.give(10, "bone_meal", 1);

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      paint(0, build);
      assertThat(cues.sent(Overgrowth.CUE)).isFalse();
    }

    assertThat(pair.bench.placed(DIRT, build)).isEqualTo(8);
    assertThat(pair.count("bone_meal")).isOne();
  }

  /** A row of {@code length} blocks along x at z {@code z}, open above, known to Wrecking Hand as the player's build. */
  private List<BlockRef> row(String type, int length, int z) {
    List<BlockRef> build = new ArrayList<>(length);
    for (int x = 0; x < length; x++) {
      build.add(pair.set(x, Y, z, type));
    }
    WreckingHand.site(pair.bench.player, build);
    return build;
  }

  private List<BlockRef> mixed(String first, String second, int z) {
    List<BlockRef> build = List.of(pair.set(0, Y, z, first), pair.set(1, Y, z, second));
    WreckingHand.site(pair.bench.player, build);
    return build;
  }

  private void paint(int palette, List<BlockRef> build) {
    WreckingHand.site(pair.bench.player, build);
    WreckingHand.choosePalette(pair.bench.player, Overgrowth.PALETTES.get(palette));
    leftClick(build.getFirst());
    pair.bench.advance(40);
  }

  private void leftClick(BlockRef block) {
    pair.bench.player.holding(FakeItem.empty());
    pair.bench.adapt.post(new PlayerInteractEvent(pair.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        FakeItem.empty(), block, BlockFace.UP, Vec3.ZERO, null, null));
  }

  private void rightClickAir() {
    pair.bench.adapt.post(new PlayerInteractEvent(pair.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        pair.bench.player.inventory().mainHand(), null, null, Vec3.ZERO, null, null));
  }
}
