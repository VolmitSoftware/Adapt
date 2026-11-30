package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHerbalism;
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

/** Herbalism leading Axes, third ability: Melon Sweep harvests a connected melon patch with one axe swing. */
class MelonSweepTest {
  private static final Id MELON = Id.minecraft("melon");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillAxes.class));
    for (int x = 2; x <= 30; x += 2) {
      bench.world.set(new BlockPos(x, SignatureBench.Y, 0), FakeBlockState.of("melon"));
      bench.world.set(new BlockPos(x + 1, SignatureBench.Y, 0), FakeBlockState.of("attached_melon_stem"));
    }
    bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAxeOnAMelonTakesEightMoreFromThePatchAtTheFirstLevel() {
    bench.ability("herbalism", "axes", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("herbalism", "axes", AbilitySlot.THIRD, MelonSweep.class)).isNotNull();

    bench.breakBlock(bench.world.blockAt(2, SignatureBench.Y, 0));

    assertThat(bench.count(MELON)).isEqualTo(8);
    assertThat(bench.world.blockAt(3, SignatureBench.Y, 0).type()).isEqualTo(Id.minecraft("attached_melon_stem"));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelTakesTheWholePatch() {
    bench.ability("herbalism", "axes", AbilitySlot.THIRD, 3);

    bench.breakBlock(bench.world.blockAt(2, SignatureBench.Y, 0));

    assertThat(bench.count(MELON)).isEqualTo(14);
  }

  @Test
  void aBareHandTakesOnlyTheOneMelon() {
    bench.ability("herbalism", "axes", AbilitySlot.THIRD, 3);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));

    bench.breakBlock(bench.world.blockAt(2, SignatureBench.Y, 0));

    assertThat(bench.count(MELON)).isZero();
  }
}
