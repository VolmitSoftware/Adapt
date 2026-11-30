package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, third ability: Native Ground points at a biome where the plant grows. */
class NativeGroundTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void wheatSeedsPointAtPlains() {
    bench.ability("discovery", "herbalism", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("wheat_seeds"), 1));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isNotNull();
  }

  @Test
  void theTopLevelSearchesFarther() {
    bench.ability("discovery", "herbalism", AbilitySlot.THIRD, 3);
    NativeGround ground = bench.handler("discovery", "herbalism", AbilitySlot.THIRD, NativeGround.class);

    assertThat(ground.reach(3)).isGreaterThan(ground.reach(1));
  }

  @Test
  void aPlantWithNoHomeNearbyPointsNowhere() {
    bench.ability("discovery", "herbalism", AbilitySlot.THIRD, 1);
    bench.player.inventory().setOffHand(new FakeItem(Id.minecraft("jungle_sapling"), 1));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isNull();
  }
}
