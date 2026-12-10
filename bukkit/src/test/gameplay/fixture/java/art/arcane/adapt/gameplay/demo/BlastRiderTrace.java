package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.Map;

/** Records the damage causes and ground transitions of one Blast Rider proof take. */
public final class BlastRiderTrace implements Listener {
    private static final String TNT_TAG = "ag_blast_tnt";
    private static final double EXPLOSION_RADIUS_SQUARED = 24 * 24;
    private final Plugin plugin;
    private final Map<String, Phase> phases = new HashMap<>();
    private Player actor;
    private Phase active;

    public BlastRiderTrace(Plugin plugin) {
        this.plugin = plugin;
    }

    public String command(Player player, String operation) {
        return switch (operation) {
            case "reset" -> {
                stop();
                phases.clear();
                yield "ADAPT_QA DEMO BLAST_TRACE reset";
            }
            case "carry", "landing" -> start(player, operation);
            case "stop" -> {
                stop();
                yield "ADAPT_QA DEMO BLAST_TRACE stopped";
            }
            case "carry-result" -> result("carry");
            case "landing-result" -> result("landing");
            default -> throw new IllegalArgumentException("Unknown Blast Rider trace operation " + operation);
        };
    }

    private String start(Player player, String name) {
        stop();
        actor = player;
        active = new Phase(player.isOnGround());
        phases.put(name, active);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        return "ADAPT_QA DEMO BLAST_TRACE armed " + name;
    }

    private void stop() {
        HandlerList.unregisterAll(this);
        actor = null;
        active = null;
    }

    private String result(String name) {
        Phase phase = phases.get(name);
        return "ADAPT_QA DEMO BLAST_TRACE " + (phase == null ? new JsonObject() : phase.result());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void damageBefore(EntityDamageEvent event) {
        recordDamage(event, "before");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void damageAfter(EntityDamageEvent event) {
        if (!recordDamage(event, "after")) {
            return;
        }
        switch (event.getCause()) {
            case ENTITY_EXPLOSION, BLOCK_EXPLOSION -> active.explosionDamageEvents++;
            case FALL -> {
                active.fallEvents++;
                if (!event.isCancelled()) {
                    active.fallDamage += event.getFinalDamage();
                }
            }
            default -> {
                if (!event.isCancelled() && event.getFinalDamage() > 0) {
                    active.otherDamageEvents++;
                }
            }
        }
    }

    private boolean recordDamage(EntityDamageEvent event, String when) {
        if (!event.getEntity().equals(actor)) {
            return false;
        }
        JsonObject reading = reading("damage", actor.getLocation());
        reading.addProperty("phase", when);
        reading.addProperty("cause", event.getCause().name());
        reading.addProperty("cancelled", event.isCancelled());
        reading.addProperty("damage", event.getDamage());
        reading.addProperty("finalDamage", event.getFinalDamage());
        active.timeline.add(reading);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void explosion(EntityExplodeEvent event) {
        Location at = event.getLocation();
        if (actor == null || !actor.getWorld().equals(at.getWorld())
                || actor.getLocation().distanceSquared(at) > EXPLOSION_RADIUS_SQUARED || event.isCancelled()) {
            return;
        }
        active.explosions++;
        boolean tagged = event.getEntity().getScoreboardTags().contains(TNT_TAG);
        if (tagged) {
            active.taggedExplosions++;
        }
        JsonObject reading = reading("explosion", at);
        reading.addProperty("entity", event.getEntityType().getKey().toString());
        reading.addProperty("tagged", tagged);
        active.timeline.add(reading);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void movement(PlayerMoveEvent event) {
        if (!event.getPlayer().equals(actor) || event.getPlayer().isOnGround() == active.grounded) {
            return;
        }
        active.grounded = actor.isOnGround();
        active.timeline.add(reading("ground", event.getTo()));
    }

    private JsonObject reading(String kind, Location at) {
        JsonObject reading = new JsonObject();
        reading.addProperty("kind", kind);
        reading.addProperty("tick", actor.getWorld().getGameTime());
        reading.addProperty("grounded", actor.isOnGround());
        reading.addProperty("position", at.toVector().toString());
        reading.addProperty("velocity", actor.getVelocity().toString());
        reading.addProperty("fallDistance", actor.getFallDistance());
        reading.addProperty("health", actor.getHealth());
        return reading;
    }

    private static final class Phase {
        private final JsonArray timeline = new JsonArray();
        private boolean grounded;
        private int explosions;
        private int taggedExplosions;
        private int explosionDamageEvents;
        private int otherDamageEvents;
        private int fallEvents;
        private double fallDamage;

        private Phase(boolean grounded) {
            this.grounded = grounded;
        }

        private JsonObject result() {
            JsonObject result = new JsonObject();
            result.addProperty("valid", explosions == 1 && taggedExplosions == 1
                    && explosionDamageEvents == 1 && otherDamageEvents == 0);
            result.addProperty("explosions", explosions);
            result.addProperty("taggedExplosions", taggedExplosions);
            result.addProperty("explosionDamageEvents", explosionDamageEvents);
            result.addProperty("otherDamageEvents", otherDamageEvents);
            result.addProperty("fallEvents", fallEvents);
            result.addProperty("fallDamage", fallDamage);
            result.add("timeline", timeline);
            return result;
        }
    }
}
