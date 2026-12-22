package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.gameplay.PaperFallback;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Mobs that walk into the shot instead of standing on a mark: spawned out beyond the requested spot on the actor's bearing
 * to it and held still until the recorder lets them go ("demo walkin-go") shortly before the capture opens, then AI on and
 * either hunting the actor (hostile mobs) or walking to the actor on a path goal (the rest). Held, a walk-in cannot
 * reach the actor during the setup before the first frame, however long a loaded host makes it.
 */
final class WalkIns {
    /** Every walk-in carries this tag, so "demo set" and "demo actor" remove them wherever they walked. */
    static final String TAG = "adaptqa_walkin";
    static final String GOAL_TARGET = "target";
    static final String GOAL_WALK = "walk";
    static final String GOAL_NONE = "none";
    private static final double ARRIVE_BLOCKS = 2.5;
    private static final long GOAL_PERIOD_TICKS = 10L;
    private static final long GOAL_TIMEOUT_TICKS = 400L;
    private static final double WALK_SPEED = 1.0;
    /** Least distance from the actor a walk-in spawns at, while any standable spot that far fits. */
    private static final double START_BLOCKS = 6.0;
    private static final Pattern NO_AI = Pattern.compile("(?i)\\bNoAI\\s*:\\s*(1b|1|true)\\b");
    private static final boolean PATHFINDER = PaperFallback.hasMethod(Mob.class, "getPathfinder");

    private final Plugin plugin;
    private final Map<UUID, BukkitTask> goals = new HashMap<>();
    private final Map<UUID, Player> held = new HashMap<>();
    /** Set once the take's walk-ins were let go: a walk-in spawned after that (a command beat) goes at once. */
    private boolean released;

    WalkIns(Plugin plugin) {
        this.plugin = plugin;
    }

    /** The site's snapshot volume V and the set the walk-in enters. No spawn spot lies inside a backdrop pen. */
    record Stage(World world, int originX, int originY, int originZ, BoundingBox volume, List<BoundingBox> pens) {
    }

    String spawn(Stage stage, Player actor, String tag, double x, double y, double z, String type, String nbt) {
        if (!tag.matches("[A-Za-z0-9_.+-]{1,64}")) {
            throw new IllegalArgumentException("Walk-in tag must be 1-64 scoreboard tag characters");
        }
        if (nbt != null && NO_AI.matcher(nbt).find()) {
            throw new IllegalArgumentException("A walk-in keeps its AI; use summon in pre for a still mob");
        }
        EntityType entityType = entityType(type);
        World world = stage.world();
        WalkInPlanner.Spot requested = new WalkInPlanner.Spot((int) Math.floor(stage.originX() + x), (int) Math.floor(stage.originY() + y),
                (int) Math.floor(stage.originZ() + z));
        Location actorAt = actor.getLocation();
        // A walk-in starts far enough off to be seen walking in, and comes from the side of the shot the entry asked for.
        WalkInPlanner.Ground ground = (int bx, int by, int bz) -> standable(stage, bx, by, bz)
                && Math.hypot(bx + 0.5 - actorAt.getX(), bz + 0.5 - actorAt.getZ()) >= START_BLOCKS;
        WalkInPlanner.Ground anywhere = (int bx, int by, int bz) -> standable(stage, bx, by, bz);
        WalkInPlanner.Spot ahead = WalkInPlanner.ahead(actorAt.getX(), actorAt.getZ(), actorAt.getYaw(), requested, START_BLOCKS);
        WalkInPlanner.Spot spot = WalkInPlanner.plan(ahead, ground, WalkInPlanner.SEARCH_RADIUS)
                .or(() -> WalkInPlanner.plan(requested, anywhere, WalkInPlanner.SEARCH_RADIUS))
                .orElseThrow(() -> new IllegalStateException("No standable spot within " + WalkInPlanner.SEARCH_RADIUS
                        + " blocks of " + x + " " + y + " " + z));
        double spawnX = spot.x() + 0.5;
        double spawnZ = spot.z() + 0.5;
        Location at = new Location(world, spawnX, spot.y(), spawnZ,
                WalkInPlanner.facing(spawnX, spawnZ, actorAt.getX(), actorAt.getZ()), 0f);
        Entity entity = nbt == null ? world.spawnEntity(at, entityType, false) : FixtureVersion.summonSnapshot(snapshot(entityType, nbt), at);
        if (!(entity instanceof Mob mob)) {
            entity.remove();
            throw new IllegalArgumentException(type + " is not a mob that can walk in");
        }
        mob.addScoreboardTag(TAG);
        mob.addScoreboardTag(tag);
        mob.setRemoveWhenFarAway(false);
        DemoMobs.keepOutOfSun(mob);
        if (released) {
            mob.setAI(true);
            startGoal(mob, actor);
        } else {
            mob.setAI(false);
            held.put(mob.getUniqueId(), actor);
        }
        String goal = goalOf(mob);
        return ProbeFormat.walkin(tag, mob.getUniqueId().toString(), entityType.getKey().toString(), spawnX - stage.originX(),
                spot.y() - stage.originY(), spawnZ - stage.originZ(), !spot.equals(requested), goal);
    }

    /** Lets every held walk-in go: AI on and its goal started. Returns how many were released. */
    int release() {
        int count = 0;
        for (Map.Entry<UUID, Player> entry : held.entrySet()) {
            if (Bukkit.getEntity(entry.getKey()) instanceof Mob mob && mob.isValid()) {
                mob.setAI(true);
                startGoal(mob, entry.getValue());
                count++;
            }
        }
        held.clear();
        released = true;
        return count;
    }

    /** Stops every walk-in's goal and removes every walk-in of the world. */
    void clear(World world) {
        held.clear();
        released = false;
        for (BukkitTask task : goals.values()) {
            task.cancel();
        }
        goals.clear();
        for (Entity entity : world.getEntities()) {
            if (entity.getScoreboardTags().contains(TAG)) {
                entity.remove();
            }
        }
    }

    private static String goalOf(Mob mob) {
        return mob instanceof Enemy ? GOAL_TARGET : PATHFINDER ? GOAL_WALK : GOAL_NONE;
    }

    private void startGoal(Mob mob, Player actor) {
        String goal = goalOf(mob);
        if (goal.equals(GOAL_NONE)) {
            return;
        }
        UUID id = mob.getUniqueId();
        long[] elapsed = {0L};
        Runnable step = () -> {
            elapsed[0] += GOAL_PERIOD_TICKS;
            boolean together = mob.isValid() && actor.isOnline() && mob.getWorld().equals(actor.getWorld());
            boolean arrived = together && mob.getLocation().distanceSquared(actor.getLocation()) <= ARRIVE_BLOCKS * ARRIVE_BLOCKS;
            if (!together || elapsed[0] > GOAL_TIMEOUT_TICKS || arrived && goal.equals(GOAL_WALK)) {
                BukkitTask task = goals.remove(id);
                if (task != null) {
                    task.cancel();
                }
                return;
            }
            if (goal.equals(GOAL_TARGET)) {
                if (mob.getTarget() == null) {
                    mob.setTarget(actor);
                }
            } else {
                mob.getPathfinder().moveTo(actor, WALK_SPEED);
            }
        };
        if (goal.equals(GOAL_TARGET)) {
            mob.setTarget(actor);
        } else {
            mob.getPathfinder().moveTo(actor, WALK_SPEED);
        }
        goals.put(id, Bukkit.getScheduler().runTaskTimer(plugin, step, GOAL_PERIOD_TICKS, GOAL_PERIOD_TICKS));
    }

    private static boolean standable(Stage stage, int x, int y, int z) {
        BoundingBox volume = stage.volume();
        if (!DemoScope.contains(volume, x, y, z) || !DemoScope.contains(volume, x, y + 1, z)) {
            return false;
        }
        for (BoundingBox pen : stage.pens()) {
            if (DemoScope.contains(pen, x, y, z)) {
                return false;
            }
        }
        World world = stage.world();
        Block below = world.getBlockAt(x, y - 1, z);
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return below.getType().isSolid() && feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid();
    }

    private static EntityType entityType(String type) {
        NamespacedKey key = NamespacedKey.fromString(type.toLowerCase(Locale.ROOT));
        EntityType entityType = key == null ? null : Registry.ENTITY_TYPE.get(key);
        if (entityType == null || !entityType.isSpawnable() || !entityType.isAlive()) {
            throw new IllegalArgumentException("Unknown living entity type " + type);
        }
        return entityType;
    }

    private static String snapshot(EntityType type, String nbt) {
        String fields = fields(nbt);
        return "{id:\"" + type.getKey() + "\"" + (fields.isEmpty() ? "" : "," + fields) + "}";
    }

    /** The fields inside a walk-in's nbt compound, with quotes a scenario file escaped once too often unescaped. */
    static String fields(String nbt) {
        String trimmed = nbt.trim().replace("\\\"", "\"");
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw new IllegalArgumentException("Walk-in nbt must be a compound: {...}");
        }
        return trimmed.substring(1, trimmed.length() - 1).trim();
    }
}
