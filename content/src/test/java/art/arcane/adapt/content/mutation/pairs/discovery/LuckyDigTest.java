package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Hunter, third ability: Lucky Dig turns up rare finds while Hunter's Luck is on. */
class LuckyDigTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLuckyBrushTurnsUpARareFind() {
    learn(1).getConfig().multiplierByLevel = new double[]{100D, 100D, 100D};
    luck();

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
    assertThat(DiscoveryBench.carried(bench)).isPositive();
  }

  @Test
  void theTopLevelTriplesTheChance() {
    LuckyDig dig = learn(3);

    assertThat(dig.multiplier(3)).isEqualTo(3D);
    assertThat(dig.multiplier(1)).isEqualTo(1.5D);
  }

  @Test
  void withoutLuckNothingExtraTurnsUp() {
    learn(3).getConfig().multiplierByLevel = new double[]{100D, 100D, 100D};

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private LuckyDig learn(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.THIRD, level);
    return bench.handler("discovery", "hunter", AbilitySlot.THIRD, LuckyDig.class);
  }

  private void luck() {
    DiscoveryBench.learn(bench, "hunter", HunterLuck.ID, 1);
    ((HunterLuck) bench.registry.getAdaptation(HunterLuck.ID)).luckUntil.put(bench.player.uuid(), System.currentTimeMillis() + 60_000L);
  }
}
