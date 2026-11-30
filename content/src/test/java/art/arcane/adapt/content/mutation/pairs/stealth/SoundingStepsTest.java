package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Excavation, third ability: Sounding Steps outlines ore while you sneak. */
class SoundingStepsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    bench.close();
  }

  @Test
  void sneakingOutlinesOreWithinFourBlocks() {
    bench.ability("stealth", "excavation", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "excavation", AbilitySlot.THIRD, SoundingSteps.class)).isNotNull();
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(3, SignatureBench.Y - 1, 0, "iron_ore").set(7, SignatureBench.Y - 1, 0, "gold_ore");

    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));

    assertThat(displays.shown).contains("ore-3:60:0").doesNotContain("ore-7:60:0");
  }

  @Test
  void standingOutlinesNothing() {
    bench.ability("stealth", "excavation", AbilitySlot.THIRD, 3);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(3, SignatureBench.Y - 1, 0, "iron_ore");

    PairTests.move(bench, 0D);

    assertThat(displays.shown).isEmpty();
  }
}
