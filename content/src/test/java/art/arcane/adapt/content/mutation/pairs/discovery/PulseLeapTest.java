package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Kinetics, first ability: Pulse Leap throws you toward the pulse's structure. */
class PulseLeapTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillKinetics.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryCartographerPulse.ID, 1);
    bench.world.nearestStructure(Id.minecraft("jigsaw"), new Loc(bench.world, 500D, 70D, 0D));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPulseThrowsYouTowardTheStructure() {
    bench.ability("discovery", "kinetics", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("discovery", "kinetics", AbilitySlot.FIRST, PulseLeap.class)).isNotNull();

    DiscoveryBench.pulse(bench);

    Vec3 velocity = bench.player.velocity();
    assertThat(velocity.x()).isPositive();
    assertThat(velocity.y()).isPositive();
  }

  @Test
  void theTopLevelThrowsFarther() {
    bench.ability("discovery", "kinetics", AbilitySlot.FIRST, 3);

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.velocity().x()).isCloseTo(Math.sqrt(12D) * 0.35D, within(1.0E-6D));
  }

  @Test
  void aPulseWithNothingFoundThrowsNothing() {
    bench.ability("discovery", "kinetics", AbilitySlot.FIRST, 3);
    bench.world.nearestStructure(Id.minecraft("jigsaw"), null);

    DiscoveryBench.pulse(bench);

    assertThat(bench.player.velocity().x()).isZero();
  }
}
