package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.pairs.VanillaAbsorption;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Axes, third ability: Timber Brace grows absorption from logs over air. */
class TimberBraceTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "axes", SkillAxes.class);
    VanillaAbsorption.zeroCeiling(rig.bench.player);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void logsOverAirGrowAStackOfAbsorption() {
    rig.learn(AbilitySlot.THIRD, 3, TimberBrace.class);
    rig.adaptation("axes", AxeBarkHide.class, 1);
    rig.bench.player.setSneaking(true);

    rig.place(0, SignatureBench.Y + 3, 2, "oak_log");
    rig.place(1, SignatureBench.Y + 3, 2, "oak_log");

    assertThat(VanillaAbsorption.kept(rig.bench.player)).isEqualTo(2D);
  }

  @Test
  void logsOnTheGroundGrowNothing() {
    rig.learn(AbilitySlot.THIRD, 3, TimberBrace.class);
    rig.adaptation("axes", AxeBarkHide.class, 1);
    rig.bench.player.setSneaking(true);
    rig.block(0, SignatureBench.Y + 2, 2, "dirt");
    rig.block(1, SignatureBench.Y + 2, 2, "dirt");

    rig.place(0, SignatureBench.Y + 3, 2, "oak_log");
    rig.place(1, SignatureBench.Y + 3, 2, "oak_log");

    assertThat(VanillaAbsorption.kept(rig.bench.player)).isZero();
  }
}
