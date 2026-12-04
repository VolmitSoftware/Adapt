package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.BridgedPost;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, first ability: Overgrowth Pass weathers your own stone when Spore Bloom fires. */
class OvergrowthPassTest {
  private static final Id MOSSY = Id.minecraft("mossy_cobblestone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillArchitect.class));
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("mycelium"));
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBloomTurnsTheCobbleYouPlacedMossy() {
    learn(1);
    BlockRef mine = place(2, 1, "cobblestone");

    bloom();

    assertThat(mine.type()).isEqualTo(MOSSY);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void cobbleYouPlacedBeforeLoggingOutStillWeathers() {
    learn(1);
    BlockRef mine = place(2, 1, "cobblestone");

    bench.handler("herbalism", "architect", AbilitySlot.FIRST, OvergrowthPass.class).on(new PlayerQuitEvent(bench.player));
    bloom();

    assertThat(mine.type()).isEqualTo(MOSSY);
  }

  @Test
  void cobbleYouDidNotPlaceStaysAsItWas() {
    learn(3);
    bench.world.set(new BlockPos(2, SignatureBench.Y + 3, 0), FakeBlockState.of("cobblestone"));

    bloom();

    assertThat(bench.world.blockAt(2, SignatureBench.Y + 3, 0).type()).isEqualTo(Id.minecraft("cobblestone"));
  }

  @Test
  void theTopLevelReachesEightBlocks() {
    learn(1);
    BlockRef far = place(7, 0, "stone_bricks");
    bloom();
    assertThat(far.type()).isEqualTo(Id.minecraft("stone_bricks"));

    bench.kit.learn("herbalism", "architect", AbilitySlot.FIRST, 3);
    bench.advance(400);
    bloom();

    assertThat(far.type()).isEqualTo(Id.minecraft("mossy_stone_bricks"));
  }

  private void learn(int level) {
    bench.ability("herbalism", "architect", AbilitySlot.FIRST, level);
    assertThat(bench.handler("herbalism", "architect", AbilitySlot.FIRST, OvergrowthPass.class)).isNotNull();
  }

  private BlockRef place(int x, int dy, String type) {
    bench.world.set(new BlockPos(x, SignatureBench.Y + dy, 0), FakeBlockState.of(type));
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y + dy, 0);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, FakeBlockState.of("air"), block.relative(0, -1, 0),
        new FakeItem(block.type(), 1), Hand.MAIN_HAND));
    return block;
  }

  private void bloom() {
    bench.player.setSneaking(true);
    bench.player.setFoodLevel(20);
    bench.player.holding(new FakeItem(Id.minecraft("red_mushroom"), 16));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 1), FakeBlockState.of("red_mushroom"));
    BlockRef mushroom = bench.world.blockAt(0, SignatureBench.Y, 1);
    BridgedPost.post(bench.adapt.bus(), () -> new BlockPlaceEvent(bench.player, mushroom, FakeBlockState.of("air"),
        mushroom.relative(0, -1, 0), bench.player.inventory().mainHand(), Hand.MAIN_HAND));
    bench.advance(2);
  }
}
