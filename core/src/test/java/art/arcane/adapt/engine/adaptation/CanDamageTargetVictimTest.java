package art.arcane.adapt.engine.adaptation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Protectors that judge a hit on a player by who the player is (team friendly fire) need the victim. */
class CanDamageTargetVictimTest {
  @TempDir
  Path data;

  @Test
  void aHitOnAPlayerAsksTheProtectorsWithThatPlayerAsTheVictim() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer attacker = platform.player("Attacker", 0.5D, 61D, 0.5D);
    FakePlayer teammate = platform.player("Teammate", 2.5D, 61D, 0.5D);
    @SuppressWarnings("unchecked")
    Adaptation<AdaptationConfig> adaptation = mock(Adaptation.class, CALLS_REAL_METHODS);
    when(adaptation.allows(eq(ProtectionCheck.PVP), any(), any(), any())).thenAnswer(call -> {
      EntityRef victim = call.getArgument(3);
      return victim == null || !victim.uuid().equals(teammate.uuid());
    });

    assertThat(AdaptationRuntimeGuards.canDamageTarget(adaptation, attacker, teammate)).isFalse();
  }

  @Test
  void aSpectatorIsNeverATarget() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakePlayer attacker = platform.player("Attacker", 0.5D, 61D, 0.5D);
    FakePlayer watcher = platform.player("Watcher", 2.5D, 61D, 0.5D);
    @SuppressWarnings("unchecked")
    Adaptation<AdaptationConfig> adaptation = mock(Adaptation.class, CALLS_REAL_METHODS);
    when(adaptation.allows(eq(ProtectionCheck.PVP), any(), any(), any())).thenReturn(true);

    assertThat(AdaptationRuntimeGuards.canDamageTarget(adaptation, attacker, watcher)).isTrue();
    watcher.setGameMode(GameMode.SPECTATOR);

    assertThat(AdaptationRuntimeGuards.canDamageTarget(adaptation, attacker, watcher)).isFalse();
  }
}
