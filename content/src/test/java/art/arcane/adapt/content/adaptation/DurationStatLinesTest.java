package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.content.adaptation.agility.AgilityArmorUp;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.brewing.BrewingLingering;
import art.arcane.adapt.content.adaptation.chronos.ChronosTemporalEcho;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.adaptation.sword.SwordsPoisonedBlade;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestContent;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DurationStatLinesTest {
  @TempDir
  Path dataFolder;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(dataFolder).build(),
        List.of(SkillAgility.class, SkillBlocking.class, SkillBrewing.class, SkillChronos.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void durationsComputedAsDoublesKeepTheirShortForm() {
    assertThat(lines(TestContent.adaptation(SkillAgility.ID, AgilityArmorUp::new), 3)).containsExactly(
        "\u00a7a+ 5.4\u00a77 Max Armor",
        "\u00a7e* 5.4s\u00a77 Sprint Time to Full Armor",
        "\u00a7e* 8s\u00a77 Drain Time after You Stop");
  }

  @Test
  void durationsBelowASecondReadAsFractionsOfASecondAndWholeMillisecondCooldownsKeepTheirForm() {
    assertThat(lines(TestContent.adaptation(SkillChronos.ID, ChronosTemporalEcho::new), 1)).containsExactly(
        "\u00a7a+ 0.8s\u00a77 Echo Delay",
        "\u00a7a+ 54%\u00a77 Echo Speed",
        "\u00a7e* 4.5 seconds\u00a77 Echo Cooldown");
  }

  @Test
  void lingeringBrewShowsItsExtraTicksAsSeconds() {
    List<String> lines = lines(TestContent.adaptation(SkillBrewing.ID, BrewingLingering::new), 5);

    assertThat(lines.get(0)).isEqualTo("§a+ 30 seconds§7 Flat time added to effects");
  }

  @Test
  void bulwarkBashShowsTheDamageItAddsInHealth() {
    List<String> lines = lines(TestContent.adaptation(SkillBlocking.ID, BlockingBulwarkBash::new), 5);

    assertThat(lines.get(1)).isEqualTo("§a+ 3.5§7 Bash Damage");
  }

  @Test
  void poisonedBladeShowsHowLongItsPoisonLasts() {
    List<String> lines = lines(TestContent.adaptation(SkillSwords.ID, SwordsPoisonedBlade::new), 4);

    assertThat(lines.get(1)).startsWith("\u00a7e* 10s\u00a77");
  }

  @Test
  void whetstoneRitualShowsTheDamageItAdds() {
    SwordsWhetstoneRitual ritual = TestContent.adaptation(SkillSwords.ID, SwordsWhetstoneRitual::new);
    List<String> lines = lines(ritual, 3);

    assertThat(lines.get(0)).startsWith("\u00a7a+ "
        + (int) SwordsWhetstoneRitual.sharpnessDamage(ritual.getBuffStrength(3)) + "\u00a77");
  }

  private static List<String> lines(art.arcane.adapt.api.content.Adaptation<?> adaptation, int level) {
    StatLines stats = new StatLines();
    adaptation.addStats(level, stats);
    return stats.lines();
  }
}
