package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PeriodicDamageTest {
  private final PlayerRef player = mock(PlayerRef.class);
  private double health = 20D;
  private int cooldown = 3;
  private double last = 5D;

  PeriodicDamageTest() {
    when(player.health()).thenAnswer(call -> health);
    when(player.noDamageTicks()).thenAnswer(call -> cooldown);
    when(player.lastHurtAmount()).thenAnswer(call -> last);
    when(player.maxNoDamageTicks()).thenReturn(20);
    doAnswer(call -> cooldown = call.getArgument(0)).when(player).setNoDamageTicks(anyInt());
    doAnswer(call -> last = call.getArgument(0)).when(player).setLastHurtAmount(anyDouble());
  }

  @Test
  void aFreshPulseUsesTheQuietBranchAndKeepsTheOrdinaryCooldown() {
    PeriodicDamage.pulse(player, () -> {
      assertThat(cooldown).isGreaterThan(10);
      assertThat(last).isZero();
      last = 1.5D;
      health -= last;
    });
    assertThat(cooldown).isEqualTo(20);
    assertThat(last).isEqualTo(1.5D);
    verify(player).syncHealthMetadata();
  }

  @Test
  void aPreviousImpactStillProtectsAgainstOverlappingPulses() {
    cooldown = 12;
    PeriodicDamage.pulse(player, () -> {
      assertThat(cooldown).isEqualTo(12);
      assertThat(last).isEqualTo(5D);
    });
    verify(player, never()).setNoDamageTicks(anyInt());
    verify(player, never()).setLastHurtAmount(anyDouble());
    verify(player, never()).syncHealthMetadata();
  }

  @Test
  void aLargerOverlappingPulseStillUpdatesTheOwnersHealth() {
    cooldown = 11;
    PeriodicDamage.pulse(player, () -> {
      health -= 6D - last;
      last = 6D;
    });
    assertThat(cooldown).isEqualTo(11);
    assertThat(last).isEqualTo(6D);
    assertThat(health).isEqualTo(19D);
    verify(player).syncHealthMetadata();
  }

  @Test
  void anAbsorbedPulseNeedsNoHealthPacket() {
    PeriodicDamage.pulse(player, () -> last = 1D);
    assertThat(cooldown).isEqualTo(20);
    verify(player, never()).syncHealthMetadata();
  }

  @Test
  void cancellationAndExceptionsLeaveThePreviousHitIntact() {
    PeriodicDamage.pulse(player, () -> {});
    assertThat(cooldown).isEqualTo(3);
    assertThat(last).isEqualTo(5D);
    assertThatThrownBy(() -> PeriodicDamage.pulse(player, () -> {
      throw new IllegalStateException("damage listener");
    })).isInstanceOf(IllegalStateException.class);
    assertThat(cooldown).isEqualTo(3);
    assertThat(last).isEqualTo(5D);
    verify(player, never()).syncHealthMetadata();
  }

  @Test
  void disabledDamageCooldownStaysDisabled() {
    when(player.maxNoDamageTicks()).thenReturn(0);
    cooldown = 0;
    PeriodicDamage.pulse(player, () -> {
      assertThat(cooldown).isPositive();
      last = 1D;
    });
    assertThat(cooldown).isZero();
  }

  @Test
  void leavesDeathToThePlatform() {
    PeriodicDamage.pulse(player, () -> {
      last = 20D;
      health = 0D;
    });
    verify(player, never()).setHealth(anyDouble());
    verify(player, never()).syncHealthMetadata();
  }

  @Test
  void mobsReceiveTheUnchangedDamageCall() {
    LivingRef mob = mock(LivingRef.class);
    Runnable damage = mock(Runnable.class);
    PeriodicDamage.pulse(mob, damage);
    verify(damage).run();
    verifyNoInteractions(mob);
  }
}
