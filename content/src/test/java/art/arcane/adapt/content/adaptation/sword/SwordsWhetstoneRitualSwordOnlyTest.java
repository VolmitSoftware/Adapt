package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SwordsWhetstoneRitualSwordOnlyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private SwordsWhetstoneRitual ritual;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class));
    ritual = (SwordsWhetstoneRitual) bench.registry.getAdaptation(SwordsWhetstoneRitual.ID);
    bench.profile.getData().getSkillLine("swords").setAdaptation(ritual, 1);
    ritual.sharpen(bench.player, 3D, 600);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSharpenedSwordHitsHarder() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(hit()).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void anAxeGainsNothingFromTheRitual() {
    bench.player.holding(FakeItem.tool("netherite_axe", 2031));

    assertThat(hit()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void relearningTheRitualDoesNotRestoreTheOldBladeOrResetItsCooldown() {
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    ritual.sharpUntil.put(bench.player.uuid(), System.currentTimeMillis() + 30_000L);
    ritual.ritualCooldown.mark(bench.player.uuid(), 30_000L);
    assertThat(ritual.sharpened(bench.player)).isTrue();

    bench.profile.getData().getSkillLine("swords").setAdaptation(ritual, 0);
    bench.profile.getData().getSkillLine("swords").setAdaptation(ritual, 1);

    assertThat(ritual.sharpened(bench.player)).isFalse();
    assertThat(ritual.ritualCooldown.isReady(bench.player.uuid(), 30_000L)).isFalse();
    assertThat(hit()).isCloseTo(2D, within(1.0E-9D));
  }

  private double hit() {
    return bench.kit.hit(bench.player, MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D), 2D, false).damage();
  }
}
