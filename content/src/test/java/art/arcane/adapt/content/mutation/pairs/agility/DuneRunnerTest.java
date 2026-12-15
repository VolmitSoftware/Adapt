package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillExcavation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Excavation, second ability: Dune Runner speeds the run on soft ground. */
class DuneRunnerTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sprintingOnSandAddsToTheRun() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "sand");
    partRamp();

    AgilityParents.move(bench);

    assertThat(extra()).isGreaterThan(0D);
    bench.renderMutationGesture();
    assertThat(bench.platform.fx().particles()).filteredOn(p -> p.spec().equals(
        Particles.dustTransition(Rgb.of(0x55FF55), Rgb.of(0xFFFF55), 0.48F)))
        .hasSize(3).allMatch(p -> bench.player.equals(p.viewer()));
  }

  @Test
  void aSecondSprintOnSandLandsAgain() {
    learn(1);
    bench.world.set(0, SignatureBench.Y - 1, 0, "sand");
    partRamp();
    AgilityParents.move(bench);
    int first = clouds();
    bench.player.setSprinting(false);
    AgilityParents.move(bench);
    bench.advance(10);

    partRamp();
    AgilityParents.move(bench);

    assertThat(first).isPositive();
    assertThat(clouds()).isGreaterThan(first);
  }

  @Test
  void sprintingOnStoneAddsNothing() {
    learn(3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    partRamp();

    AgilityParents.move(bench);

    assertThat(extra()).isZero();
  }

  private int clouds() {
    int count = 0;
    for (RecordingFx.Particle particle : bench.platform.fx().particles()) {
      count += particle.spec().equals(Particles.CLOUD) && particle.count() == 4 ? 1 : 0;
    }
    return count;
  }

  private void partRamp() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    Slipstream stream = AgilityMoves.slipstream();
    stream.runRamp.update(bench.player, stream.ramp(1), 1_000L);
    stream.runRamp.update(bench.player, stream.ramp(1), 3_000L);
  }

  private double extra() {
    DuneRunner runner = bench.handler("agility", "excavation", AbilitySlot.SECOND, DuneRunner.class);
    AttributeMod mod = bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(runner.getId().toString(), "dune-runner"));
    return mod == null ? 0D : mod.amount();
  }

  private void learn(int level) {
    bench.ability("agility", "excavation", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
