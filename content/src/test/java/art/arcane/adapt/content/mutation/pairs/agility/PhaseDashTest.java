package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Rift, first ability: Phase Dash passes a dash through a thin wall. */
class PhaseDashTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDashIntoAThinWallComesOutTheFarSide() {
    learn(1);
    bench.world.set(0, SignatureBench.Y, 2, "stone");
    bench.world.set(0, SignatureBench.Y + 1, 2, "stone");

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.location().z()).isGreaterThan(2.5D);
  }

  @Test
  void aWallTooThickStopsThePhase() {
    learn(1);
    for (int z = 2; z <= 3; z++) {
      bench.world.set(0, SignatureBench.Y, z, "stone");
      bench.world.set(0, SignatureBench.Y + 1, z, "stone");
    }

    AgilityParents.sprintJump(bench);
    AgilityParents.leftClickAir(bench);

    assertThat(bench.player.location().z()).isEqualTo(0.5D);
  }

  private void learn(int level) {
    bench.ability("agility", "rift", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }
}
