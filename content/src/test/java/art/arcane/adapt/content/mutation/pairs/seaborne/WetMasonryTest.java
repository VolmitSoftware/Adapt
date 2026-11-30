package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Architect, first ability: Wet Masonry waterlogs shapes you place while wet. */
class WetMasonryTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSlabPlacedWhileWetComesWaterlogged() {
    sea.ability(AbilitySlot.FIRST, 1, WetMasonry.class);
    sea.rain();

    assertThat(place().state().property("waterlogged")).isEqualTo("true");
  }

  @Test
  void aSlabPlacedDryStaysDry() {
    sea.ability(AbilitySlot.FIRST, 3, WetMasonry.class);

    assertThat(place().state().property("waterlogged")).isEqualTo("false");
  }

  private BlockRef place() {
    BlockPos pos = new BlockPos(2, SignatureBench.Y, 0);
    sea.bench.world.set(pos, FakeBlockState.of("stone_slab").with("waterlogged", "false"));
    BlockRef block = sea.bench.world.blockAt(pos);
    sea.bench.adapt.post(new BlockPlaceEvent(sea.bench.player, block, FakeBlockState.of("air"), block.relative(BlockFace.DOWN),
        FakeItem.of("stone_slab"), Hand.MAIN_HAND));
    return block;
  }
}
