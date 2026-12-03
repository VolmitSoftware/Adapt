package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DiscoveryKeenEyeGlimmerTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Looker", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aChestSeenOnEveryScanCountsAsOneGlimmer() {
    DiscoveryKeenEye keenEye = learn();
    keenEye.getConfig().scanIntervalMillis = 0;
    keenEye.getConfig().viewConeCos = -1D;
    world.set(0, 61, 3, "chest");

    for (int scan = 0; scan < 3; scan++) {
      keenEye.onTick();
      adapt.platform().scheduler().advance(1);
    }

    assertThat(profile.getData().getStat("discovery.keen-eye.glimmers")).isEqualTo(1D);
  }

  @Test
  void aRelogDoesNotCountTheSameChestAgain() {
    DiscoveryKeenEye keenEye = learn();
    keenEye.getConfig().scanIntervalMillis = 0;
    keenEye.getConfig().viewConeCos = -1D;
    world.set(0, 61, 3, "chest");
    scan(keenEye);

    adapt.post(new PlayerQuitEvent(player));
    adapt.platform().scheduler().advance(2);
    profile = adapt.join(player);
    scan(keenEye);

    assertThat(profile.getData().getStat("discovery.keen-eye.glimmers")).isEqualTo(1D);
  }

  @Test
  void theRememberedChestsStayWithinTheCap() {
    KeenEyeGlimmers glimmers = new KeenEyeGlimmers();

    assertThat(glimmers.remember("a", 2)).isTrue();
    assertThat(glimmers.remember("b", 2)).isTrue();
    assertThat(glimmers.remember("a", 2)).isFalse();
    assertThat(glimmers.remember("c", 2)).isTrue();
    assertThat(glimmers.size()).isEqualTo(2);
    assertThat(glimmers.remember("a", 2)).as("the oldest is forgotten first").isTrue();
  }

  private void scan(DiscoveryKeenEye keenEye) {
    keenEye.onTick();
    adapt.platform().scheduler().advance(1);
  }

  private DiscoveryKeenEye learn() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof DiscoveryKeenEye keenEye) {
        profile.getData().getSkillLine("discovery").setAdaptation(adaptation, 5);
        return keenEye;
      }
    }
    throw new AssertionError("No keen eye");
  }
}
