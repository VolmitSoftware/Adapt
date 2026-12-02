package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** A pulse left registered by a stopped runtime must not keep the next runtime's pulses on the stopped ticker. */
class AdaptationOwnerPulseRestartTest {
  @TempDir
  Path first;
  @TempDir
  Path second;

  @Test
  void aLeakedPulseOfAStoppedRuntimeDoesNotStopTheNextRuntimesPulses() {
    AdaptationOwnerPulse.Registration leaked;
    TestPlatform before = TestPlatform.builder(first).build();
    try (TestAdapt adapt = TestAdapt.start(before, List.of(SkillAgility.class))) {
      leaked = AdaptationOwnerPulse.register(anyAdaptation(adapt), () -> 1000L, () -> false, (UUID player) -> true,
          (PlayerRef player) -> {
          });
    }

    TestPlatform after = TestPlatform.builder(second).build();
    FakePlayer player = after.player("Pulsed", 0.5D, 64D, 0.5D);
    AtomicInteger pulses = new AtomicInteger();
    try (TestAdapt adapt = TestAdapt.start(after, List.of(SkillAgility.class))) {
      adapt.join(player);
      AdaptationOwnerPulse.Registration live = AdaptationOwnerPulse.register(anyAdaptation(adapt), () -> 1000L,
          () -> true, (UUID id) -> true, (PlayerRef pulsed) -> pulses.incrementAndGet());
      adapt.awaitTicks(() -> pulses.get() > 0, 5_000L);
      live.unregister();
    } finally {
      leaked.unregister();
    }

    assertThat(pulses.get()).isPositive();
  }

  private static SimpleAdaptation<?> anyAdaptation(TestAdapt adapt) {
    Adaptation<?> adaptation = adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().getFirst();
    return (SimpleAdaptation<?>) adaptation;
  }
}
