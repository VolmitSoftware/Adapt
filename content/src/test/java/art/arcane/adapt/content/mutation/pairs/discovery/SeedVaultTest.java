package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, second ability: Seed Vault turns up old seeds from brushing. */
class SeedVaultTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSureChanceTurnsUpASeed() {
    learn(1).getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(bench.count(Id.minecraft("torchflower_seeds")) + bench.count(Id.minecraft("pitcher_pod"))
        + bench.count(Id.minecraft("sniffer_egg"))).isEqualTo(1);
  }

  @Test
  void anEggShareOfOneAlwaysGivesAnEgg() {
    SeedVault vault = learn(3);
    vault.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
    vault.getConfig().eggShare = 1D;

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(bench.count(Id.minecraft("sniffer_egg"))).isEqualTo(1);
  }

  @Test
  void aZeroChanceGivesNothing() {
    learn(3).getConfig().chanceByLevel = new double[]{0D, 0D, 0D};

    DiscoveryBench.finishBrush(bench, 2, SignatureBench.Y, 0);

    assertThat(DiscoveryBench.cued(bench)).isFalse();
  }

  private SeedVault learn(int level) {
    bench.ability("discovery", "herbalism", AbilitySlot.SECOND, level);
    return bench.handler("discovery", "herbalism", AbilitySlot.SECOND, SeedVault.class);
  }
}
