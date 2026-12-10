package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.RegisteredListener;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/**
 * The real bridge over the damage translation and Paper's entity-add translation, firing native events the way the
 * server does, for tests of handler pairs outside this package.
 */
public final class DamageBridgeKit implements AutoCloseable {
  private final FakeRefs refs = new FakeRefs();
  private final Plugin plugin = mock(Plugin.class);
  private final BukkitEventBridge bridge;
  private final Player player = mock(Player.class);

  public DamageBridgeKit(AdaptEventBus bus) {
    lenient().when(plugin.isEnabled()).thenReturn(true);
    lenient().when(plugin.getName()).thenReturn("Adapt");
    lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    bridge = new BukkitEventBridge(plugin, bus, List.of(EntityTranslations.DAMAGE, PaperTranslations.ADD_TO_WORLD));
    bridge.start();
  }

  /** The player taking the hits, as handlers see them. */
  public PlayerRef player() {
    return refs.wrap(player, PlayerRef.class);
  }

  /** Fires a zombie's melee hit on the player and returns it once every priority ran. */
  public org.bukkit.event.entity.EntityDamageByEntityEvent hitPlayer(double damage) {
    DamageSource source = mock(DamageSource.class);
    Zombie zombie = mock(Zombie.class);
    lenient().when(source.getCausingEntity()).thenReturn(zombie);
    return fire(new org.bukkit.event.entity.EntityDamageByEntityEvent(zombie, player,
        org.bukkit.event.entity.EntityDamageEvent.DamageCause.ENTITY_ATTACK, source, damage));
  }

  /** Fires {@code count} entity spawns, as an effect that adds display entities to the world does. */
  public void spawnEntities(int count) {
    World world = mock(World.class);
    for (int i = 0; i < count; i++) {
      fire(new com.destroystokyo.paper.event.entity.EntityAddToWorldEvent(mock(Entity.class), world));
    }
  }

  private static <E extends Event> E fire(E event) {
    for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
      try {
        listener.callEvent(event);
      } catch (Exception failure) {
        throw new IllegalStateException(failure);
      }
    }
    return event;
  }

  @Override
  public void close() {
    bridge.stop();
    HandlerList.unregisterAll(plugin);
    refs.close();
  }
}
