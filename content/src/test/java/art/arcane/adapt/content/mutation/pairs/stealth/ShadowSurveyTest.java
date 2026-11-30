package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.value.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Discovery, first ability: Shadow Survey shows chests and spawners while melded. */
class ShadowSurveyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    bench.close();
  }

  @Test
  void meldedYouSeeTheChestsAroundYou() {
    bench.ability("stealth", "discovery", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "discovery", AbilitySlot.FIRST, ShadowSurvey.class)).isNotNull();
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(5, SignatureBench.Y, 0, "chest").blockEntity(new BlockPos(5, SignatureBench.Y, 0));
    PairTests.meld(bench);

    PairTests.move(bench, 0D);

    assertThat(displays.shown).contains("cache-5:61:0");
  }

  @Test
  void seenYouSeeNoChests() {
    bench.ability("stealth", "discovery", AbilitySlot.FIRST, 3);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    bench.world.set(5, SignatureBench.Y, 0, "chest").blockEntity(new BlockPos(5, SignatureBench.Y, 0));
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(displays.shown).isEmpty();
  }
}
