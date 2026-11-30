package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRanged;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Ranged, second ability: Sliding Draw keeps a slide going while drawing. */
class SlidingDrawTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void drawingKeepsTheSlidePastItsEnd() {
    learn(1);
    bench.player.setActiveItem(FakeItem.of("bow"));

    slideThenStop();

    assertThat(bench.player.velocity().z()).isGreaterThan(0.1D);
  }

  @Test
  void withoutADrawTheSlideEndsPlain() {
    learn(3);

    slideThenStop();

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private void slideThenStop() {
    AgilityParents.slide(bench);
    bench.advance(5);
    AgilityMoves.slipstream().slide.stop(bench.player);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);
  }

  private void learn(int level) {
    bench.ability("agility", "ranged", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
