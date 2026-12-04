package art.arcane.adapt.engine.mutation.upgrade;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedGrapple;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedShockwaveClap;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.engine.adaptation.AdaptationUsage;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seismic Throw keeps Grapple's grab but not Shockwave Clap's clap, so its page shows only the grab's usage. */
class SeismicThrowUsageTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillUnarmed.class));
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void seismicThrowShowsGrapplesUsageButNotTheClaps() {
    Adaptation<?> grapple = registry.getAdaptation(UnarmedGrapple.ID);
    Adaptation<?> clap = registry.getAdaptation(UnarmedShockwaveClap.ID);
    assertThat(clap.getUsage()).isNotBlank();

    List<String> shown = List.of(AdaptationUsage.shown(registry.getAdaptation(SeismicThrow.ID)).split("\n"));

    assertThat(shown).contains(C.stripColor(grapple.getDisplayName()) + ": " + grapple.getUsage().trim());
    assertThat(shown).noneMatch((String line) -> line.startsWith(C.stripColor(clap.getDisplayName()) + ":"));
  }
}
