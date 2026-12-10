package art.arcane.adapt.gameplay;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.GameRule;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Tameable;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitScheduler;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** Paper API the fixture calls; the Spigot equivalent runs only where the server lacks the Paper method. */
public final class PaperFallback {
    private static final boolean CURRENT_TICK = hasMethod(Bukkit.class, "getCurrentTick");
    private static final boolean TPS = hasMethod(Bukkit.class, "getTPS");
    private static final boolean OWNER_ID = hasMethod(Tameable.class, "getOwnerUniqueId");
    private static final boolean META_COMPONENTS = hasMethod(ItemMeta.class, "displayName") && hasMethod(ItemMeta.class, "itemName");
    private static final boolean VIEW_TITLE = hasMethod(InventoryView.class, "title");
    private static final boolean SPAWN_REASON = hasMethod(Entity.class, "getEntitySpawnReason");
    private static final boolean FEEDBACK_SENDER = hasMethod(Bukkit.class, "createCommandSender", Consumer.class);
    private static final boolean SLOT_DROP_CHANCE = hasMethod(EntityEquipment.class, "setDropChance", EquipmentSlot.class, float.class);
    private static final boolean REASON_SPAWN = hasMethod(World.class, "spawn", Location.class, Class.class, SpawnReason.class, Consumer.class);
    private static final boolean WORLD_BY_KEY = hasMethod(Bukkit.class, "getWorld", NamespacedKey.class);
    private static final boolean MAIN_EXECUTOR = hasMethod(BukkitScheduler.class, "getMainThreadExecutor", Plugin.class);
    private static final boolean ASYNC_CHUNK = hasMethod(World.class, "getChunkAtAsync", int.class, int.class, boolean.class, boolean.class);
    private static final boolean REGION_OWNER = hasMethod(Bukkit.class, "isOwnedByCurrentRegion", Entity.class);
    private static final long TPS_WINDOW_TICKS = 100L;
    private static final AtomicLong TICKS = new AtomicLong();
    private static volatile double measuredTps = 20.0D;

    private PaperFallback() {
    }

    /** Starts the fixture's own tick counter on a server without Paper's tick and TPS accessors. */
    public static void install(Plugin plugin) {
        if (CURRENT_TICK && TPS) {
            return;
        }
        long[] windowStart = {System.nanoTime()};
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            long tick = TICKS.incrementAndGet();
            if (tick % TPS_WINDOW_TICKS == 0L) {
                long now = System.nanoTime();
                measuredTps = Math.min(20.0D, TPS_WINDOW_TICKS * 1_000_000_000.0D / Math.max(1L, now - windowStart[0]));
                windowStart[0] = now;
            }
        }, 1L, 1L);
    }

    /** Paper's server tick; on Spigot, ticks counted since the fixture enabled. Folia's UnsupportedOperationException passes through. */
    public static long currentTick() {
        return CURRENT_TICK ? Bukkit.getCurrentTick() : TICKS.get();
    }

    public static double tps() {
        return TPS ? Bukkit.getTPS()[0] : measuredTps;
    }

    public static boolean ownsEntity(Entity entity) {
        return REGION_OWNER ? Bukkit.isOwnedByCurrentRegion(entity) : Bukkit.isPrimaryThread();
    }

    public static UUID ownerId(Tameable pet) {
        if (OWNER_ID) {
            return pet.getOwnerUniqueId();
        }
        AnimalTamer owner = pet.getOwner();
        return owner == null ? null : owner.getUniqueId();
    }

    /** Plain text of the display name, else the item name, else null. */
    public static String itemName(ItemMeta meta) {
        if (META_COMPONENTS) {
            Component name = meta.hasDisplayName() ? meta.displayName() : meta.hasItemName() ? meta.itemName() : null;
            return name == null ? null : PlainTextComponentSerializer.plainText().serialize(name);
        }
        String name = meta.hasDisplayName() ? meta.getDisplayName() : meta.hasItemName() ? meta.getItemName() : null;
        return name == null ? null : ChatColor.stripColor(name);
    }

    public static String windowTitle(InventoryView view) {
        return VIEW_TITLE ? PlainTextComponentSerializer.plainText().serialize(view.title()) : ChatColor.stripColor(view.getTitle());
    }

    /** The reason the server recorded at spawn; Spigot does not keep it, so null there. */
    public static String spawnReason(LivingEntity living) {
        return SPAWN_REASON ? living.getEntitySpawnReason().name() : null;
    }

    /** Spawns a living entity with the reason; Spigot's equivalent overload randomizes data as Paper's does. */
    public static Entity spawn(World world, Location at, Class<? extends Entity> kind, SpawnReason reason, Consumer<Entity> prepare) {
        if (REASON_SPAWN) {
            return world.spawn(at, kind, reason, prepare::accept);
        }
        try {
            Method spawn = World.class.getMethod("spawn", Location.class, Class.class, SpawnReason.class, boolean.class, Consumer.class);
            return (Entity) spawn.invoke(world, at, kind, reason, true, prepare);
        } catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Spawn with reason " + reason + " failed", failure.getCause());
        } catch (ReflectiveOperationException absent) {
            throw new UnsupportedOperationException("This server cannot spawn with a reason", absent);
        }
    }

    /** Paper's feedback command sender; Spigot has no second non-player sender to offer. */
    public static CommandSender feedbackSender(Consumer<String> feedback) {
        if (!FEEDBACK_SENDER) {
            throw new UnsupportedOperationException("This server has no feedback command sender (Paper only)");
        }
        return Bukkit.createCommandSender(message -> feedback.accept(PlainTextComponentSerializer.plainText().serialize(message)));
    }

    public static void setDropChance(EntityEquipment equipment, EquipmentSlot slot, float chance) {
        if (SLOT_DROP_CHANCE) {
            equipment.setDropChance(slot, chance);
            return;
        }
        switch (slot) {
            case HAND -> equipment.setItemInMainHandDropChance(chance);
            case OFF_HAND -> equipment.setItemInOffHandDropChance(chance);
            case HEAD -> equipment.setHelmetDropChance(chance);
            case CHEST -> equipment.setChestplateDropChance(chance);
            case LEGS -> equipment.setLeggingsDropChance(chance);
            case FEET -> equipment.setBootsDropChance(chance);
            default -> throw new UnsupportedOperationException("No drop chance for " + slot);
        }
    }

    public static World world(NamespacedKey key) {
        if (WORLD_BY_KEY) {
            return Bukkit.getWorld(key);
        }
        for (World world : Bukkit.getWorlds()) {
            if (world.getKey().equals(key)) {
                return world;
            }
        }
        return null;
    }

    public static Executor mainThreadExecutor(Plugin plugin) {
        if (MAIN_EXECUTOR) {
            return Bukkit.getScheduler().getMainThreadExecutor(plugin);
        }
        return command -> Bukkit.getScheduler().runTask(plugin, command);
    }

    /** Paper loads off thread; Spigot loads synchronously, so call it on the main thread there. */
    public static CompletableFuture<Chunk> chunkAt(World world, int chunkX, int chunkZ) {
        if (ASYNC_CHUNK) {
            return world.getChunkAtAsync(chunkX, chunkZ, true, false);
        }
        return CompletableFuture.completedFuture(world.getChunkAt(chunkX, chunkZ, true));
    }

    /** Spigot's {@link GameRule} constant of that field name; Paper keeps the newer rules on {@code GameRules}. */
    @SuppressWarnings("unchecked")
    public static <T> GameRule<T> gameRule(String field) {
        try {
            return (GameRule<T>) GameRule.class.getField(field).get(null);
        } catch (ReflectiveOperationException absent) {
            throw new IllegalStateException("No game rule " + field + " on this server", absent);
        }
    }

    public static boolean hasClass(String name) {
        try {
            Class.forName(name, false, PaperFallback.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    public static boolean hasMethod(Class<?> owner, String name, Class<?>... parameters) {
        try {
            owner.getMethod(name, parameters);
            return true;
        } catch (NoSuchMethodException absent) {
            return false;
        }
    }
}
