package art.arcane.adapt.bukkit.platform;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Vec3;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BukkitPlayerMovementTest {
  private final BukkitPlatform.Lifecycle lifecycle = new BukkitPlatform.Lifecycle();
  private World world;
  private Player player;
  private PlayerRef ref;

  @BeforeEach
  void setUp() {
    world = mock(World.class);
    player = mock(Player.class);
    when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    when(player.getName()).thenReturn("Walker");
    when(player.getType()).thenReturn(EntityType.PLAYER);
    when(player.getWorld()).thenReturn(world);
    when(player.getVelocity()).thenReturn(new Vector(0D, -0.0784D, 0D));
    ref = BukkitRefs.player(player);
  }

  @AfterEach
  void tearDown() {
    BukkitRefs.clear();
  }

  @Test
  void walkingPlayerMovesByTheReportedStepWhileItsVelocityStaysAtRest() {
    when(world.getGameTime()).thenReturn(100L);

    lifecycle.on(new PlayerMoveEvent(player, at(0D, 64D, 0D), at(0.2D, 64D, 0.1D)));

    assertThat(ref.movement()).isEqualTo(new Vec3(0.2D, 0D, 0.1D));
  }

  @Test
  void movementHoldsForTheNextTickThenStops() {
    when(world.getGameTime()).thenReturn(100L);
    lifecycle.on(new PlayerMoveEvent(player, at(0D, 64D, 0D), at(0.2D, 64D, 0D)));

    when(world.getGameTime()).thenReturn(101L);
    assertThat(ref.movement()).isEqualTo(new Vec3(0.2D, 0D, 0D));

    when(world.getGameTime()).thenReturn(102L);
    assertThat(ref.movement()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void aLaterStepReplacesTheEarlierOne() {
    when(world.getGameTime()).thenReturn(100L);
    lifecycle.on(new PlayerMoveEvent(player, at(0D, 64D, 0D), at(0.2D, 64D, 0D)));
    lifecycle.on(new PlayerMoveEvent(player, at(0.2D, 64D, 0D), at(0.3D, 64D, 0D)));

    assertThat(ref.movement().x()).isCloseTo(0.1D, offset(1.0E-9D));
  }

  @Test
  void teleportClearsMovement() {
    when(world.getGameTime()).thenReturn(100L);
    lifecycle.on(new PlayerMoveEvent(player, at(0D, 64D, 0D), at(0.2D, 64D, 0D)));

    lifecycle.on(new PlayerTeleportEvent(player, at(0.2D, 64D, 0D), at(500D, 70D, 500D)));

    assertThat(ref.movement()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void cancelledMoveIsNotCounted() {
    when(world.getGameTime()).thenReturn(100L);
    PlayerMoveEvent cancelled = new PlayerMoveEvent(player, at(0D, 64D, 0D), at(0.2D, 64D, 0D));
    cancelled.setCancelled(true);

    lifecycle.on(cancelled);

    assertThat(ref.movement()).isEqualTo(Vec3.ZERO);
  }

  private Location at(double x, double y, double z) {
    return new Location(world, x, y, z);
  }
}
