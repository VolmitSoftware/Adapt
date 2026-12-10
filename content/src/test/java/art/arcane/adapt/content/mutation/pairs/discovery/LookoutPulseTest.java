package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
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

/** Discovery leading Agility, first ability: Lookout Pulse marks structures from high up. */
class LookoutPulseTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private Loc village;
  private Loc portal;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillAgility.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
    village = new Loc(bench.world, 600D, 70D, 0D);
    portal = new Loc(bench.world, 300D, 70D, 0D);
    bench.world.nearestStructure(Id.minecraft("jigsaw"), village).nearestStructure(Id.minecraft("ruined_portal"), portal);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPulseFromHighUpLocksTheCompassOnAStructure() {
    bench.ability("discovery", "agility", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("discovery", "agility", AbilitySlot.FIRST, LookoutPulse.class)).isNotNull();

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isEqualTo(village);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theSecondLevelMarksTwoKindsAndPointsAtTheNearer() {
    bench.ability("discovery", "agility", AbilitySlot.FIRST, 2);

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isEqualTo(portal);
  }

  @Test
  void aPulseFromTheGroundOnlyLocksThePulsesOwnStructure() {
    bench.ability("discovery", "agility", AbilitySlot.FIRST, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of("stone"));

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.compassTarget()).isEqualTo(village);
  }
}
