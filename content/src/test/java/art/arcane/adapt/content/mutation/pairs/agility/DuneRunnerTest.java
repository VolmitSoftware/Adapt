package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeMod;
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
  }

  @Test
  void sprintingOnStoneAddsNothing() {
    learn(3);
    bench.world.set(0, SignatureBench.Y - 1, 0, "stone");
    partRamp();

    AgilityParents.move(bench);

    assertThat(extra()).isZero();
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
