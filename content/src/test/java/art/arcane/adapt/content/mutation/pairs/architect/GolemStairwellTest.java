package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.api.mutation.AbilitySlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Golemancy, second ability: Golem Stairwell rides golems on your elevators. */
class GolemStairwellTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "golemancy", SkillGolemancy.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void elevatorsYouDidNotPlaceAreNeverRidden() {
    GolemStairwell stairwell = rig.learn(AbilitySlot.SECOND, 3, GolemStairwell.class);
    rig.place(0, SignatureBench.Y - 1, 4, "note_block");

    stairwell.onTick();
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isEmpty();
  }
}
