package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Hunter, third ability: Marked Attacker trails mobs that Curse of Frailty curses. */
class MarkedAttackerTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillHunter.class, "hunter");
  }

  @AfterEach
  void stop() {
    hits.close();
  }

  @Test
  void anAttackerIsMarkedWhenYouHoldBloodTrail() {
    hits.learn(AbilitySlot.THIRD, 1);
    hits.bench.upgrade("hunter", StalkersTrail.class, 1);

    hits.struck(hits.zombie(2.5D), 2D);

    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theTopLevelMarksAsWell() {
    hits.learn(AbilitySlot.THIRD, 3);
    hits.bench.upgrade("hunter", StalkersTrail.class, 1);

    hits.struck(hits.zombie(2.5D), 2D);

    assertThat(hits.cued()).isTrue();
  }

  @Test
  void withoutBloodTrailNothingIsMarked() {
    hits.learn(AbilitySlot.THIRD, 3);

    hits.struck(hits.zombie(2.5D), 2D);

    assertThat(hits.cued()).isFalse();
  }
}
