package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillExcavation;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Excavation, second ability: Rewound Earth puts dug ground back on a rewind. */
class RewoundEarthTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRewindPutsBackTheDirtYouCarry() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 1);
    new RecallKitBench(bench).mark();
    BlockRef dug = dig(2);
    bench.player.inventory().addItem(new art.arcane.adapt.testkit.FakeItem(Id.minecraft("dirt"), 1));

    rewind();

    assertThat(dug.type().path()).isEqualTo("dirt");
    assertThat(bench.player.inventory().contains(Id.minecraft("dirt"), 1)).isFalse();
  }

  @Test
  void dirtYouNoLongerCarryStaysDug() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 3);
    new RecallKitBench(bench).mark();
    BlockRef dug = dig(2);

    rewind();

    assertThat(dug.isAir()).isTrue();
  }

  @Test
  void aFullSnowStackNeedsOneLayerItemPerLayer() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 1);
    new RecallKitBench(bench).mark();
    BlockRef dug = dig(2, new FakeBlockState(Id.minecraft("snow"), Map.of("layers", "8")));
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("snow"), 1));

    rewind();

    assertThat(dug.isAir()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("snow"), 1)).isTrue();
  }

  @Test
  void aSnowStackComesBackWhenEveryLayerIsCarried() {
    bench.ability("chronos", "excavation", AbilitySlot.SECOND, 1);
    new RecallKitBench(bench).mark();
    BlockRef dug = dig(2, new FakeBlockState(Id.minecraft("snow"), Map.of("layers", "8")));
    bench.player.inventory().addItem(new FakeItem(Id.minecraft("snow"), 8));

    rewind();

    assertThat(dug.state().property("layers")).isEqualTo("8");
    assertThat(bench.player.inventory().contains(Id.minecraft("snow"), 1)).isFalse();
  }

  private BlockRef dig(int x) {
    return dig(x, FakeBlockState.of("dirt"));
  }

  private BlockRef dig(int x, FakeBlockState state) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), state);
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y, 0);
    bench.breakBlock(block);
    bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("air"));
    return block;
  }

  private void rewind() {
    bench.player.setSneaking(true);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.advance(12);
  }
}
