package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A masterworked Rift Blink reaches as far as its raised level, not its learned one. */
class RiftBlinkMasterworkReachTest {
  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftBlink blink;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Blinker", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    blink = (RiftBlink) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftBlink.ID);
    profile.getData().getSkillLine("rift").setAdaptation(blink, blink.getMaxLevel());
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedBlinkReachesFartherThanTheLearnedMax() throws Exception {
    double learned = reach();
    profile.getData().addMasterwork(SkillRift.ID);

    assertThat(blink.getActiveLevel(player)).isGreaterThan(blink.getMaxLevel());
    assertThat(reach()).isGreaterThan(learned);
  }

  private double reach() throws Exception {
    Method tuning = RiftBlink.class.getDeclaredMethod("kernelTuning", PlayerRef.class);
    tuning.setAccessible(true);
    return ((MotionTuning) tuning.invoke(blink, player)).scalar(RiftBlinkKernel.DISTANCE, 0D);
  }
}
