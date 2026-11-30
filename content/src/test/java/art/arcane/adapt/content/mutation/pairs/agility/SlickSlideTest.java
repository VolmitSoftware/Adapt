package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Kinetics, second ability: Slick Slide holds a slide's speed past its end. */
class SlickSlideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSlideKeepsItsSpeedPastItsEnd() {
    learn(1);
    assertThat(bench.handler("agility", "kinetics", AbilitySlot.SECOND, SlickSlide.class)).isNotNull();

    slideFor(18);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isCloseTo(0.6D, within(1.0E-6D));
  }

  @Test
  void theCarryEndsAfterHalfTheSlideAgainAtTheFirstLevel() {
    learn(1);

    slideFor(18);
    bench.advance(12);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);

    assertThat(bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theTopLevelCarriesLonger() {
    learn(3);

    slideFor(18);
    bench.advance(20);
    bench.player.setVelocity(Vec3.ZERO);
    bench.advance(1);

    assertThat(bench.player.velocity().z()).isGreaterThan(0D);
  }

  private void slideFor(int ticks) {
    AgilityParents.slide(bench);
    assertThat(AgilityMoves.sliding(bench.player)).isTrue();
    bench.advance(ticks);
    AgilityMoves.slipstream().slide.stop(bench.player);
  }

  private void learn(int level) {
    bench.ability("agility", "kinetics", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
