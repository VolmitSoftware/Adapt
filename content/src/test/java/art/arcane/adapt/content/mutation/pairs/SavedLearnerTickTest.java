package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Built-in abilities claim their slots before any profile loads, so a level saved in an earlier run puts the player in
 * the learner index at login, without learning anything again.
 */
class SavedLearnerTickTest {
  @TempDir
  Path data;

  @Test
  void oreFurnaceTicksForASavedLearner() {
    assertTicksAfterRestart(List.of(SkillChronos.class, SkillPickaxes.class), "chronos", "pickaxe", AbilitySlot.THIRD);
  }

  @Test
  void tideAccelerateTicksForASavedLearner() {
    assertTicksAfterRestart(List.of(SkillChronos.class, SkillSeaborne.class), "chronos", "seaborne", AbilitySlot.SECOND);
  }

  @Test
  void feltLiningTicksForASavedLearner() {
    assertTicksAfterRestart(List.of(SkillCrafting.class, SkillStealth.class), "crafting", "stealth", AbilitySlot.FIRST);
  }

  private void assertTicksAfterRestart(List<Class<? extends SimpleSkill<?>>> skills, String lead, String partner,
                                       AbilitySlot slot) {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer player = platform.player("Saved", 0.5D, 61D, 0.5D);
    try (TestAdapt before = TestAdapt.startPersistent(platform, AdaptConfig.SqlSettings.Mode.JSON, skills)) {
      MutationKit kit = new MutationKit(before, before.join(player));
      kit.mutate(lead, partner);
      kit.learn(lead, partner, slot, 1);
    }

    try (TestAdapt after = TestAdapt.startPersistent(platform, AdaptConfig.SqlSettings.Mode.JSON, skills)) {
      MutationKit kit = new MutationKit(after, after.join(player));
      Signature<?> ability = kit.adaptation(lead, partner, slot).getSignature();

      assertThat(ability.getLevel(player)).as("saved level").isEqualTo(1);
      assertThat(ability.hasTickDemand()).isTrue();
      assertThat(ability.learnedCandidates(0L).stream().map(PlayerProfile::player)).containsExactly(player);
    }
  }
}
