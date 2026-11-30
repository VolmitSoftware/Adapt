package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Seaborne, second ability: Tidal Brush yields more from blocks brushed while wet. */
class TidalBrushTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theSecondLevelGivesAnExtraFindInWater() {
    bench.ability("discovery", "seaborne", AbilitySlot.SECOND, 2);
    assertThat(bench.handler("discovery", "seaborne", AbilitySlot.SECOND, TidalBrush.class)).isNotNull();
    bench.player.setInWater(true);

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void aSureSeaFindArrivesAtTheFirstLevel() {
    bench.ability("discovery", "seaborne", AbilitySlot.SECOND, 1);
    bench.handler("discovery", "seaborne", AbilitySlot.SECOND, TidalBrush.class).getConfig().seaFindChance = 1D;
    bench.player.setInWater(true);

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(bench.count(Id.minecraft("nautilus_shell")) + bench.count(Id.minecraft("prismarine_crystals"))).isPositive();
  }

  @Test
  void aDryBrushGivesNothingExtra() {
    bench.ability("discovery", "seaborne", AbilitySlot.SECOND, 3);

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }
}
