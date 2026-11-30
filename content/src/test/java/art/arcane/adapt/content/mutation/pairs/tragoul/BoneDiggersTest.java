package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Pickaxe, first ability: Bone Diggers has servants break the rock beside the block you mine. */
class BoneDiggersTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private ServantBench servants;

  @AfterEach
  void stop() {
    bench.close();
  }

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillPickaxes.class));
    servants = new ServantBench(bench);
  }

  @Test
  void aServantNearbyBreaksOneRockBesideYoursAndOreGoesToYou() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "pickaxe", AbilitySlot.FIRST, BoneDiggers.class)).isNotNull();
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    servants.servantAt(3.5D, 0.5D);
    rock(5, "stone");
    rock(6, "iron_ore");

    bench.breakBlock(bench.world.blockAt(5, Y, 0));
    bench.breakBlock(bench.world.blockAt(5, Y, 0));

    assertThat(bench.world.blockAt(6, Y, 0).isAir()).isTrue();
    assertThat(bench.player.inventory().contents().stream()
        .anyMatch(item -> item != null && item.type().equals(Id.minecraft("iron_ore")))).isTrue();
  }

  @Test
  void aServantRestsBeforeItsNextBlock() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.FIRST, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    servants.servantAt(3.5D, 0.5D);
    rock(4, "stone");
    rock(5, "stone");
    rock(6, "stone");

    bench.breakBlock(bench.world.blockAt(5, Y, 0));
    bench.breakBlock(bench.world.blockAt(5, Y, 0));

    int left = (bench.world.blockAt(4, Y, 0).isAir() ? 0 : 1) + (bench.world.blockAt(6, Y, 0).isAir() ? 0 : 1);
    assertThat(left).isEqualTo(1);
  }

  @Test
  void withoutAPickaxeNoServantDigs() {
    bench.ability("tragoul", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
    servants.servantAt(3.5D, 0.5D);
    rock(5, "stone");
    rock(6, "stone");

    bench.breakBlock(bench.world.blockAt(5, Y, 0));

    assertThat(bench.world.blockAt(6, Y, 0).isAir()).isFalse();
  }

  private void rock(int x, String type) {
    bench.world.set(new BlockPos(x, Y, 0), FakeBlockState.of(type));
  }
}
