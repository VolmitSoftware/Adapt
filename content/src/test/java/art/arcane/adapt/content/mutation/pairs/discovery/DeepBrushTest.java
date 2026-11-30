package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Excavation, second ability: Deep Brush rolls Treasure Hunter's table on finished blocks. */
class DeepBrushTest {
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
  void aSureRollTurnsUpTreasure() {
    learn(2).getConfig().treasureChance = 1D;

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void theTopLevelRollsTwice() {
    DeepBrush brush = learn(3);

    assertThat(brush.rolls(3)).isEqualTo(2);
    assertThat(brush.share(1)).isEqualTo(0.5D);
  }

  @Test
  void aZeroChanceTurnsUpNothing() {
    learn(3).getConfig().treasureChance = 0D;

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private DeepBrush learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "excavation", AbilitySlot.SECOND, DeepBrush.class);
  }
}
