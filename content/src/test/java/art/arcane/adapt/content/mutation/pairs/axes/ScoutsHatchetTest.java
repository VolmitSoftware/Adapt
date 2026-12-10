package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.client.server.hud.ClientHud;
import art.arcane.adapt.client.server.hud.RecordingHudLink;
import art.arcane.adapt.client.server.hud.RecordingHudPort;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.notification.AdaptHud;
import art.arcane.adapt.engine.notification.HudPort;
import art.arcane.adapt.engine.notification.HudSegment;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Discovery, second ability: Scout's Hatchet pins a struck creature's readout. */
class ScoutsHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aHitShowsTheReadoutAndKeepsItUp() {
    axes.bench.ability("axes", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 10.5D);

    axes.land(axes.thrown("iron_axe"), zombie);
    int shown = axes.bench.player.actionBars().size();
    axes.bench.advance(40);

    assertThat(shown).isEqualTo(1);
    assertThat(axes.bench.player.actionBars().size()).isGreaterThan(shown);
    assertThat(axes.bench.player.actionBars().get(0)).contains("10 S");
  }

  @Test
  void theReadoutIsOneHudStatusLineNotRawActionBarText() {
    RecordingHudPort port = new RecordingHudPort();
    AdaptPorts.install(HudPort.class, port);
    ClientHud.install(new RecordingHudLink());
    AdaptHud.start();
    try {
      axes.bench.ability("axes", "discovery", AbilitySlot.SECOND, 1);
      FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 10.5D);

      axes.land(axes.thrown("iron_axe"), zombie);
      axes.bench.advance(40);

      assertThat(port.published()).hasSizeGreaterThan(1)
          .allSatisfy((HudSegment segment) -> assertThat(segment.purpose()).startsWith("adapt:status:"))
          .extracting(HudSegment::purpose).containsOnly(port.published().get(0).purpose());
      assertThat(port.published().get(0).text()).contains("10 S");
      assertThat(axes.bench.player.actionBars()).isEmpty();
    } finally {
      AdaptHud.stop();
      ClientHud.uninstall();
      AdaptPorts.uninstall(HudPort.class);
    }
  }

  @Test
  void aFarHitNeedsAHigherLevel() {
    axes.bench.ability("axes", "discovery", AbilitySlot.SECOND, 1);
    FakeLiving far = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 20.5D);

    axes.land(axes.thrown("iron_axe"), far);

    assertThat(axes.bench.player.actionBars()).isEmpty();
  }

  @Test
  void directionsFollowTheCompass() {
    assertThat(ScoutsHatchet.direction(new Vec3(0D, 0D, 5D))).isEqualTo("S");
    assertThat(ScoutsHatchet.direction(new Vec3(5D, 0D, 0D))).isEqualTo("E");
    assertThat(ScoutsHatchet.direction(new Vec3(-5D, 0D, -5D))).isEqualTo("NW");
  }
}
