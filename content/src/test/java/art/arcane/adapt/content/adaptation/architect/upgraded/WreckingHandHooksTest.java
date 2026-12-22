package art.arcane.adapt.content.adaptation.architect.upgraded;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockChange;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Wrecking Hand's undo history hooks, its palettes, and Skyhook's grown stamps, for a mutated player. */
class WreckingHandHooksTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillCrafting.class));
    bench.kit.mutate("architect", "crafting");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void recordUndoPutsTheOriginalBackWhereTheFillStillStands() {
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    BlockRef kept = bench.world.blockAt(3, Y, 3);
    BlockRef changed = bench.world.blockAt(4, Y, 3);
    bench.world.set(new BlockPos(3, Y, 3), FakeBlockState.of("basalt"));
    bench.world.set(new BlockPos(4, Y, 3), FakeBlockState.of("basalt"));
    hand.recordUndo(bench.player, List.of(new BlockChange(kept, FakeBlockState.of("lava")),
        new BlockChange(changed, FakeBlockState.of("lava"))), MasterBuilder.ID);
    bench.world.set(new BlockPos(4, Y, 3), FakeBlockState.of("stone"));

    assertThat(hand.undo(bench.player, Set.of(MasterBuilder.ID))).isTrue();
    bench.advance(5);

    assertThat(kept.type()).isEqualTo(Id.minecraft("lava"));
    assertThat(changed.type()).isEqualTo(STONE);
    assertThat(hand.journaled(bench.player)).isZero();
  }

  @Test
  void recordedErasuresComeBackFromTheInventoryAndAMissingItemLeavesAir() {
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    BlockRef first = bench.world.blockAt(3, Y, 5);
    BlockRef second = bench.world.blockAt(4, Y, 5);
    Map<BlockRef, BlockStateRef> erased = new LinkedHashMap<>();
    erased.put(first, FakeBlockState.of("stone"));
    erased.put(second, FakeBlockState.of("stone"));
    bench.player.inventory().setItem(9, new FakeItem(STONE, 1));

    assertThat(WreckingHand.record(bench.player, Id.adapt("test/erase"), Map.of())).isFalse();
    assertThat(WreckingHand.record(bench.player, Id.adapt("test/erase"), erased)).isTrue();
    assertThat(hand.undo(bench.player, Set.of(MasterBuilder.ID))).isTrue();
    bench.advance(5);
    assertThat(first.isAir() && second.isAir()).isTrue();
    assertThat(hand.undo(bench.player, Set.of(Id.adapt("test/erase")))).isTrue();
    bench.advance(5);

    assertThat(bench.placed(STONE, List.of(first, second))).isEqualTo(1);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aChosenPaletteTransformsTheBuildForBoneMealAndUndoReturnsBoth() {
    WreckingHand hand = bench.upgrade("architect", WreckingHand.class, 1);
    Id mossy = Id.minecraft("mossy_cobblestone");
    Id boneMeal = Id.minecraft("bone_meal");
    WreckingHand.PaletteHook moss = new WreckingHand.PaletteHook() {
      @Override
      public Id id() {
        return Id.adapt("test/moss");
      }

      @Override
      public @Nullable BlockChange transform(PlayerRef player, BlockRef block, long noiseSeed) {
        return block.type().equals(STONE) ? new BlockChange(block, FakeBlockState.of("mossy_cobblestone")) : null;
      }

      @Override
      public int cost(PlayerRef player, int changed) {
        return changed;
      }
    };
    List<BlockRef> build = List.of(bench.world.blockAt(6, Y, 6), bench.world.blockAt(7, Y, 6));
    for (BlockRef block : build) {
      bench.world.set(new BlockPos(block.x(), block.y(), block.z()), FakeBlockState.of("stone"));
    }
    WreckingHand.site(bench.player, build);
    Subscription registered = WreckingHand.palette(moss);
    try {
      assertThat(WreckingHand.palettes()).containsExactly(moss);
      assertThat(WreckingHand.choosePalette(bench.player, Id.adapt("test/none"))).isFalse();
      assertThat(WreckingHand.choosePalette(bench.player, moss.id())).isTrue();
      assertThat(WreckingHand.chosenPalette(bench.player)).isSameAs(moss);
      assertThat(hand.paint(bench.player, build.getFirst(), moss)).isFalse();
      bench.player.inventory().setItem(9, new FakeItem(boneMeal, 2));

      assertThat(hand.paint(bench.player, build.getFirst(), moss)).isTrue();
      bench.advance(3);
      assertThat(bench.placed(mossy, build)).isEqualTo(2);
      assertThat(bench.count(boneMeal)).isZero();

      assertThat(hand.undo(bench.player, Set.of(WreckingHand.ID))).isTrue();
      bench.advance(3);
    } finally {
      registered.cancel();
    }

    assertThat(bench.placed(STONE, build)).isEqualTo(2);
    assertThat(bench.count(boneMeal)).isEqualTo(2);
    assertThat(WreckingHand.chosenPalette(bench.player)).isNull();
  }

  @Test
  void aTemplateHookGrowsTheBlocksNotCarriedAndUndoReturnsOnlyWhatItCost() {
    Skyhook skyhook = bench.upgrade("architect", Skyhook.class, 1);
    bench.upgrade("architect", WreckingHand.class, 1);
    Id log = Id.minecraft("oak_log");
    Id boneMeal = Id.minecraft("bone_meal");
    bench.world.set(new BlockPos(0, Y, 0), FakeBlockState.of("oak_log"));
    bench.world.set(new BlockPos(1, Y, 0), FakeBlockState.of("oak_log"));
    MasonsTemplate.Data data = new MasonsTemplate.Data();
    data.pattern = ArchitectPattern.copy(bench.world, 0, Y, 0, 1, Y, 0);
    bench.player.inventory().setItem(9, new FakeItem(log, 1));
    bench.player.inventory().setItem(10, new FakeItem(boneMeal, 1));
    Subscription hook = Skyhook.templateHook(new Skyhook.TemplateHook() {
      @Override
      public boolean allow(Id blockType) {
        return blockType.equals(log);
      }

      @Override
      public Skyhook.@Nullable Supply supply(PlayerRef player, Id blockType, BlockRef at) {
        ItemRef paid = BuildPayment.player(player).take(new FakeItem(boneMeal, 1));
        return paid == null ? null : new Skyhook.Supply(FakeBlockState.of("oak_log"), List.of(paid));
      }
    });
    BlockRef anchor = bench.world.blockAt(10, Y, 10);
    List<BlockRef> stamped = Skyhook.cells(data, anchor, 16).stream()
        .map((BlockPos pos) -> bench.world.blockAt(pos.x(), pos.y(), pos.z())).toList();
    try {
      assertThat(Skyhook.living(log)).isTrue();
      skyhook.stamp(bench.player, data, anchor, 1);
      skyhook.stamp(bench.player, data, anchor, 1);
      bench.advance(10);
      assertThat(bench.placed(log, stamped)).isEqualTo(2);
      assertThat(bench.count(log) + bench.count(boneMeal)).isZero();

      assertThat(WreckingHand.find().undo(bench.player, Set.of(Skyhook.ID, WreckingHand.ID))).isTrue();
      bench.advance(10);
    } finally {
      hook.cancel();
    }

    assertThat(bench.placed(log, stamped)).isZero();
    assertThat(bench.count(log)).isEqualTo(1);
    assertThat(bench.count(boneMeal)).isEqualTo(1);
    assertThat(Skyhook.living(log)).isFalse();
  }

}
