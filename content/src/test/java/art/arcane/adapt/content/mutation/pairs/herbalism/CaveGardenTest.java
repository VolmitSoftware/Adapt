package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Pickaxe, first ability: Cave Garden grows cave blocks around you underground. */
class CaveGardenTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private CaveGarden garden;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillPickaxes.class));
    bench.world.set(new BlockPos(0, 70, 0), FakeBlockState.of("stone"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void underGroundTheGardenRipensGlowBerries() {
    learn(1);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 0), FakeBlockState.of("cave_vines").with("berries", "false"));

    garden.onTick();

    assertThat(bench.world.blockAt(0, SignatureBench.Y + 1, 0).state().property("berries")).isEqualTo("true");
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void amethystBudsGrowOnlyAtTheTopLevel() {
    learn(1);
    bench.world.set(new BlockPos(0, SignatureBench.Y + 2, 0), FakeBlockState.of("budding_amethyst"));
    garden.onTick();
    assertThat(buds()).isZero();

    bench.kit.learn("herbalism", "pickaxe", AbilitySlot.FIRST, 3);
    garden.onTick();

    assertThat(buds()).isPositive();
  }

  @Test
  void underTheOpenSkyNothingGrows() {
    learn(3);
    bench.player.moveTo(new Loc(bench.world, 5.5D, SignatureBench.Y, 5.5D));
    bench.world.set(new BlockPos(5, SignatureBench.Y - 1, 5), FakeBlockState.of("cave_vines").with("berries", "false"));

    garden.onTick();

    assertThat(bench.world.blockAt(5, SignatureBench.Y - 1, 5).state().property("berries")).isEqualTo("false");
  }

  private void learn(int level) {
    bench.ability("herbalism", "pickaxe", AbilitySlot.FIRST, level);
    garden = bench.handler("herbalism", "pickaxe", AbilitySlot.FIRST, CaveGarden.class);
    garden.getConfig().radius = 0.4D;
    garden.getConfig().samplesPerPulse = 400;
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private int buds() {
    int buds = 0;
    for (int dx = -1; dx <= 1; dx++) {
      for (int dy = 1; dy <= 3; dy++) {
        for (int dz = -1; dz <= 1; dz++) {
          buds += bench.world.blockAt(dx, SignatureBench.Y + dy, dz).type().equals(Id.minecraft("small_amethyst_bud")) ? 1 : 0;
        }
      }
    }
    return buds;
  }
}
