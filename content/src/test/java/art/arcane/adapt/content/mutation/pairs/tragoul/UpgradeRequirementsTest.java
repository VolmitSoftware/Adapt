package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSoulSiphon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul abilities built on a nova or a death save name what they need, so their page shows the Requires line. */
class UpgradeRequirementsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillPickaxes.class, SkillKinetics.class, SkillAxes.class,
        SkillTaming.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void deathSaveAbilitiesNeedLastRites() {
    bench.kit.mutate("tragoul", "pickaxe");

    assertThat(bench.handler("tragoul", "pickaxe", AbilitySlot.THIRD, CaveIn.class).getRequired())
        .contains(TragoulLastRites.ID);
  }

  @Test
  void novaAbilitiesNeedCorpseExplosion() {
    bench.kit.mutate("tragoul", "kinetics");
    assertThat(bench.handler("tragoul", "kinetics", AbilitySlot.SECOND, CorpseShove.class).getRequired())
        .contains(TragoulCorpseExplosion.ID);
  }

  @Test
  void splinteredBonesNeedsCorpseExplosion() {
    bench.kit.mutate("tragoul", "axes");
    assertThat(bench.handler("tragoul", "axes", AbilitySlot.FIRST, SplinteredBones.class).getRequired())
        .contains(TragoulCorpseExplosion.ID);
  }

  @Test
  void sharedSiphonNeedsSoulSiphon() {
    bench.kit.mutate("tragoul", "taming");
    assertThat(bench.handler("tragoul", "taming", AbilitySlot.FIRST, SharedSiphon.class).getRequired())
        .contains(TragoulSoulSiphon.ID);
  }
}
