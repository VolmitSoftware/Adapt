package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillHerbalism;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Herbalism, third ability: Well Fed Stride speeds the run on a full stomach. */
class WellFedStrideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aFullStomachAddsToTheRun() {
    learn(1);
    bench.player.setFoodLevel(20);
    partRamp();

    AgilityParents.move(bench);

    assertThat(extra()).isGreaterThan(0D);
  }

  @Test
  void aSecondFedSprintLandsAgain() {
    learn(1);
    bench.player.setFoodLevel(20);
    partRamp();
    AgilityParents.move(bench);
    int first = sparks();
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
    bench.advance(10);

    partRamp();
    AgilityParents.move(bench);

    assertThat(first).isPositive();
    assertThat(sparks()).isGreaterThan(first);
  }

  @Test
  void aHungryRunnerGetsNothing() {
    learn(3);
    bench.player.setFoodLevel(10);
    partRamp();

    AgilityParents.move(bench);

    assertThat(extra()).isZero();
  }

  private int sparks() {
    int count = 0;
    for (RecordingFx.Particle particle : bench.platform.fx().particles()) {
      count += particle.spec().equals(Particles.HAPPY_VILLAGER) ? 1 : 0;
    }
    return count;
  }

  private void partRamp() {
    bench.player.setSprinting(true);
    Slipstream stream = AgilityMoves.slipstream();
    stream.runRamp.update(bench.player, stream.ramp(1), 1_000L);
    stream.runRamp.update(bench.player, stream.ramp(1), 3_000L);
  }

  private double extra() {
    WellFedStride stride = bench.handler("agility", "herbalism", AbilitySlot.THIRD, WellFedStride.class);
    AttributeMod mod = bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(stride.getId().toString(), "well-fed-stride"));
    return mod == null ? 0D : mod.amount();
  }

  private void learn(int level) {
    bench.ability("agility", "herbalism", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
