package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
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

/** Herbalism leading Pickaxe, second ability: Moss Bloom spreads moss over stone from a sneak-placed moss block. */
class MossBloomTest {
  private static final Id MOSS = Id.minecraft("moss_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillPickaxes.class));
    for (int x = -6; x <= 6; x++) {
      for (int z = -6; z <= 6; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.world.set(new BlockPos(1, SignatureBench.Y - 1, 4), FakeBlockState.of("cobblestone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakPlacedMossBloomsOverTheStoneAround() {
    learn(1);

    place(true);

    assertThat(type(1, 0)).isEqualTo(MOSS);
    assertThat(type(1, 1)).isEqualTo(Id.minecraft("mossy_cobblestone"));
    assertThat(type(3, 0)).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelReachesFourBlocks() {
    learn(3);

    place(true);

    assertThat(type(3, 0)).isEqualTo(MOSS);
  }

  @Test
  void aPlainPlacementBloomsNothing() {
    learn(3);

    place(false);

    assertThat(type(1, 0)).isEqualTo(Id.minecraft("stone"));
  }

  private void learn(int level) {
    bench.ability("herbalism", "pickaxe", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "pickaxe", AbilitySlot.SECOND, MossBloom.class)).isNotNull();
  }

  private void place(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    bench.player.holding(new FakeItem(MOSS, 4));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("moss_block"));
    BlockRef moss = bench.world.blockAt(0, SignatureBench.Y, 3);
    bench.adapt.post(new BlockPlaceEvent(bench.player, moss, FakeBlockState.of("air"), moss.relative(0, -1, 0),
        bench.player.inventory().mainHand(), Hand.MAIN_HAND));
  }

  private Id type(int x, int z) {
    return bench.world.blockAt(x, SignatureBench.Y - 1, z + 3).type();
  }
}
