package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Brewing, third ability: Herb Cutter turns up brewing ingredients from Machete cuts. */
class HerbCutterTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSureCutOfSugarCaneGivesSugar() {
    swords.ability("brewing", AbilitySlot.THIRD, 1);
    swords.bench.handler("swords", "brewing", AbilitySlot.THIRD, HerbCutter.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    swords.machete(3);
    swords.set(swords.swingCenter(), "sugar_cane");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("sugar"))).isEqualTo(1);
  }

  @Test
  void aCobwebCanGiveASpiderEye() {
    swords.ability("brewing", AbilitySlot.THIRD, 3);
    swords.bench.handler("swords", "brewing", AbilitySlot.THIRD, HerbCutter.class).getConfig().chanceByLevel =
        new double[]{1D, 1D, 1D};
    swords.machete(3);
    swords.set(swords.swingCenter(), "cobweb");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("spider_eye"))).isEqualTo(1);
  }

  @Test
  void aZeroChanceGivesNothing() {
    swords.ability("brewing", AbilitySlot.THIRD, 3);
    swords.bench.handler("swords", "brewing", AbilitySlot.THIRD, HerbCutter.class).getConfig().chanceByLevel =
        new double[]{0D, 0D, 0D};
    swords.machete(3);
    swords.set(swords.swingCenter(), "sugar_cane");

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("sugar"))).isZero();
  }
}
