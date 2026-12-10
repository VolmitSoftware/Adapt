package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSeaborne;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Seaborne, first ability: Skipping Stone skips a slide across water. */
class SkippingStoneTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSeaborne.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideOntoWaterSkipsAndEndsInDolphinsGrace() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "water");

    AgilityParents.slide(bench);
    assertThat(bench.player.velocity().y()).isGreaterThan(0D);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    bench.advance(1);

    assertThat(bench.player.hasEffect(Id.minecraft("dolphins_grace"))).isTrue();
  }

  @Test
  void aSlideOnLandStaysOnLand() {
    learn(3);

    AgilityParents.slide(bench);

    assertThat(bench.player.velocity().y()).isLessThan(0D);
  }

  @Test
  void theSkipEndsAfterTheBlocksTheClientCoveredThoughTheServerHoldsNoStride() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "water");
    bench.player.setMovement(new Vec3(1D, 0D, 0D));
    AgilityParents.slide(bench);
    bench.player.setVelocity(Vec3.ZERO);

    bench.advance(5);

    assertThat(bench.player.hasEffect(Id.minecraft("dolphins_grace"))).isTrue();
  }

  private void learn(int level) {
    bench.ability("agility", "seaborne", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
