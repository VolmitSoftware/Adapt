package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MountImpulseTest {
  private final PlayerRef rider = mock(PlayerRef.class);
  private final EntityRef horse = mock(EntityRef.class);

  @Test
  void aSteeredHorseKeepsTheSpeedItsRiderReports() {
    when(rider.movement()).thenReturn(new Vec3(0D, 0D, 0.5D));
    when(horse.isOnGround()).thenReturn(true);
    when(rider.sendMountMotion(eq(horse), any(Vec3.class))).thenReturn(true);

    MountImpulse.apply(rider, horse, (Vec3 motion) -> motion.withY(0.8D));

    ArgumentCaptor<Vec3> sent = ArgumentCaptor.forClass(Vec3.class);
    verify(rider).sendMountMotion(eq(horse), sent.capture());
    assertThat(sent.getValue().y()).isEqualTo(0.8D);
    assertThat(sent.getValue().z()).isCloseTo(0.273D, within(1.0E-9D));
    verify(horse, never()).setVelocity(any(Vec3.class));
  }

  @Test
  void aMountTheServerMovesIsPushedFromItsOwnVelocity() {
    when(rider.movement()).thenReturn(Vec3.ZERO);
    when(horse.velocity()).thenReturn(new Vec3(0.2D, 0D, 0D));

    MountImpulse.apply(rider, horse, (Vec3 motion) -> motion.add(new Vec3(0.1D, 0D, 0D)));

    ArgumentCaptor<Vec3> pushed = ArgumentCaptor.forClass(Vec3.class);
    verify(horse).setVelocity(pushed.capture());
    assertThat(pushed.getValue().x()).isCloseTo(0.3D, within(1.0E-9D));
  }
}
