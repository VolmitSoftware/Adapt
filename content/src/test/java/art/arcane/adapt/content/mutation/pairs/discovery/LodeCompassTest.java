package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

/** Discovery leading Pickaxe, second ability: Lode Compass points the compass at the nearest vein. */
class LodeCompassTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillPickaxes.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("raw_iron"), 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPulseWithRawIronPointsAtIronOre() {
    bench.ability("discovery", "pickaxe", AbilitySlot.SECOND, 1);
    bench.world.set(new BlockPos(10, SignatureBench.Y - 4, 2), FakeBlockState.of("deepslate_iron_ore"));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isNotNull();
    assertThat(bench.player.compassTarget().blockX()).isEqualTo(10);
  }

  @Test
  void theTopLevelReachesFartherVeins() {
    bench.ability("discovery", "pickaxe", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(40, SignatureBench.Y, 0), FakeBlockState.of("iron_ore"));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isNotNull();
    assertThat(bench.player.compassTarget().blockX()).isEqualTo(40);
  }

  @Test
  void noOreInRangeLeavesTheCompass() {
    bench.ability("discovery", "pickaxe", AbilitySlot.SECOND, 1);
    bench.world.set(new BlockPos(40, SignatureBench.Y, 0), FakeBlockState.of("iron_ore"));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isNull();
  }
}
