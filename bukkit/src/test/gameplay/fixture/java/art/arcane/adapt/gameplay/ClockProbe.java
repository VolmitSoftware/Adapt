package art.arcane.adapt.gameplay;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.platform.entity.EntityRef;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Cow;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

final class ClockProbe {
    private static final List<Integer> INTERVALS = List.of(50, 97, 100, 250);
    private static final int CADENCE_TICKS = 200;
    private static final int RETIREMENT_TICKS = 8;
    private final Plugin plugin;
    private Cadence cadence;
    private Motion motion;

    ClockProbe(Plugin plugin) {
        this.plugin = plugin;
    }

    synchronized JsonObject execute(String[] args) {
        if (args.length == 3 && args[1].equals("report")) {
            if (cadence != null) {
                return cadence.report();
            }
            if (motion != null) {
                return motion.report();
            }
            throw new IllegalStateException("No clock probe has started");
        }
        if (args.length < 4) {
            throw new IllegalArgumentException("Clock probe needs a mode, player and response token");
        }
        Player player = Bukkit.getPlayerExact(args[2]);
        if (player == null || player.isOp()) {
            throw new IllegalArgumentException("Clock probe needs an online ordinary player");
        }
        if (args[1].equals("cadence") && args.length == 4) {
            close();
            cadence = new Cadence();
            cadence.start(player);
        } else if (args[1].equals("draw") && args.length == 4) {
            close();
            motion = new Motion(false, Impulses.NONE, false, 135);
            motion.start(player);
        } else if (args[1].equals("bomb") && args.length == 6) {
            Impulses impulses = Impulses.valueOf(args[3]);
            boolean control = switch (args[4]) {
                case "control" -> true;
                case "learned" -> false;
                default -> throw new IllegalArgumentException("Clock probe bomb phase must be learned or control");
            };
            close();
            motion = new Motion(true, impulses, control, 155);
            motion.start(player);
        } else {
            throw new IllegalArgumentException("Unknown clock probe mode " + args[1]);
        }
        JsonObject response = new JsonObject();
        response.addProperty("started", true);
        return response;
    }

    synchronized void close() {
        if (cadence != null) {
            cadence.close();
            cadence = null;
        }
        if (motion != null) {
            motion.close();
            motion = null;
        }
    }

    private final class Cadence {
        private final long started = System.nanoTime();
        private final AtomicInteger globalTicks = new AtomicInteger();
        private final List<Long> reference = new ArrayList<>();
        private final List<Callback> callbacks = new ArrayList<>();
        private ScheduledTask tickTask;

        synchronized void start(Player player) {
            for (int interval : INTERVALS) {
                callbacks.add(new Callback(interval, null, "global"));
                callbacks.add(new Callback(interval, player, "owner"));
            }
            tickTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, task -> {
                int tick = globalTicks.incrementAndGet();
                synchronized (this) {
                    reference.add(System.nanoTime() - started);
                }
                if (tick == CADENCE_TICKS) {
                    callbacks.forEach(TickedObject::unregister);
                }
                if (tick >= CADENCE_TICKS + RETIREMENT_TICKS) {
                    task.cancel();
                }
            }, 1L, 1L);
            callbacks.forEach(TickedObject::activateRuntime);
        }

        synchronized JsonObject report() {
            JsonObject result = new JsonObject();
            result.addProperty("done", globalTicks.get() >= CADENCE_TICKS + RETIREMENT_TICKS);
            result.addProperty("retirementTick", CADENCE_TICKS);
            JsonArray ticks = new JsonArray();
            reference.forEach(ticks::add);
            result.add("referenceNanos", ticks);
            JsonArray series = new JsonArray();
            callbacks.stream().map(Callback::report).forEach(series::add);
            result.add("callbacks", series);
            return result;
        }

        void close() {
            callbacks.forEach(TickedObject::unregister);
            if (tickTask != null) {
                tickTask.cancel();
            }
        }

        private final class Callback extends TickedObject {
            private final Player player;
            private final EntityRef owner;
            private final String mode;
            private final int interval;
            private final JsonArray samples = new JsonArray();

            private Callback(int interval, Player player, String mode) {
                super("proof", UUID.randomUUID().toString(), interval, false, true);
                this.player = player;
                this.owner = player == null ? null : BukkitRefs.player(player);
                this.interval = interval;
                this.mode = mode;
            }

            @Override
            protected EntityRef getTickOwner() {
                return owner;
            }

            @Override
            public void onTick() {
                int tick = globalTicks.get();
                boolean owns = player == null || PaperFallback.ownsEntity(player);
                JsonArray sample = new JsonArray();
                sample.add(System.nanoTime() - started);
                sample.add(tick);
                sample.add(getLastTick());
                sample.add(player != null && owns ? player.getTicksLived() : -1);
                sample.add(owns);
                sample.add(Thread.currentThread().getName());
                synchronized (Cadence.this) {
                    samples.add(sample);
                }
            }

            JsonObject report() {
                JsonObject summary = new JsonObject();
                summary.addProperty("mode", mode);
                summary.addProperty("intervalMs", interval);
                summary.add("samples", samples.deepCopy());
                return summary;
            }
        }
    }

    enum Impulses {
        NONE(0, 0),
        SINGLE(1, 0.75),
        SERIES(8, 0.5),
        CAP(8, 3.2);

        private final int count;
        private final double velocity;

        Impulses(int count, double velocity) {
            this.count = count;
            this.velocity = velocity;
        }

        double atTick(int sinceAnchor) {
            return sinceAnchor >= 2 && sinceAnchor < 2 + count ? velocity : 0;
        }
    }

    private final class Motion {
        private final long started = System.nanoTime();
        private final JsonArray samples = new JsonArray();
        private final boolean bomb;
        private final Impulses impulses;
        private final boolean control;
        private final int duration;
        private volatile ScheduledTask task;
        private Mob target;
        private int anchor = -1;
        private String error;
        private boolean done;

        private Motion(boolean bomb, Impulses impulses, boolean control, int duration) {
            this.bomb = bomb;
            this.impulses = impulses;
            this.control = control;
            this.duration = duration;
        }

        void start(Player player) {
            task = player.getScheduler().runAtFixedRate(plugin, work -> {
                try {
                    if (sample(player)) {
                        work.cancel();
                    }
                } catch (RuntimeException failure) {
                    fail(failure.getMessage());
                    work.cancel();
                }
            }, () -> fail("Player owner task retired"), 1L, 1L);
            if (task == null) {
                fail("Player owner task could not start");
            }
        }

        private synchronized boolean sample(Player player) {
            int tick = samples.size();
            JsonArray row = new JsonArray();
            row.add(System.nanoTime() - started);
            if (bomb) {
                if (target == null) {
                    target = stageBomb(player);
                }
                if (!PaperFallback.ownsEntity(target) || !target.isValid()) {
                    throw new IllegalStateException("Time Bomb target left the sampling region or was removed");
                }
                boolean ai = target.hasAI();
                if (anchor < 0 && (control ? tick >= 55 : !ai)) {
                    anchor = tick;
                }
                row.add(ai);
                row.add(target.hasGravity());
                appendPosition(row, target.getLocation(), target.getVelocity());
                double applied = anchor < 0 ? 0 : impulses.atTick(tick - anchor);
                row.add(applied);
                if (applied != 0) {
                    target.setVelocity(new Vector(applied, 0, 0));
                }
            } else {
                if (tick == 0) {
                    player.getLocation().getBlock().getRelative(BlockFace.DOWN).setType(Material.WATER, false);
                }
                PotionEffect fall = player.getPotionEffect(PotionEffectType.SLOW_FALLING);
                row.add(player.getActiveItem().getType() == Material.BOW);
                row.add(fall == null ? 0 : fall.getDuration());
                appendPosition(row, player.getLocation(), player.getVelocity());
            }
            samples.add(row);
            done = samples.size() >= duration;
            return done;
        }

        private synchronized void fail(String message) {
            error = message == null ? "Motion sample failed" : message;
            done = true;
        }

        synchronized JsonObject report() {
            JsonObject result = new JsonObject();
            result.addProperty("done", done);
            result.addProperty("anchorTick", anchor);
            result.addProperty("error", error);
            result.add("samples", samples.deepCopy());
            return result;
        }

        void close() {
            if (task != null) {
                task.cancel();
            }
            Mob mob = target;
            if (mob != null && plugin.isEnabled()) {
                mob.getScheduler().run(plugin, work -> mob.remove(), null);
            }
        }
    }

    private static Cow stageBomb(Player player) {
        Location origin = player.getLocation();
        Block footing = origin.getBlock().getRelative(BlockFace.DOWN);
        for (int x = 0; x <= 4; x++) {
            for (int z = 0; z <= 4; z++) {
                footing.getRelative(x, 0, z).setType(Material.STONE, false);
            }
        }
        Location position = footing.getRelative(2, 1, 2).getLocation().add(0.5, 0, 0.5);
        Cow target = player.getWorld().spawn(position, Cow.class);
        target.setPersistent(true);
        target.getAttribute(Attribute.MOVEMENT_SPEED).setBaseValue(0);
        Fixtures.give(BukkitRefs.player(player), ChronoTimeBombItem.withData());
        return target;
    }

    private static void appendPosition(JsonArray row, Location position, Vector velocity) {
        row.add(position.getX());
        row.add(position.getY());
        row.add(position.getZ());
        row.add(velocity.getX());
        row.add(velocity.getY());
        row.add(velocity.getZ());
    }
}
