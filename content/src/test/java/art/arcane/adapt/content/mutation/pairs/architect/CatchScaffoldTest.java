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

/** Architect leading Golemancy, third ability: Catch Scaffold waits for a falling golem. */
class CatchScaffoldTest {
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
  void withNoGolemsNothingIsCaught() {
    CatchScaffold scaffold = rig.learn(AbilitySlot.THIRD, 3, CatchScaffold.class);

    scaffold.onTick();
    rig.bench.advance(2);

    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
  }
}
