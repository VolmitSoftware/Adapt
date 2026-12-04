package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLance;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.adaptation.tragoul.TragoulThorns;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** An original disabled in config still works for TragOul pairs through the upgrade that replaces it. */
class DisabledOriginalTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillRanged.class));
    bench.kit.mutate("tragoul", "ranged");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void plagueNovaLendsCorpseLancesItsLevelWithCorpseLancesDisabled() {
    bench.upgrade("tragoul", PlagueNova.class, 1);
    disable(TragoulLance.ID);

    assertThat(LanceShots.lanceLevel(bench.player)).isPositive();
  }

  @Test
  void crimsonTideLendsThornsItsLevelWithThornsDisabled() {
    bench.upgrade("tragoul", CrimsonTide.class, 1);
    disable(TragoulThorns.ID);

    assertThat(ThornsHits.level(bench.player, TragoulThorns.ID)).isPositive();
  }

  @Test
  void deathlessLendsMarrowArmorItsLevelWithMarrowArmorDisabled() {
    bench.upgrade("tragoul", Deathless.class, 1);
    disable(TragoulMarrowArmor.ID);

    assertThat(MarrowSpends.level(TragoulMarrowArmor.ID, bench.player)).isPositive();
  }

  private void disable(Id original) {
    ((AdaptationConfig) bench.registry.getAdaptation(original).getConfig()).enabled = false;
  }
}
