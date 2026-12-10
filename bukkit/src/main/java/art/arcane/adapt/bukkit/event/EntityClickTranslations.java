package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.util.common.compat.PaperApi;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.LongSupplier;

/**
 * Entity right clicks. Where the positioned click event shares the plain event's handler list (Paper, Spigot 26.1.2
 * and newer) the plain translation sees both classes. Where it keeps a list of its own (Spigot 26.1 and older APIs)
 * it is translated as well, and as {@code EntityInteractClicks} does on mod loaders, a plain event that completes the
 * same click (same entity and hand, within a tick) is not posted again: it takes the positioned click's cancel.
 */
final class EntityClickTranslations {
  private EntityClickTranslations() {
  }

  static List<Translation<?>> all() {
    return of(PlayerInteractAtEntityEvent.class, () -> PaperApi.currentTick(Bukkit.getServer()));
  }

  static List<Translation<?>> of(Class<? extends PlayerInteractAtEntityEvent> positioned, LongSupplier ticks) {
    if (BukkitEventBridge.handlerList(positioned)
        == BukkitEventBridge.handlerList(org.bukkit.event.player.PlayerInteractEntityEvent.class)) {
      return List.of(PlayerTranslations.INTERACT_ENTITY);
    }
    Clicks clicks = new Clicks(ticks);
    return List.of(plain(clicks), positioned(positioned, clicks));
  }

  private static Translation<org.bukkit.event.player.PlayerInteractEntityEvent> plain(Clicks clicks) {
    return BukkitTranslations.simple(org.bukkit.event.player.PlayerInteractEntityEvent.class,
        PlayerInteractEntityEvent.class, (org.bukkit.event.player.PlayerInteractEntityEvent event, Translation.Poster poster) -> {
          PlayerInteractAtEntityEvent completed = clicks.completedBy(event);
          if (completed == null) {
            PlayerTranslations.bridgeEntityClick(event, poster);
          } else if (completed.isCancelled()) {
            event.setCancelled(true);
          }
        });
  }

  private static <P extends PlayerInteractAtEntityEvent> Translation<P> positioned(Class<P> type, Clicks clicks) {
    return BukkitTranslations.simple(type, PlayerInteractEntityEvent.class, (P event, Translation.Poster poster) -> {
      clicks.positioned(event);
      PlayerTranslations.bridgeEntityClick(event, poster);
    });
  }

  /** The last positioned click of each player, and the plain event that completed it. */
  static final class Clicks {
    private final Map<Player, Click> last = Collections.synchronizedMap(new WeakHashMap<>());
    private final LongSupplier ticks;

    Clicks(LongSupplier ticks) {
      this.ticks = ticks;
    }

    /** Remembers the click; the bridge calls this once per priority for the same event. */
    void positioned(PlayerInteractAtEntityEvent event) {
      Click current = last.get(event.getPlayer());
      if (current == null || current.positioned() != event) {
        last.put(event.getPlayer(), new Click(event, event.getRightClicked().getUniqueId(), event.getHand(),
            ticks.getAsLong(), null));
      }
    }

    /** The positioned click {@code plain} completes, or null when it is a click of its own. */
    PlayerInteractAtEntityEvent completedBy(org.bukkit.event.player.PlayerInteractEntityEvent plain) {
      synchronized (last) {
        Click click = last.get(plain.getPlayer());
        if (click == null) {
          return null;
        }
        if (click.plain() == plain) {
          return click.positioned();
        }
        if (click.plain() != null || !click.entity().equals(plain.getRightClicked().getUniqueId())
            || click.hand() != plain.getHand() || ticks.getAsLong() - click.tick() > 1L) {
          return null;
        }
        last.put(plain.getPlayer(), new Click(click.positioned(), click.entity(), click.hand(), click.tick(), plain));
        return click.positioned();
      }
    }
  }

  private record Click(PlayerInteractAtEntityEvent positioned, UUID entity, EquipmentSlot hand, long tick,
                       org.bukkit.event.player.PlayerInteractEntityEvent plain) {
  }
}
