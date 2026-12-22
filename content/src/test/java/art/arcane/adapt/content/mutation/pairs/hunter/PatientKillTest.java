package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.sword.upgraded.DuelistsVerdict;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Swords, first ability: Patient Kill finishes a long fight once the ramp is high. */
class PatientKillTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "swords", SkillSwords.class);
    hunter.bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aRampedHitFinishesAWoundedTarget() {
    learn(3);

    assertThat(lastOfSixHits()).isGreaterThanOrEqualTo(5D);
  }

  @Test
  void theFirstLevelCanAlsoFinishAfterSixHits() {
    learn(1);

    assertThat(lastOfSixHits()).isGreaterThanOrEqualTo(5D);
  }

  @Test
  void withoutDuelistsVerdictNothingIsFinished() {
    hunter.learn(AbilitySlot.FIRST, 3);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);

    assertThat(lastOfSixHits()).isLessThan(5D);
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.upgrade("swords", DuelistsVerdict.class, 1);
  }

  private double lastOfSixHits() {
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    zombie.setHealth(5D);
    double last = 0D;
    for (int hit = 0; hit < 6; hit++) {
      last = hunter.hit(zombie, 1D).damage();
    }
    return last;
  }
}
