package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, second ability: Gap Vault jumps lava gaps while sprinting. */
class GapVaultTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingAtATwoBlockLavaGapVaultsIt() {
    learn(1);
    gap(2);

    sprint();

    Vec3 jump = bench.player.velocity();
    assertThat(jump.z()).isCloseTo(0.59D, within(1.0E-9D));
    assertThat(jump.y()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aGapTooWideForTheLevelIsLeftAlone() {
    learn(1);
    gap(3);

    sprint();

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theTopLevelClearsWiderGaps() {
    learn(3);
    gap(4);

    sprint();

    assertThat(bench.player.velocity().z()).isGreaterThan(0.8D);
  }

  private void gap(int width) {
    for (int z = 1; z <= width; z++) {
      bench.world.set(0, SignatureBench.Y - 1, z, "lava");
    }
    bench.world.set(0, SignatureBench.Y - 1, width + 1, "stone");
  }

  private void sprint() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.SECOND, level);
  }
}
