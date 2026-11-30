package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.FuelBlock;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.BuiltinAddon;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.MutatedText;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.localization.AdaptLanguage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeGameContent;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.format.C;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Every built-in skill brings its own Fuel, and every registered ability shows its signature's own texts. */
class MutationAbilityRegistryTest {
  @TempDir
  static Path data;

  private static TestAdapt adapt;
  private static SkillRegistry registry;

  @BeforeAll
  static void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.host().runGame(FakeGameContent.v26_3());
    adapt = TestAdapt.start(platform, new BuiltinAddon());
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterAll
  static void stop() {
    adapt.close();
  }

  @Test
  void everySkillBringsItsOwnFuelWithItsOwnPhrase() {
    for (Skill<?> skill : registry.getSkills()) {
      FuelBlock<?> fuel = SkillHost.of(skill).getFuel();
      assertThat(fuel).as("Fuel of %s", skill.getId()).isNotNull();
      assertThat(fuel.getId()).isEqualTo(FuelBlock.id(skill.getId()));
      assertThat(fuel.getClass().getName())
          .matches("art\\.arcane\\.adapt\\.content\\.adaptation\\.[a-z]+\\.blocks\\.[A-Za-z]+Fuel");
      assertThat(fuel.getConfig()).isNotNull();
      assertThat(C.stripColor(fuel.getDisplayName())).isEqualTo(MutatedText.fuelName(MutatedText.ENGLISH, skill));
      assertThat(fuel.getDescription()).isEqualTo(MutatedText.fuelPhrase(MutatedText.ENGLISH, skill))
          .doesNotContain("[missing:");
    }
  }

  @Test
  void everyAbilityShowsItsSignaturesOwnNameDescriptionAndStatLabels() {
    int abilities = 0;
    for (Skill<?> lead : registry.getSkills()) {
      for (Skill<?> partner : registry.getSkills()) {
        if (lead == partner) {
          continue;
        }
        MutatedSkill mutated = registry.getMutatedSkill(new SkillPair(lead.getId(), partner.getId()));
        for (MutationAdaptation adaptation : mutated.getMutationAdaptations()) {
          abilities++;
          String key = MutatedText.pairKey(Id.ADAPT, adaptation.getSlot());
          assertThat(AdaptLanguage.declared(key + ".name")).as(key + ".name").isNotNull();
          assertThat(AdaptLanguage.declared(key + ".description")).as(key + ".description").isNotNull();
          assertThat(adaptation.getSignature().getLocalizationKey()).isEqualTo(key);
          assertThat(C.stripColor(adaptation.getDisplayName()))
              .isEqualTo(MutatedText.name(MutatedText.ENGLISH, mutated.parents(), adaptation.getAbility()));
          assertThat(adaptation.getDescription())
              .isEqualTo(MutatedText.description(MutatedText.ENGLISH, mutated.parents(), adaptation.getAbility()));
          StatLines lines = new StatLines();
          adaptation.addStats(adaptation.getMaxLevel(), lines);
          assertThat(String.join("\n", lines.lines())).as("stat lines of " + key).doesNotContain("[missing:");
        }
      }
    }
    assertThat(abilities).isGreaterThanOrEqualTo(41);
  }
}
