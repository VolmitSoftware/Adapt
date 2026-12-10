package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.item.BackpackItem;
import art.arcane.adapt.gameplay.AdaptGameplayFixture;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Sittable;
import org.bukkit.entity.Tameable;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.BlockInventoryHolder;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * {@code /adaptqa proof race <player> <action> ... <token>}: staging and observation for the store race checks (Remote
 * Cargo, Saddlebag Pets, Rift Access remote views, slot backpacks). Each action fires the same Bukkit events or runs the
 * same calls a lagging client or another plugin would, on the thread that owns what it touches.
 */
final class ProofRaces {
    static final String TAG = "adaptrace";
    private static final DataKey<byte[]> BAG = DataKey.adapt("taming_saddlebag", DataCodecs.BYTE_ARRAY);
    private static final DataKey<Integer> BAG_SLOTS = DataKey.adapt("taming_saddlebag_slots", DataCodecs.INT);
    private static final int CONTAINER_RADIUS = 6;
    private static final Set<UUID> PETS = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Watch> WATCHES = new ConcurrentHashMap<>();
    private static final Map<UUID, Armed> ARMED = new ConcurrentHashMap<>();
    private static RaceListener listener;

    private ProofRaces() {
    }

    static CompletableFuture<JsonObject> run(Player actor, String[] args) {
        String action = args[3];
        String[] rest = Arrays.copyOfRange(args, 4, args.length - 1);
        return switch (action) {
            case "platform" -> done(platform());
            case "floor" -> done(floor(actor, integer(arg(rest, 0, action))));
            case "count" -> count(actor, material(arg(rest, 0, action)), integer(arg(rest, 1, action)));
            case "pet" -> done(pet(actor, rest));
            case "far" -> far(actor, arg(rest, 0, action), integer(arg(rest, 1, action)));
            case "held" -> done(held(actor));
            case "killpets" -> done(killPets(actor));
            case "chest" -> atBlock(actor, rest, action, block -> chest(block, material(arg(rest, 3, action)), integer(arg(rest, 4, action))));
            case "remove" -> atBlock(actor, rest, action, ProofRaces::silentRemove);
            case "slot" -> done(slot(actor, integer(arg(rest, 0, action)), material(arg(rest, 1, action)), integer(arg(rest, 2, action))));
            case "strip" -> done(strip(actor, rest));
            case "backpack" -> done(backpack(actor, arg(rest, 0, action)));
            case "watch" -> done(watch(actor));
            case "watched" -> done(watched(actor));
            case "use" -> done(use(actor));
            case "usepet" -> done(usePet(actor));
            case "doubleclose" -> done(doubleClose(actor));
            case "view" -> done(view(actor));
            case "arm" -> done(arm(actor, arg(rest, 0, action)));
            case "armed" -> done(armed(actor));
            case "rift" -> rift(actor, arg(rest, 0, action), integer(arg(rest, 1, action)), integer(arg(rest, 2, action)),
                    integer(arg(rest, 3, action)));
            default -> throw new IllegalArgumentException("Unknown race action " + action);
        };
    }

    /** Which server runs the fixture: Folia regions change which thread may touch a far golem or pet. */
    private static JsonObject platform() {
        JsonObject result = ok();
        result.addProperty("folia", Tasks.isFoliaThreading());
        result.addProperty("server", Bukkit.getName());
        result.addProperty("version", Bukkit.getVersion());
        return result;
    }

    /**
     * {@code floor <radius>}: a stone floor under the actor out to {@code radius} with five blocks of air above it, no
     * item entities and no race pets on it, so each check starts on the same clean ground.
     */
    private static JsonObject floor(Player actor, int radius) {
        Block feet = actor.getLocation().getBlock();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                feet.getRelative(dx, -1, dz).setType(Material.STONE, false);
                for (int dy = 0; dy <= 4; dy++) {
                    feet.getRelative(dx, dy, dz).setType(Material.AIR, false);
                }
            }
        }
        int removed = 0;
        for (UUID uuid : List.copyOf(PETS)) {
            Entity pet = Bukkit.getEntity(uuid);
            if (pet != null) {
                Tasks.runEntity(BukkitRefs.entity(pet), pet::remove, () -> {
                });
                removed++;
            }
            PETS.remove(uuid);
        }
        for (Entity entity : actor.getNearbyEntities(radius + 8, 16, radius + 8)) {
            if (entity instanceof Item || entity.getScoreboardTags().contains(TAG)) {
                entity.remove();
                removed++;
            }
        }
        JsonObject result = ok();
        result.add("feet", location(feet.getLocation()));
        result.addProperty("removed", removed);
        return result;
    }

    /** {@code held}: the persistent data keys on the main-hand item, so a bound Portkey shows without vanilla commands. */
    private static JsonObject held(Player actor) {
        ItemStack hand = actor.getInventory().getItemInMainHand();
        JsonObject result = ok();
        result.addProperty("type", hand.getType().getKey().toString());
        JsonArray keys = new JsonArray();
        if (hand.hasItemMeta()) {
            hand.getItemMeta().getPersistentDataContainer().getKeys().forEach(key -> keys.add(key.toString()));
        }
        result.add("keys", keys);
        return result;
    }

    /** {@code killpets}: the race pets within 32 blocks die on their own thread, as an owner's pet killed in a fight. */
    private static JsonObject killPets(Player actor) {
        int killed = 0;
        for (Entity entity : actor.getNearbyEntities(32, 16, 32)) {
            if (entity.getScoreboardTags().contains(TAG) && entity instanceof Mob mob) {
                Tasks.runEntity(BukkitRefs.entity(mob), () -> {
                    mob.setInvulnerable(false);
                    mob.setHealth(0);
                }, () -> {
                });
                killed++;
            }
        }
        JsonObject result = ok();
        result.addProperty("killed", killed);
        return result;
    }

    // ---- region-scheduled world and inventory edits (Folia has no vanilla setblock, item or clear from the console) ----

    /** Runs {@code edit} on the region that owns block {@code x y z} (the first three arguments) and replies with its result. */
    private static CompletableFuture<JsonObject> atBlock(Player actor, String[] rest, String action, java.util.function.Function<Block, JsonObject> edit) {
        Block block = actor.getWorld().getBlockAt(integer(arg(rest, 0, action)), integer(arg(rest, 1, action)), integer(arg(rest, 2, action)));
        CompletableFuture<JsonObject> reply = new CompletableFuture<>();
        Runnable task = () -> {
            try {
                reply.complete(edit.apply(block));
            } catch (RuntimeException failure) {
                reply.completeExceptionally(failure);
            }
        };
        if (!Tasks.runAt(BukkitRefs.loc(block.getLocation()), task)) {
            return CompletableFuture.completedFuture(refused("NOT_SCHEDULED"));
        }
        return reply.completeOnTimeout(refused("BLOCK_TASK_NEVER_RAN"), 10, TimeUnit.SECONDS);
    }

    /** {@code chest x y z <item> <count>}: a fresh chest facing south holding {@code count} of {@code item} from slot 0. */
    private static JsonObject chest(Block block, Material item, int count) {
        block.setType(Material.AIR, false);
        block.setType(Material.CHEST, false);
        if (block.getBlockData() instanceof org.bukkit.block.data.Directional facing) {
            facing.setFacing(org.bukkit.block.BlockFace.SOUTH);
            block.setBlockData(facing, false);
        }
        Container container = (Container) block.getState(false);
        int slot = 0;
        for (int left = count; left > 0; slot++) {
            int size = Math.min(left, item.getMaxStackSize());
            container.getInventory().setItem(slot, new ItemStack(item, size));
            left -= size;
        }
        JsonObject result = ok();
        result.add("block", location(block.getLocation()));
        return result;
    }

    /**
     * {@code remove x y z}: the block set to air with physics and no Bukkit event, as /setblock replaces it; only a
     * watch on the block itself can see it go.
     */
    private static JsonObject silentRemove(Block block) {
        JsonObject result = ok();
        result.addProperty("before", block.getType().getKey().toString());
        block.setType(Material.AIR);
        result.addProperty("after", block.getType().getKey().toString());
        return result;
    }

    /** {@code slot <index> <item> <count>}: the actor's inventory slot {@code index} (0-8 the hotbar) set to that stack. */
    private static JsonObject slot(Player actor, int index, Material item, int count) {
        actor.getInventory().setItem(index, count <= 0 ? null : new ItemStack(item, count));
        JsonObject result = ok();
        result.addProperty("slot", index);
        return result;
    }

    /** {@code strip [item...]}: every stack of the named items, or with none named everything, out of the actor's inventory and cursor. */
    private static JsonObject strip(Player actor, String[] items) {
        PlayerInventory inventory = actor.getInventory();
        int removed = 0;
        if (items.length == 0) {
            for (ItemStack stack : inventory.getContents()) {
                removed += stack == null ? 0 : stack.getAmount();
            }
            inventory.clear();
            actor.setItemOnCursor(null);
        } else {
            for (String name : items) {
                Material material = material(name);
                ItemStack[] contents = inventory.getContents();
                for (int index = 0; index < contents.length; index++) {
                    if (contents[index] != null && contents[index].getType() == material) {
                        removed += contents[index].getAmount();
                        inventory.setItem(index, null);
                    }
                }
            }
        }
        JsonObject result = ok();
        result.addProperty("removed", removed);
        return result;
    }

    /** {@code backpack <slots|bundle>}: an empty backpack of that mode in the actor's main hand. */
    private static JsonObject backpack(Player actor, String mode) {
        BackpackItem.Mode parsed = BackpackItem.Mode.valueOf(mode.toUpperCase(java.util.Locale.ROOT));
        ItemRef pack = BackpackItem.create(BackpackItem.Data.of(UUID.randomUUID().toString(), parsed, BackpackItem.MIN_CAPACITY, 0));
        actor.getInventory().setItemInMainHand(BukkitRefs.item(pack));
        JsonObject result = ok();
        result.addProperty("mode", parsed.name());
        return result;
    }

    // ---- counting -----------------------------------------------------------------------------------------------------

    /**
     * {@code count <item> <radius>}: every {@code item} the actor can reach: its inventory and cursor (and backpacks
     * there), item entities within {@code radius} (and backpacks among them), block containers within six blocks (and
     * backpacks in them), the cargo of its golems and the bags of the race pets. The open window's top inventory is
     * reported apart as {@code window} and left out of {@code total}: a backpack or remote chest window shows what is
     * already counted in its backing.
     */
    private static CompletableFuture<JsonObject> count(Player actor, Material material, int radius) {
        JsonObject result = ok();
        result.addProperty("item", material.getKey().toString());
        Tally inventory = new Tally();
        PlayerInventory held = actor.getInventory();
        for (ItemStack stack : held.getContents()) {
            inventory.add(stack, material);
        }
        Tally cursor = new Tally();
        cursor.add(actor.getItemOnCursor(), material);
        Tally window = new Tally();
        InventoryView open = actor.getOpenInventory();
        Inventory top = open.getTopInventory();
        if (!isPlayerOwn(top) && !(top.getHolder() instanceof BlockInventoryHolder)) {
            for (ItemStack stack : top.getContents()) {
                window.add(stack, material);
            }
        }
        Tally ground = new Tally();
        for (Entity entity : actor.getNearbyEntities(radius, radius, radius)) {
            if (entity instanceof Item item) {
                ground.add(item.getItemStack(), material);
            }
        }
        Tally containers = new Tally();
        Block feet = actor.getLocation().getBlock();
        for (int dx = -CONTAINER_RADIUS; dx <= CONTAINER_RADIUS; dx++) {
            for (int dy = -CONTAINER_RADIUS; dy <= CONTAINER_RADIUS; dy++) {
                for (int dz = -CONTAINER_RADIUS; dz <= CONTAINER_RADIUS; dz++) {
                    BlockState state = feet.getRelative(dx, dy, dz).getState(false);
                    if (state instanceof Container container) {
                        for (ItemStack stack : container.getInventory().getContents()) {
                            containers.add(stack, material);
                        }
                    }
                }
            }
        }
        int cargo = 0;
        JsonArray golems = new JsonArray();
        for (GolemHandle handle : golems(actor)) {
            int carried = 0;
            for (ItemRef item : handle.state().carriedItems()) {
                ItemStack stack = BukkitRefs.item(item);
                if (stack.getType() == material) {
                    carried += stack.getAmount();
                }
            }
            cargo += carried;
            golems.add(carried);
        }
        result.add("inventory", inventory.json());
        result.add("cursor", cursor.json());
        result.add("window", window.json());
        result.addProperty("windowType", open.getType().name());
        result.add("ground", ground.json());
        result.add("containers", containers.json());
        result.addProperty("cargo", cargo);
        result.add("golems", golems);
        int fixed = inventory.total() + cursor.total() + ground.total() + containers.total() + cargo;
        return bags(actor, material, radius).thenApply((JsonObject bags) -> {
            int bagged = bags.get("total").getAsInt();
            result.add("bags", bags);
            result.addProperty("bag", bagged);
            result.addProperty("player", inventory.total() + cursor.total());
            result.addProperty("total", fixed + bagged);
            return result;
        });
    }

    /** The race pets' bags, each read on its own thread; a pet that is gone or never answers is listed as such. */
    private static CompletableFuture<JsonObject> bags(Player actor, Material material, int radius) {
        Set<Entity> pets = new java.util.LinkedHashSet<>();
        for (UUID uuid : PETS) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null && entity.isValid()) {
                pets.add(entity);
            }
        }
        for (Entity entity : actor.getNearbyEntities(radius, radius, radius)) {
            if (entity.getScoreboardTags().contains(TAG) && entity instanceof Tameable) {
                pets.add(entity);
            }
        }
        List<CompletableFuture<JsonObject>> reads = new ArrayList<>();
        for (Entity pet : pets) {
            CompletableFuture<JsonObject> read = new CompletableFuture<>();
            EntityRef ref = BukkitRefs.entity(pet);
            boolean scheduled = Tasks.runEntity(ref, () -> read.complete(bag(pet, ref, material)), () -> read.complete(gone(pet)));
            if (!scheduled) {
                read.complete(gone(pet));
            }
            reads.add(read.completeOnTimeout(gone(pet), 5, TimeUnit.SECONDS));
        }
        return CompletableFuture.allOf(reads.toArray(CompletableFuture[]::new)).thenApply((Void unused) -> {
            JsonObject result = new JsonObject();
            JsonArray each = new JsonArray();
            int total = 0;
            for (CompletableFuture<JsonObject> read : reads) {
                JsonObject one = read.join();
                each.add(one);
                total += one.has("count") ? one.get("count").getAsInt() : 0;
            }
            result.add("pets", each);
            result.addProperty("total", total);
            return result;
        });
    }

    private static JsonObject bag(Entity pet, EntityRef ref, Material material) {
        JsonObject result = new JsonObject();
        result.addProperty("uuid", pet.getUniqueId().toString());
        result.addProperty("valid", pet.isValid());
        Integer slots = ref.data().get(BAG_SLOTS);
        result.addProperty("slots", slots == null ? 0 : slots);
        byte[] bytes = ref.data().get(BAG);
        int count = 0;
        int stacks = 0;
        if (bytes != null && bytes.length > 0) {
            for (ItemRef item : Fixtures.items().deserializeItems(bytes)) {
                if (item == null || item.isEmpty()) {
                    continue;
                }
                stacks++;
                ItemStack stack = BukkitRefs.item(item);
                if (stack.getType() == material) {
                    count += stack.getAmount();
                }
            }
        }
        result.addProperty("stacks", stacks);
        result.addProperty("count", count);
        result.add("location", location(pet.getLocation()));
        return result;
    }

    private static JsonObject gone(Entity pet) {
        JsonObject result = new JsonObject();
        result.addProperty("uuid", pet.getUniqueId().toString());
        result.addProperty("valid", false);
        result.addProperty("count", 0);
        return result;
    }

    private static boolean isPlayerOwn(Inventory top) {
        return top.getType() == InventoryType.CRAFTING || top.getType() == InventoryType.PLAYER || top.getType() == InventoryType.CREATIVE;
    }

    /** Loose items of one material and what backpacks among the stacks hold of it. */
    private static final class Tally {
        int loose;
        int packed;
        int backpacks;

        void add(ItemStack stack, Material material) {
            if (stack == null || stack.getType().isAir()) {
                return;
            }
            if (stack.getType() == material) {
                loose += stack.getAmount();
            }
            ItemRef ref = BukkitRefs.item(stack);
            if (BackpackItem.isBackpack(ref)) {
                backpacks++;
                for (ItemRef inside : BackpackItem.readContents(ref)) {
                    ItemStack content = inside == null ? null : BukkitRefs.item(inside);
                    if (content != null && content.getType() == material) {
                        packed += content.getAmount();
                    }
                }
            }
        }

        int total() {
            return loose + packed;
        }

        JsonObject json() {
            JsonObject result = new JsonObject();
            result.addProperty("loose", loose);
            result.addProperty("packed", packed);
            result.addProperty("backpacks", backpacks);
            result.addProperty("total", total());
            return result;
        }
    }

    // ---- pets and far stores ------------------------------------------------------------------------------------------

    /**
     * {@code pet <type> <dx> <dz> <slots> <item> <count>}: a tamed, sitting, still pet the actor owns, {@code dx, dz}
     * from it, wearing a saddlebag of {@code slots} that holds {@code count} of {@code item}, tagged for counting.
     */
    private static JsonObject pet(Player actor, String[] rest) {
        if (rest.length != 6) {
            throw new IllegalArgumentException("pet takes <type> <dx> <dz> <slots> <item> <count>");
        }
        EntityType type = EntityType.valueOf(rest[0].replace("minecraft:", "").toUpperCase(java.util.Locale.ROOT));
        Location at = actor.getLocation().clone().add(decimal(rest[1]), 0, decimal(rest[2]));
        at.setX(Math.floor(at.getX()) + 0.5D);
        at.setZ(Math.floor(at.getZ()) + 0.5D);
        Entity spawned = actor.getWorld().spawnEntity(at, type);
        if (!(spawned instanceof Tameable pet)) {
            spawned.remove();
            throw new IllegalArgumentException(rest[0] + " cannot be tamed");
        }
        pet.setTamed(true);
        pet.setOwner(actor);
        if (pet instanceof Sittable sittable) {
            sittable.setSitting(true);
        }
        if (pet instanceof Mob mob) {
            mob.setAI(false);
        }
        pet.setPersistent(true);
        pet.setInvulnerable(true);
        pet.addScoreboardTag(TAG);
        PETS.add(pet.getUniqueId());
        EntityRef ref = BukkitRefs.entity(pet);
        int slots = integer(rest[3]);
        ref.data().set(BAG_SLOTS, slots);
        Material material = material(rest[4]);
        List<ItemRef> stacks = new ArrayList<>();
        for (int left = integer(rest[5]); left > 0; ) {
            int size = Math.min(left, material.getMaxStackSize());
            stacks.add(BukkitRefs.item(new ItemStack(material, size)));
            left -= size;
        }
        if (!stacks.isEmpty()) {
            ref.data().set(BAG, Fixtures.items().serializeItems(stacks));
        }
        JsonObject result = bag(pet, ref, material);
        result.addProperty("ok", true);
        result.addProperty("entityId", pet.getEntityId());
        return result;
    }

    /**
     * {@code far <golem|pet> <distance>}: holds a chunk {@code distance} blocks east of the actor loaded with a plugin
     * ticket and teleports the actor's golems (or the race pets) there, high in the air; on Folia that chunk is far
     * enough to belong to another region than the actor's.
     */
    private static CompletableFuture<JsonObject> far(Player actor, String kind, int distance) {
        List<Entity> targets = new ArrayList<>();
        if (kind.equals("golem")) {
            for (GolemHandle handle : golems(actor)) {
                if (handle.entity() != null && handle.entity().isValid()) {
                    targets.add(BukkitRefs.entity(handle.entity()));
                }
            }
        } else if (kind.equals("pet")) {
            for (UUID uuid : PETS) {
                Entity entity = Bukkit.getEntity(uuid);
                if (entity != null && entity.isValid()) {
                    targets.add(entity);
                }
            }
        } else {
            throw new IllegalArgumentException("far takes golem or pet");
        }
        if (targets.isEmpty()) {
            return done(refused("NOTHING_TO_MOVE"));
        }
        World world = actor.getWorld();
        Location base = actor.getLocation();
        Location destination = new Location(world, Math.floor(base.getX() + distance) + 0.5D, Math.max(base.getY(), world.getMaxHeight() - 40),
                Math.floor(base.getZ()) + 0.5D);
        Plugin plugin = JavaPlugin.getPlugin(AdaptGameplayFixture.class);
        return world.getChunkAtAsync(destination.getBlockX() >> 4, destination.getBlockZ() >> 4, true).thenCompose(chunk -> {
            chunk.addPluginChunkTicket(plugin);
            List<CompletableFuture<Boolean>> moves = new ArrayList<>();
            for (Entity target : targets) {
                moves.add(ProofTeleport.to(target, destination));
            }
            return CompletableFuture.allOf(moves.toArray(CompletableFuture[]::new)).thenApply((Void unused) -> {
                JsonObject result = ok();
                int moved = 0;
                for (CompletableFuture<Boolean> move : moves) {
                    moved += Boolean.TRUE.equals(move.join()) ? 1 : 0;
                }
                result.addProperty("moved", moved);
                result.addProperty("targets", targets.size());
                result.add("destination", location(destination));
                result.addProperty("folia", Tasks.isFoliaThreading());
                return result;
            });
        });
    }

    private static List<GolemHandle> golems(Player actor) {
        return GolemancyRuntime.registry().map(registry -> List.copyOf(registry.loadedOf(actor.getUniqueId()))).orElse(List.of());
    }

    // ---- window events ------------------------------------------------------------------------------------------------

    /** {@code watch}: from now on counts the actor's window opens and closes, with each open window's title. */
    private static JsonObject watch(Player actor) {
        ensureListener();
        WATCHES.put(actor.getUniqueId(), new Watch());
        return ok();
    }

    private static JsonObject watched(Player actor) {
        Watch watch = WATCHES.get(actor.getUniqueId());
        if (watch == null) {
            return refused("NOT_WATCHED");
        }
        JsonObject result = ok();
        result.addProperty("opens", watch.opens.size());
        result.addProperty("closes", watch.closes);
        JsonArray titles = new JsonArray();
        watch.opens.forEach(titles::add);
        result.add("titles", titles);
        return result;
    }

    /** {@code use}: a right click in the air with the main hand, as a client sends it while a window is already open. */
    private static JsonObject use(Player actor) {
        PlayerInteractEvent event = new PlayerInteractEvent(actor, Action.RIGHT_CLICK_AIR, actor.getInventory().getItemInMainHand(), null,
                org.bukkit.block.BlockFace.SELF, EquipmentSlot.HAND);
        Bukkit.getPluginManager().callEvent(event);
        JsonObject result = ok();
        result.addProperty("useItem", String.valueOf(event.useItemInHand()));
        result.add("view", view(actor));
        return result;
    }

    /** {@code usepet}: a sneaking main-hand click on each race pet near the actor, as a lagging client repeats it. */
    private static JsonObject usePet(Player actor) {
        boolean sneaking = actor.isSneaking();
        int clicked = 0;
        actor.setSneaking(true);
        try {
            for (Entity entity : actor.getNearbyEntities(8, 8, 8)) {
                if (entity.getScoreboardTags().contains(TAG) && entity instanceof Tameable) {
                    Bukkit.getPluginManager().callEvent(new PlayerInteractEntityEvent(actor, entity, EquipmentSlot.HAND));
                    clicked++;
                }
            }
        } finally {
            actor.setSneaking(sneaking);
        }
        JsonObject result = ok();
        result.addProperty("clicked", clicked);
        result.add("view", view(actor));
        return result;
    }

    /**
     * {@code doubleclose}: the close of the open store window fires three times: once on its own, once for real when a
     * plain chest window replaces it, and once more for the replaced view, as a plugin or a lagging client can make
     * Bukkit report it. The plain window stays open for the client to close.
     */
    private static JsonObject doubleClose(Player actor) {
        InventoryView store = actor.getOpenInventory();
        if (isPlayerOwn(store.getTopInventory())) {
            return refused("NO_WINDOW");
        }
        JsonObject result = ok();
        result.add("store", view(actor));
        Bukkit.getPluginManager().callEvent(new InventoryCloseEvent(store));
        actor.openInventory(Bukkit.createInventory(null, 9, "Race"));
        Bukkit.getPluginManager().callEvent(new InventoryCloseEvent(store));
        result.addProperty("closesFired", 3);
        result.add("after", view(actor));
        return result;
    }

    private static JsonObject view(Player actor) {
        InventoryView open = actor.getOpenInventory();
        Inventory top = open.getTopInventory();
        JsonObject result = new JsonObject();
        result.addProperty("type", open.getType().name());
        result.addProperty("open", !isPlayerOwn(top));
        result.addProperty("size", top.getSize());
        result.addProperty("title", open.getTitle());
        InventoryHolder holder = top.getHolder(false);
        result.addProperty("holder", holder == null ? null : holder.getClass().getSimpleName());
        return result;
    }

    // ---- backpack removal in the click's tick -------------------------------------------------------------------------

    /**
     * {@code arm <move|clear>}: on the actor's next click in an open window, inside that click's event (after every
     * handler but before the platform applies it), the backpack leaves the inventory: {@code move} puts it into a chest
     * two blocks east, {@code clear} runs the vanilla /clear for it, {@code wipe} does what that /clear does on the
     * player's own thread (every stack of the backpack's item leaves the inventory; Folia runs no console command from a
     * region). {@code armed} reports what happened.
     */
    private static JsonObject arm(Player actor, String how) {
        if (!how.equals("move") && !how.equals("clear") && !how.equals("wipe")) {
            throw new IllegalArgumentException("arm takes move, clear or wipe");
        }
        ensureListener();
        Block chest = actor.getLocation().getBlock().getRelative(2, 0, 0);
        if (how.equals("move")) {
            chest.setType(Material.CHEST);
        }
        ARMED.put(actor.getUniqueId(), new Armed(how, chest));
        JsonObject result = ok();
        result.add("chest", location(chest.getLocation()));
        return result;
    }

    private static JsonObject armed(Player actor) {
        Armed armed = ARMED.get(actor.getUniqueId());
        if (armed == null) {
            return refused("NOT_ARMED");
        }
        JsonObject result = ok();
        result.addProperty("how", armed.how);
        result.addProperty("fired", armed.fired);
        result.addProperty("slot", armed.slot);
        result.addProperty("action", armed.action);
        result.addProperty("removedSlot", armed.removedSlot);
        result.addProperty("reply", armed.reply);
        return result;
    }

    private static void removeBackpack(Player actor, Armed armed, InventoryClickEvent event) {
        armed.fired = true;
        armed.slot = event.getRawSlot();
        armed.action = event.getAction().name();
        PlayerInventory inventory = actor.getInventory();
        ItemStack[] contents = inventory.getContents();
        for (int index = 0; index < contents.length; index++) {
            ItemStack stack = contents[index];
            if (stack == null || !BackpackItem.isBackpack(BukkitRefs.item(stack))) {
                continue;
            }
            armed.removedSlot = index;
            if (armed.how.equals("move")) {
                inventory.setItem(index, null);
                if (armed.chest.getState(false) instanceof Container container) {
                    container.getInventory().addItem(stack);
                }
            } else if (armed.how.equals("wipe")) {
                armed.reply = String.valueOf(strip(actor, new String[]{stack.getType().getKey().toString()}).get("removed").getAsInt());
            } else {
                armed.reply = String.valueOf(Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        "clear " + actor.getName() + " " + stack.getType().getKey()));
            }
            return;
        }
    }

    // ---- remote view block removal ------------------------------------------------------------------------------------

    /**
     * {@code rift <wither|burn> x y z}: fires the event a wither breaking the block (EntityChangeBlockEvent, from a still
     * wither spawned above it) or fire burning it (BlockBurnEvent) raises, then leaves the block standing three ticks so
     * only the event can have closed the actor's remote view, then removes it as that cause would: a wither breaks it
     * with its drops, a burn leaves nothing. All of it runs on the region that owns the block.
     */
    private static CompletableFuture<JsonObject> rift(Player actor, String cause, int x, int y, int z) {
        Block block = actor.getWorld().getBlockAt(x, y, z);
        CompletableFuture<JsonObject> reply = new CompletableFuture<>();
        Runnable onRegion = () -> riftOnRegion(actor, cause, block).whenComplete((JsonObject value, Throwable failure) -> {
            if (failure != null) {
                reply.completeExceptionally(failure);
            } else {
                reply.complete(value);
            }
        });
        if (!Tasks.runAt(BukkitRefs.loc(block.getLocation()), onRegion)) {
            return CompletableFuture.completedFuture(refused("NOT_SCHEDULED"));
        }
        return reply.completeOnTimeout(refused("REMOVAL_NEVER_RAN"), 15, TimeUnit.SECONDS);
    }

    /** The rift sequence on the region that owns the block: the event, three ticks with the block standing, the removal. */
    private static CompletableFuture<JsonObject> riftOnRegion(Player actor, String cause, Block block) {
        JsonObject result = ok();
        result.addProperty("cause", cause);
        result.addProperty("block", block.getType().getKey().toString());
        result.add("viewBefore", view(actor));
        Event event;
        Entity wither = null;
        if (cause.equals("wither")) {
            wither = actor.getWorld().spawnEntity(block.getLocation().add(0.5D, 2D, 0.5D), EntityType.WITHER);
            if (wither instanceof Mob mob) {
                mob.setAI(false);
                mob.setSilent(true);
            }
            event = new EntityChangeBlockEvent(wither, block, Material.AIR.createBlockData());
        } else if (cause.equals("burn")) {
            event = new BlockBurnEvent(block, block.getRelative(0, 1, 0));
        } else {
            throw new IllegalArgumentException("rift takes wither or burn");
        }
        Bukkit.getPluginManager().callEvent(event);
        result.addProperty("cancelled", ((org.bukkit.event.Cancellable) event).isCancelled());
        result.add("viewAfterEvent", view(actor));
        CompletableFuture<JsonObject> reply = new CompletableFuture<>();
        Entity source = wither;
        Runnable remove = () -> {
            result.add("viewBeforeRemoval", view(actor));
            result.addProperty("blockBeforeRemoval", block.getType().getKey().toString());
            if (cause.equals("wither")) {
                block.breakNaturally();
            } else {
                block.setType(Material.AIR);
            }
            if (source != null) {
                source.remove();
            }
            result.addProperty("blockAfter", block.getType().getKey().toString());
            reply.complete(result);
        };
        if (!Tasks.runAt(BukkitRefs.loc(block.getLocation()), remove, 3)) {
            remove.run();
        }
        return reply.completeOnTimeout(refused("REMOVAL_NEVER_RAN"), 10, TimeUnit.SECONDS);
    }

    // ---- listener -----------------------------------------------------------------------------------------------------

    private static void ensureListener() {
        if (listener == null) {
            listener = new RaceListener();
            Bukkit.getPluginManager().registerEvents(listener, JavaPlugin.getPlugin(AdaptGameplayFixture.class));
        }
    }

    private static final class Watch {
        final List<String> opens = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile int closes;
    }

    private static final class Armed {
        final String how;
        final Block chest;
        volatile boolean fired;
        volatile int slot = -1;
        volatile String action = "";
        volatile int removedSlot = -1;
        volatile String reply = "";

        Armed(String how, Block chest) {
            this.how = how;
            this.chest = chest;
        }
    }

    private static final class RaceListener implements Listener {
        @EventHandler(priority = EventPriority.MONITOR)
        public void opened(InventoryOpenEvent event) {
            Watch watch = WATCHES.get(event.getPlayer().getUniqueId());
            if (watch != null && !event.isCancelled()) {
                watch.opens.add(event.getView().getTitle());
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void closed(InventoryCloseEvent event) {
            Watch watch = WATCHES.get(event.getPlayer().getUniqueId());
            if (watch != null) {
                watch.closes++;
            }
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void clicked(InventoryClickEvent event) {
            if (!(event.getWhoClicked() instanceof Player player)) {
                return;
            }
            Armed armed = ARMED.get(player.getUniqueId());
            if (armed == null || armed.fired) {
                return;
            }
            removeBackpack(player, armed, event);
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------

    private static JsonObject location(Location location) {
        JsonObject result = new JsonObject();
        result.addProperty("world", location.getWorld() == null ? null : location.getWorld().getName());
        result.addProperty("x", location.getX());
        result.addProperty("y", location.getY());
        result.addProperty("z", location.getZ());
        return result;
    }

    private static String arg(String[] rest, int index, String action) {
        if (index >= rest.length) {
            throw new IllegalArgumentException(action + " is missing argument " + (index + 1));
        }
        return rest[index];
    }

    private static Material material(String name) {
        Material material = Material.matchMaterial(name);
        if (material == null) {
            throw new IllegalArgumentException("Unknown material " + name);
        }
        return material;
    }

    private static int integer(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Not a whole number: " + value);
        }
    }

    private static double decimal(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException failure) {
            throw new IllegalArgumentException("Not a number: " + value);
        }
    }

    private static CompletableFuture<JsonObject> done(JsonObject value) {
        return CompletableFuture.completedFuture(value);
    }

    private static JsonObject ok() {
        JsonObject result = new JsonObject();
        result.addProperty("ok", true);
        return result;
    }

    private static JsonObject refused(String reason) {
        JsonObject result = new JsonObject();
        result.addProperty("ok", false);
        result.addProperty("refused", reason);
        return result;
    }
}
