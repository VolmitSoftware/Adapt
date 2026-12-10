package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.mutation.pairs.rift.RiftGateTimings;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import com.google.gson.JsonObject;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Watches a player's Rift Gate channel tick by tick on the player's own thread, so a case can read the effects the
 * channel holds and the ones left on arrival without timing its own snapshots against the channel's clock.
 * {@code channel <player> arm} starts a watch of {@link #WATCH_TICKS}; {@code channel <player> read} stops it and
 * replies with what it saw.
 */
final class ProofChannels {
    static final int WATCH_TICKS = 400;
    private static final Map<UUID, Watch> WATCHES = new ConcurrentHashMap<>();

    private ProofChannels() {
    }

    static JsonObject run(Player actor, String mode) {
        return switch (mode) {
            case "arm" -> arm(actor);
            case "read" -> read(actor);
            default -> throw new IllegalArgumentException("proof channel takes arm or read, not " + mode);
        };
    }

    private static JsonObject arm(Player actor) {
        PlayerRef ref = BukkitRefs.player(actor);
        Watch watch = new Watch();
        Watch old = WATCHES.put(actor.getUniqueId(), watch);
        if (old != null) {
            old.stop();
        }
        watch.handle = Tasks.repeatEntity(ref, () -> watch.sample(ref), 0, 1, watch::stop);
        JsonObject result = new JsonObject();
        result.addProperty("ok", watch.handle != null);
        result.addProperty("armed", watch.handle != null);
        return result;
    }

    private static JsonObject read(Player actor) {
        Watch watch = WATCHES.remove(actor.getUniqueId());
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        result.addProperty("armed", watch != null);
        if (watch == null) {
            return result;
        }
        watch.stop();
        synchronized (watch) {
            result.addProperty("sampledTicks", watch.ticks);
            result.addProperty("channelTicks", watch.channelTicks);
            result.addProperty("ended", watch.ended);
            result.add("during", watch.during.deepCopy());
            result.add("arrival", watch.arrival == null ? new JsonObject() : watch.arrival.deepCopy());
        }
        return result;
    }

    private static final class Watch {
        private volatile TaskHandle handle;
        private int ticks;
        private int channelTicks;
        private boolean ended;
        /** Each effect seen while the channel ran, with the most ticks it had left. */
        private final JsonObject during = new JsonObject();
        /** The effects on the first tick after the channel ended, by id with ticks left. */
        private JsonObject arrival;

        synchronized void sample(PlayerRef player) {
            if (ended || ++ticks > WATCH_TICKS) {
                stop();
                return;
            }
            boolean channeling = RiftGateTimings.channel(player) != null;
            if (channeling) {
                channelTicks++;
                for (EffectInstance effect : player.effects()) {
                    String id = effect.type().toString();
                    if (!during.has(id) || during.get(id).getAsInt() < effect.durationTicks()) {
                        during.addProperty(id, effect.durationTicks());
                    }
                }
            } else if (channelTicks > 0) {
                arrival = new JsonObject();
                for (EffectInstance effect : player.effects()) {
                    arrival.addProperty(effect.type().toString(), effect.durationTicks());
                }
                ended = true;
                stop();
            }
        }

        void stop() {
            TaskHandle running = handle;
            if (running != null) {
                running.cancel();
            }
        }
    }
}
