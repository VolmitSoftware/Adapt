package art.arcane.adapt.engine.gui;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MasterworkPerkTest {
  @TempDir
  Path data;

  @Test
  void theMasterworkPreviewNamesThePerkAndTheBonusLevels() {
    TestPlatform platform = TestPlatform.builder(data).build();
    try (TestAdapt adapt = TestAdapt.start(platform, List.of(SkillSwords.class))) {
      Skill<?> swords = adapt.core().getAdaptServer().getSkillRegistry().getSkill(SkillSwords.ID);
      String perk = SkillHost.of(swords).masterworkPerk();
      int bonus = AdaptConfig.get().getMasterwork().getBonusLevels();
      assertThat(perk).isNotBlank();
      assertThat(bonus).isPositive();

      List<String> lore = MasterworkGui.perkLore(swords).stream().map(C::stripColor).toList();

      assertThat(lore).containsExactly(C.stripColor(perk), "Adaptations +" + bonus);
    }
  }
}
