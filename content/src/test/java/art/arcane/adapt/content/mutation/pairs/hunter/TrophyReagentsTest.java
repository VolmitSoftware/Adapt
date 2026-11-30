package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillBrewing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Brewing, first ability: Trophy Reagents drops brewing ingredients from clean kills. */
class TrophyReagentsTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void cleanSpiderKillsDropSpiderEyes() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    hunter.bench.player.setSneaking(true);

    assertThat(kills("spider", "spider_eye")).isPositive();
  }

  @Test
  void zombiesDropNoIngredient() {
    hunter.relearn(AbilitySlot.FIRST, 3);
    hunter.bench.player.setSneaking(true);

    assertThat(kills("zombie", "spider_eye")).isZero();
  }

  @Test
  void uncleanKillsDropNoIngredient() {
    hunter.relearn(AbilitySlot.FIRST, 3);

    assertThat(kills("spider", "spider_eye")).isZero();
  }

  private int kills(String type, String reagent) {
    for (int i = 0; i < 40; i++) {
      hunter.kill(hunter.mob(type, 0.5D, 2.5D));
    }
    return hunter.count(reagent);
  }
}
