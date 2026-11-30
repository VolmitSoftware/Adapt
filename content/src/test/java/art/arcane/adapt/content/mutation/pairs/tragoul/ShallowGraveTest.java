package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Excavation, first ability: Shallow Grave turns kills on soft ground into graves to dig. */
class ShallowGraveTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillExcavation.class));
    bench.player.holding(FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void diggingAGraveWithAShovelRollsBoneLootOnce() {
    bench.ability("tragoul", "excavation", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("tragoul", "excavation", AbilitySlot.FIRST, ShallowGrave.class)).isNotNull();
    graveAt(3);

    bench.breakBlock(bench.world.blockAt(3, Y - 1, 0));

    assertThat(bench.world.items()).hasSize(1);
  }

  @Test
  void theTopLevelRollsTwiceAndAGraveOnlyPaysOnce() {
    bench.ability("tragoul", "excavation", AbilitySlot.FIRST, 3);
    graveAt(3);

    bench.breakBlock(bench.world.blockAt(3, Y - 1, 0));
    bench.breakBlock(bench.world.blockAt(3, Y - 1, 0));

    assertThat(bench.world.items()).hasSize(2);
  }

  @Test
  void theOldestGraveClosesPastTheCap() {
    bench.ability("tragoul", "excavation", AbilitySlot.FIRST, 1);
    for (int x = 2; x <= 5; x++) {
      graveAt(x);
    }

    bench.breakBlock(bench.world.blockAt(2, Y - 1, 0));
    assertThat(bench.world.items()).isEmpty();
    bench.breakBlock(bench.world.blockAt(5, Y - 1, 0));
    assertThat(bench.world.items()).hasSize(1);
  }

  @Test
  void stoneTakesNoGraveAndAPickaxeDigsNone() {
    bench.ability("tragoul", "excavation", AbilitySlot.FIRST, 3);
    bench.world.set(new BlockPos(3, Y - 1, 0), FakeBlockState.of("stone"));
    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, 3.5D, Y, 0.5D));
    graveAt(6);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));

    bench.breakBlock(bench.world.blockAt(3, Y - 1, 0));
    bench.breakBlock(bench.world.blockAt(6, Y - 1, 0));

    assertThat(bench.world.items()).isEmpty();
  }

  private void graveAt(int x) {
    bench.world.set(new BlockPos(x, Y - 1, 0), FakeBlockState.of("dirt"));
    NovaTestKit.kill(bench, MutationKit.zombie(bench.world, x + 0.5D, Y, 0.5D));
  }
}
