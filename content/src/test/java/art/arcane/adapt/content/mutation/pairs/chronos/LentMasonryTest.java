package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Architect, second ability: Lent Masonry lays wand and chalk blocks lent from the future. */
class LentMasonryTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id BRICKS = Id.minecraft("bricks");
  /** Time Lord's aura keeps filling the off hand bottle a little while the bench runs. */
  private static final double CHARGE = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillArchitect.class));
    bench.platform.items().hardness("stone", 1.5F, 6F).hardness("bricks", 2F, 6F).hardness("sand", 0.5F, 0.5F)
        .hardness("gravel", 0.6F, 0.6F).hardness("grass_block", 0.6F, 0.6F).hardness("obsidian", 50F, 1200F)
        .hardness("bedrock", -1F, 3_600_000F).hardness("barrier", -1F, 3_600_000F).occluding("sand")
        .occluding("gravel").occluding("grass_block").occluding("obsidian").occluding("bedrock").occluding("barrier");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void wandFaceLaysLentCopiesForStoredTime() {
    learn(1);
    bottle(60D);

    List<BlockRef> lent = wandFace(STONE);

    assertThat(bench.placed(STONE, lent)).isEqualTo(8);
    for (BlockRef cell : lent) {
      assertThat(TemporaryBlocks.isHeld(cell)).isTrue();
    }
    assertThat(stored()).isCloseTo(56D, within(CHARGE));
    assertThat(bench.count(STONE)).isEqualTo(9);
  }

  @Test
  void aHigherLevelLendsForLessStoredTime() {
    learn(3);
    bottle(60D);

    wandFace(STONE);

    assertThat(stored()).isCloseTo(58D, within(CHARGE));
  }

  @Test
  void aBottleWithTooLittleTimeLendsWhatItCovers() {
    learn(1);
    bottle(1.5D);

    List<BlockRef> face = wandFace(STONE);

    assertThat(face.stream().filter(TemporaryBlocks::isHeld)).hasSize(3);
    assertThat(stored()).isCloseTo(0D, within(CHARGE));
  }

  @Test
  void withoutABottleInTheOffHandTheWandLendsNothing() {
    learn(3);

    List<BlockRef> lent = wandFace(STONE);

    for (BlockRef cell : lent) {
      assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
    }
  }

  @Test
  void chalkFillUsesTheLeftmostEligibleHotbarBlock() {
    learn(1);
    bottle(60D);
    chalkGuide();
    bench.player.inventory().setItem(1, new FakeItem(Id.minecraft("sand"), 16));
    bench.player.inventory().setItem(2, new FakeItem(BRICKS, 16));
    bench.player.inventory().setItem(3, new FakeItem(STONE, 16));

    PlayerInteractEvent fill = fill();

    assertThat(fill.isCancelled()).isTrue();
    List<BlockRef> line = guideCells();
    assertThat(bench.placed(BRICKS, line)).isEqualTo(5);
    for (BlockRef cell : line) {
      if (!cell.isAir()) {
        assertThat(TemporaryBlocks.isHeld(cell)).isTrue();
      }
    }
    assertThat(bench.count(BRICKS)).isEqualTo(16);
    assertThat(stored()).isCloseTo(57.5D, within(CHARGE));
  }

  @Test
  void bedrockObsidianAndBarriersAreRefused() {
    LentMasonry lent = learn(3);

    assertThat(lent.eligible(FakeBlockState.of("bedrock"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("obsidian"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("barrier"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("stone"))).isTrue();
  }

  @Test
  void sandGravelGrassAndCaneAreRefused() {
    LentMasonry lent = learn(3);

    assertThat(lent.eligible(FakeBlockState.of("sand"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("gravel"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("grass_block"))).isFalse();
    assertThat(lent.eligible(FakeBlockState.of("sugar_cane"))).isFalse();
  }

  @Test
  void obsidianOnTheWandFaceLaysNothing() {
    learn(3);
    bottle(60D);

    List<BlockRef> lent = wandFace(Id.minecraft("obsidian"));

    for (BlockRef cell : lent) {
      assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
    }
    assertThat(stored()).isCloseTo(60D, within(CHARGE));
  }

  @Test
  void aBlockYouDoNotCarryIsRefused() {
    learn(3);
    bottle(60D);
    floor(STONE);
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(BRICKS, 9));
    BlockRef placed = bench.world.set(4, Y + 1, 2, "bricks").blockAt(4, Y + 1, 2);
    bench.adapt.post(new BlockPlaceEvent(bench.player, placed, FakeBlockState.of("air"), bench.world.blockAt(4, Y, 2),
        bench.player.inventory().mainHand(), Hand.MAIN_HAND));
    bench.advance(3);

    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(3, Y + 1, 2))).isFalse();

    chalkGuide();
    for (int slot = 1; slot < 9; slot++) {
      bench.player.inventory().clear(slot);
    }
    bench.player.inventory().setItem(20, new FakeItem(STONE, 9));
    fill();

    for (BlockRef cell : guideCells()) {
      assertThat(TemporaryBlocks.isHeld(cell)).isFalse();
    }
    assertThat(stored()).isCloseTo(60D, within(CHARGE));
  }

  @Test
  void lentBlocksBreakInOneHitAndDropNothing() {
    learn(1);
    bottle(60D);
    BlockRef cell = wandFace(STONE).getFirst();
    bench.player.setSneaking(false);

    BlockDamageEvent hit = bench.adapt.post(new BlockDamageEvent(bench.player, cell, FakeItem.empty(), false));
    BlockBreakEvent broken = bench.breakBlock(cell);

    assertThat(hit.instaBreak()).isTrue();
    assertThat(broken.dropItems()).isFalse();
  }

  @Test
  void lentBlocksFoldAwayWhenTheirTimeIsUp() {
    learn(1);
    bottle(60D);
    List<BlockRef> lent = wandFace(STONE);

    bench.advance(2 * 60 * 20 + 40);

    assertThat(bench.placed(STONE, lent)).isZero();
  }

  @Test
  void noLentBlockWithinFourBlocksOfAnotherPlayer() {
    learn(1);
    bottle(60D);
    bench.platform.player("Neighbour", 8.5D, Y + 1D, 2.5D);

    wandFace(STONE);

    for (int z = 1; z <= 3; z++) {
      assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(5, Y + 1, z))).isFalse();
    }
    assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(3, Y + 1, 2))).isTrue();
  }

  @Test
  void journalClearsLentBlocksAfterACrash() {
    learn(1);
    bottle(60D);
    List<BlockRef> lent = new ArrayList<>();
    for (BlockRef cell : wandFace(STONE)) {
      if (TemporaryBlocks.isHeld(cell)) {
        lent.add(cell);
      }
    }
    assertThat(lent).hasSize(8);
    DataKey<int[]> journal = DataKey.adapt(LentMasonry.JOURNAL, DataCodecs.INT_ARRAY);
    DataKey<List<String>> states = DataKey.adapt(LentMasonry.JOURNAL + "_states", DataCodecs.STRING_LIST);
    DataHolder chunk = bench.world.chunkData(0, 0);
    int[] journaled = chunk.get(journal);
    List<String> originals = chunk.get(states);
    assertThat(journaled).isNotNull();

    bench.restart();
    for (BlockRef cell : lent) {
      bench.world.set(cell.pos(), FakeBlockState.of("stone"));
    }
    chunk = bench.world.chunkData(0, 0);
    chunk.set(journal, journaled);
    if (originals != null) {
      chunk.set(states, originals);
    }
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(bench.placed(STONE, lent)).isZero();
  }

  private LentMasonry learn(int level) {
    bench.ability("chronos", "architect", AbilitySlot.SECOND, level);
    bench.upgrade("chronos", TimeLord.class, 1);
    bench.upgrade("architect", MasterBuilder.class, 1);
    return bench.handler("chronos", "architect", AbilitySlot.SECOND, LentMasonry.class);
  }

  private void bottle(double seconds) {
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(seconds));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand());
  }

  private void floor(Id type) {
    for (int x = 3; x <= 5; x++) {
      for (int z = 1; z <= 3; z++) {
        bench.world.set(new BlockPos(x, Y, z), FakeBlockState.of(type.path()));
      }
    }
  }

  /** Places the middle block of a 3x3 face with the wand held, as the server reports it; returns the face's other cells. */
  private List<BlockRef> wandFace(Id type) {
    floor(type);
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(type, 9));
    BlockRef placed = bench.world.set(4, Y + 1, 2, type.path()).blockAt(4, Y + 1, 2);
    bench.adapt.post(new BlockPlaceEvent(bench.player, placed, FakeBlockState.of("air"), bench.world.blockAt(4, Y, 2),
        bench.player.inventory().mainHand(), Hand.MAIN_HAND));
    bench.advance(3);
    List<BlockRef> cells = new ArrayList<>();
    for (int x = 3; x <= 5; x++) {
      for (int z = 1; z <= 3; z++) {
        if (x != 4 || z != 2) {
          cells.add(bench.world.blockAt(x, Y + 1, z));
        }
      }
    }
    return cells;
  }

  private void chalkGuide() {
    bench.player.holding(ChalkWandItem.create(ChalkWandItem.Mode.LINE));
    ArchitectChalkLine chalk = (ArchitectChalkLine) bench.registry.getAdaptation(ArchitectChalkLine.ID);
    assertThat(chalk.setGuide(bench.player, ChalkWandItem.Mode.LINE, List.of(new BlockPos(0, Y, 4),
        new BlockPos(4, Y, 4)))).isTrue();
  }

  private List<BlockRef> guideCells() {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = 0; x <= 4; x++) {
      cells.add(bench.world.blockAt(x, Y, 4));
    }
    return cells;
  }

  private PlayerInteractEvent fill() {
    bench.player.setSneaking(true);
    PlayerInteractEvent event = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance(3);
    return event;
  }
}
