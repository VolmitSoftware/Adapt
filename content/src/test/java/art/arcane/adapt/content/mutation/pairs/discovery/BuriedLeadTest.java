package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Excavation, first ability: Buried Lead points at suspicious blocks nearby. */
class BuriedLeadTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSuspiciousBlockNearbyIsTracked() {
    BuriedLead lead = learn(1);
    bench.world.set(new BlockPos(10, SignatureBench.Y - 3, 0), FakeBlockState.of("suspicious_gravel"));
    bench.world.blockEntity(new BlockPos(10, SignatureBench.Y - 3, 0));

    lead.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theFirstLevelMissesFarBlocks() {
    BuriedLead lead = learn(1);
    bench.world.set(new BlockPos(28, SignatureBench.Y - 3, 0), FakeBlockState.of("suspicious_gravel"));
    bench.world.blockEntity(new BlockPos(28, SignatureBench.Y - 3, 0));

    lead.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void theTopLevelReachesFarBlocks() {
    BuriedLead lead = learn(3);
    bench.world.set(new BlockPos(28, SignatureBench.Y - 3, 0), FakeBlockState.of("suspicious_gravel"));
    bench.world.blockEntity(new BlockPos(28, SignatureBench.Y - 3, 0));

    lead.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  private BuriedLead learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "excavation", AbilitySlot.FIRST, BuriedLead.class);
  }
}
