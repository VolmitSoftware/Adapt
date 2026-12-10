package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.gameplay.AdaptGameplayFixture;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * {@code proof golem <player> events on|read|off}: the server tick of every entity interact, item use, sneak toggle and
 * window open or close of one player, in arrival order, so a lane can see which tick a gesture's events land on.
 */
final class ProofEventTrace {
    private static final int LIMIT = 256;
    private static final Map<UUID, List<JsonObject>> TRACES = new ConcurrentHashMap<>();
    private static Listener listener;

    private ProofEventTrace() {
    }

    static JsonObject run(Player actor, String action) {
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.addProperty("tick", ProofProbe.tick(actor));
        switch (action) {
            case "on" -> {
                ensureListener();
                TRACES.put(actor.getUniqueId(), new CopyOnWriteArrayList<>());
            }
            case "read" -> {
                List<JsonObject> trace = TRACES.get(actor.getUniqueId());
                JsonArray events = new JsonArray();
                if (trace != null) {
                    trace.forEach(events::add);
                }
                result.addProperty("watching", trace != null);
                result.add("events", events);
            }
            case "off" -> TRACES.remove(actor.getUniqueId());
            default -> throw new IllegalArgumentException("proof events takes on, read or off, not " + action);
        }
        return result;
    }

    private static synchronized void ensureListener() {
        if (listener == null) {
            listener = new TraceListener();
            Bukkit.getPluginManager().registerEvents(listener, JavaPlugin.getPlugin(AdaptGameplayFixture.class));
        }
    }

    private static void record(Player player, String kind, Event event, JsonObject entry) {
        List<JsonObject> trace = TRACES.get(player.getUniqueId());
        if (trace == null || trace.size() >= LIMIT) {
            return;
        }
        entry.addProperty("tick", ProofProbe.tick(player));
        entry.addProperty("kind", kind);
        entry.addProperty("sneaking", player.isSneaking());
        entry.addProperty("held", player.getInventory().getItemInMainHand().getType().name());
        entry.addProperty("openWindow", player.getOpenInventory().getType().name());
        if (event instanceof Cancellable cancellable) {
            entry.addProperty("cancelled", cancellable.isCancelled());
        }
        trace.add(entry);
    }

    private static String hand(EquipmentSlot slot) {
        return slot == null ? null : slot.name();
    }

    private static final class TraceListener implements Listener {
        @EventHandler(priority = EventPriority.MONITOR)
        public void entity(PlayerInteractEntityEvent event) {
            if (event instanceof PlayerInteractAtEntityEvent) {
                return;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("hand", hand(event.getHand()));
            entry.addProperty("entity", event.getRightClicked().getType().name());
            record(event.getPlayer(), "interactEntity", event, entry);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void entityAt(PlayerInteractAtEntityEvent event) {
            JsonObject entry = new JsonObject();
            entry.addProperty("hand", hand(event.getHand()));
            entry.addProperty("entity", event.getRightClicked().getType().name());
            record(event.getPlayer(), "interactAtEntity", event, entry);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void use(PlayerInteractEvent event) {
            JsonObject entry = new JsonObject();
            entry.addProperty("hand", hand(event.getHand()));
            entry.addProperty("action", event.getAction().name());
            entry.addProperty("useItem", event.useItemInHand().name());
            entry.addProperty("item", event.getItem() == null ? null : event.getItem().getType().name());
            record(event.getPlayer(), "interact", event, entry);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void sneak(PlayerToggleSneakEvent event) {
            JsonObject entry = new JsonObject();
            entry.addProperty("to", event.isSneaking());
            record(event.getPlayer(), "sneak", event, entry);
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void opened(InventoryOpenEvent event) {
            if (event.getPlayer() instanceof Player player) {
                JsonObject entry = new JsonObject();
                entry.addProperty("window", event.getView().getType().name());
                entry.addProperty("size", event.getView().getTopInventory().getSize());
                record(player, "open", event, entry);
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void closed(InventoryCloseEvent event) {
            if (event.getPlayer() instanceof Player player) {
                JsonObject entry = new JsonObject();
                entry.addProperty("window", event.getView().getType().name());
                record(player, "close", event, entry);
            }
        }
    }
}
