package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftGate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Nether, first ability: Shortcut Through Hell shortens Rift Gate channels started in the Nether. */
class ShortcutThroughHellTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillNether.class));
    RiftGateTrips.learnGate(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNetherChannelAtTheFirstLevelTakesThreeQuartersOfTheTime() {
    bench.ability("rift", "nether", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("rift", "nether", AbilitySlot.FIRST, ShortcutThroughHell.class)).isNotNull();
    bench.world.environment(Environment.NETHER, 0L);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGateTimings.channelTicks(0.75D));

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
    assertThat(bench.player.hasEffect(BLINDNESS)).isTrue();
  }

  @Test
  void theTopLevelHalvesTheChannelAndLeavesNoBlindness() {
    bench.ability("rift", "nether", AbilitySlot.FIRST, 3);
    bench.world.environment(Environment.NETHER, 0L);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGateTimings.channelTicks(0.5D));

    assertThat(RiftGateTrips.arrived(bench)).isTrue();
    assertThat(bench.player.hasEffect(BLINDNESS)).isFalse();
  }

  @Test
  void anOverworldChannelKeepsItsFullTime() {
    bench.ability("rift", "nether", AbilitySlot.FIRST, 3);

    RiftGateTrips.channel(bench);
    bench.advance(RiftGate.CHANNEL_TICKS - 1);

    assertThat(RiftGateTrips.arrived(bench)).isFalse();
  }
}
