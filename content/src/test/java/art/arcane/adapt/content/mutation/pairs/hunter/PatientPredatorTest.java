package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillChronos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Chronos, first ability: Patient Predator keeps each mob's ramp when you switch targets. */
class PatientPredatorTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "chronos", SkillChronos.class);
    hunter.mutateOnly();
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void switchingBackPicksUpTheRampWhereItWas() {
    hunter.relearn(AbilitySlot.FIRST, 1);

    assertThat(backToFirst(2)).isEqualTo(4);
  }

  @Test
  void theFirstLevelForgetsTheOldestOfThreeTargets() {
    hunter.relearn(AbilitySlot.FIRST, 1);

    assertThat(backToFirst(3)).isEqualTo(1);
  }

  @Test
  void theTopLevelRemembersFourTargets() {
    hunter.relearn(AbilitySlot.FIRST, 3);

    assertThat(backToFirst(4)).isEqualTo(4);
  }

  @Test
  void withoutTheAbilitySwitchingResetsTheRamp() {
    assertThat(backToFirst(2)).isEqualTo(1);
  }

  private int backToFirst(int targets) {
    HunterMob first = hunter.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < 3; hit++) {
      hunter.hit(first, 1D);
    }
    for (int other = 1; other < targets; other++) {
      hunter.hit(hunter.zombie(0.5D + other, 2.5D), 1D);
    }
    hunter.hit(first, 1D);
    return apex.ramps.stacks(hunter.bench.player.uuid(), first.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }
}
