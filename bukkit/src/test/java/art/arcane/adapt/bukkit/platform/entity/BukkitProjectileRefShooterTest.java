package art.arcane.adapt.bukkit.platform.entity;

import art.arcane.adapt.platform.entity.EntityRef;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Player;
import org.bukkit.projectiles.ProjectileSource;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BukkitProjectileRefShooterTest {
  @Test
  void aPlayerShooterLeavesANoPickupArrowUncollectable() {
    AtomicReference<AbstractArrow.PickupStatus> pickup = new AtomicReference<>(AbstractArrow.PickupStatus.DISALLOWED);
    AbstractArrow arrow = vanillaArrow(pickup);
    Player defender = mock(Player.class);
    EntityRef defenderRef = mock(EntityRef.class);
    when(defenderRef.unwrap()).thenReturn(defender);

    new BukkitProjectileRef(arrow).setShooter(defenderRef);

    assertThat(pickup.get()).isEqualTo(AbstractArrow.PickupStatus.DISALLOWED);
  }

  /** An arrow whose owner change behaves like the game's: a player owner turns DISALLOWED into ALLOWED unless told not to. */
  private static AbstractArrow vanillaArrow(AtomicReference<AbstractArrow.PickupStatus> pickup) {
    AbstractArrow arrow = mock(AbstractArrow.class);
    when(arrow.getPickupStatus()).thenAnswer((InvocationOnMock call) -> pickup.get());
    doAnswer((InvocationOnMock call) -> {
      pickup.set(call.getArgument(0));
      return null;
    }).when(arrow).setPickupStatus(any());
    doAnswer((InvocationOnMock call) -> {
      promote(pickup, call.getArgument(0), true);
      return null;
    }).when(arrow).setShooter(any());
    doAnswer((InvocationOnMock call) -> {
      promote(pickup, call.getArgument(0), call.getArgument(1));
      return null;
    }).when(arrow).setShooter(any(), anyBoolean());
    return arrow;
  }

  private static void promote(AtomicReference<AbstractArrow.PickupStatus> pickup, ProjectileSource shooter, boolean reset) {
    if (reset && shooter instanceof Player && pickup.get() == AbstractArrow.PickupStatus.DISALLOWED) {
      pickup.set(AbstractArrow.PickupStatus.ALLOWED);
    }
  }
}
