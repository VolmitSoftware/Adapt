package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Pickaxe, first ability: Prospector's Eye outlines ores you have mined enough of. */
class ProspectorsEyeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillPickaxes.class));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 3), FakeBlockState.of("deepslate_iron_ore"));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMinedOreKindGlowsAhead() {
    ProspectorsEye eye = learn(1);
    PlayerApi.profile(bench.profile).addStat("discovery.pairs.prospectors-eye.mined.iron_ore", 128);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void anOreKindNotMinedEnoughStaysHidden() {
    ProspectorsEye eye = learn(1);
    PlayerApi.profile(bench.profile).addStat("discovery.pairs.prospectors-eye.mined.iron_ore", 64);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  @Test
  void theTopLevelUnlocksWithLessMining() {
    ProspectorsEye eye = learn(3);
    PlayerApi.profile(bench.profile).addStat("discovery.pairs.prospectors-eye.mined.iron_ore", 64);

    eye.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  private ProspectorsEye learn(int level) {
    bench.ability("discovery", "pickaxe", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "pickaxe", AbilitySlot.FIRST, ProspectorsEye.class);
  }
}
