package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.gameplay.GolemancyDemoFixtures;
import art.arcane.adapt.gameplay.PaperFallback;
import art.arcane.adapt.gameplay.demo.sets.StructureDiscoverySets.StructureApproach;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AbstractSkeleton;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;
import org.bukkit.util.BoundingBox;

public final class DemoStudio implements Listener {
    static final int PLATE_HALF_WIDTH = 15;
    static final int PLATE_NORTH = 60;
    static final int PLATE_SOUTH = 10;
    static final int PLATE_DEPTH = 3;
    static final int CLEAR_HEIGHT = 32;
    private static final int RANDOM_TICK_SPEED = 3;
    private static final boolean BURN_TOGGLE = PaperFallback.hasMethod(Zombie.class, "setShouldBurnInDay", boolean.class);
    private static final List<Integer> SAMPLE_X_OFFSETS = List.of(-10, 0, 10);
    private static final List<Integer> SAMPLE_Z_OFFSETS = List.of(-45, -20, 5);
    private static final String TEAM = "adaptdemo";
    private static final String VANILLA_NAMESPACE = NamespacedKey.MINECRAFT + ":";

    private final Plugin plugin;
    private final Set<UUID> sparringIds = new HashSet<>();
    // Shots can temporarily change base attributes, including speed for a slow dodge demonstration.
    // Preserve this player's original bases so a failed or interrupted take cannot contaminate later shots.
    private static final List<Attribute> SCENE_ATTRIBUTES = List.of(Attribute.MOVEMENT_SPEED, Attribute.KNOCKBACK_RESISTANCE,
            Attribute.EXPLOSION_KNOCKBACK_RESISTANCE, Attribute.ATTACK_SPEED, Attribute.BLOCK_BREAK_SPEED,
            Attribute.BLOCK_INTERACTION_RANGE, Attribute.FALL_DAMAGE_MULTIPLIER, Attribute.LUCK, Attribute.MAX_HEALTH, Attribute.SCALE);
    private final Map<UUID, Map<Attribute, Double>> actorBases = new HashMap<>();
    private final Map<UUID, Set<PlateSearch.Candidate>> rejectedSites = new HashMap<>();
    private World world;
    private boolean plated;
    private int originX;
    private int originY;
    private int originZ;
    private Ground ground = Ground.GRASSLAND;
    private DemoSet current;
    private PlateSearch search;

    public DemoStudio(Plugin plugin) {
        this.plugin = plugin;
    }

    public String world(String name) {
        World target = loadedWorld(name);
        if (target == null && name.startsWith(VANILLA_NAMESPACE)) {
            throw new IllegalStateException(name + " is not loaded; vanilla dimensions load at server start, the Nether only with"
                    + " misc.enable-nether: true in config/paper-global.yml");
        }
        if (target == null) {
            return "ADAPT_QA DEMO WORLD PENDING " + name;
        }
        FixtureVersion.freezeDemoWorld(target);
        target.setDifficulty(Difficulty.NORMAL);
        if (target.getEnvironment() == World.Environment.NORMAL) {
            target.setTime(6000);
        }
        target.setStorm(false);
        target.setThundering(false);
        world = target;
        plated = false;
        current = null;
        cancelSearch();
        return "ADAPT_QA DEMO WORLD " + name;
    }

    public String locate(int radius, int step) {
        requireWorld();
        if (search == null || !search.matches(world, radius, step)) {
            cancelSearch();
            search = PlateSearch.start(world, radius, step, survey(), rejectedSites.getOrDefault(world.getUID(), Set.of()));
        }
        String reply = search.poll();
        if (!reply.startsWith(PlateSearch.PENDING)) {
            search = null;
        }
        return reply;
    }

    /** Plates the site at x z; a site whose plate fails is never offered by a later locate in this world. */
    public String plate(int x, int z) {
        requireWorld();
        try {
            return plateAt(x, z);
        } catch (RuntimeException failure) {
            rejectedSites.computeIfAbsent(world.getUID(), ignored -> new HashSet<>()).add(new PlateSearch.Candidate(x, z));
            cancelSearch();
            throw failure;
        }
    }

    private String plateAt(int x, int z) {
        ground = ground(world);
        originX = x;
        originZ = z;
        originY = (ground == Ground.NETHERRACK ? netherFloor(x, z) : medianSurface(x, z)) + 1;
        for (int dx = -PLATE_HALF_WIDTH; dx <= PLATE_HALF_WIDTH; dx++) {
            for (int dz = -PLATE_NORTH; dz <= PLATE_SOUTH; dz++) {
                world.getBlockAt(x + dx, originY - 3, z + dz).setType(ground.fill(), false);
                world.getBlockAt(x + dx, originY - 2, z + dz).setType(ground.fill(), false);
                world.getBlockAt(x + dx, originY - 1, z + dz).setType(ground.top(), false);
                for (int dy = 0; dy <= CLEAR_HEIGHT; dy++) {
                    world.getBlockAt(x + dx, originY + dy, z + dz).setType(Material.AIR, false);
                }
            }
        }
        plated = true;
        current = null;
        return "ADAPT_QA DEMO PLATE " + x + " " + originY + " " + z;
    }

    public String set(String name) {
        requirePlate();
        DemoSet next = DemoSets.get(name);
        GolemancyDemoFixtures.Cleared cleared = GolemancyDemoFixtures.clearDemoState(world, plateBox());
        reset();
        resetGameRules();
        // An unavailable set (e.g. a shaft below world minimum) must not poison the next reset.
        next.build(world, originX, originY, originZ);
        current = next;
        return "ADAPT_QA DEMO SET " + name + " " + json(current, cleared);
    }

    public String actor(String playerName, boolean opponent) {
        requireSet();
        Player player = onlinePlayer(playerName);
        player.setGameMode(GameMode.SURVIVAL);
        player.closeInventory();
        player.getInventory().clear();
        player.getInventory().setHeldItemSlot(0);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        Map<Attribute, Double> bases = actorBases.computeIfAbsent(player.getUniqueId(), ignored -> new HashMap<>());
        for (Attribute attribute : SCENE_ATTRIBUTES) {
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance != null) {
                double base = bases.computeIfAbsent(attribute, ignored -> instance.getBaseValue());
                if (instance.getBaseValue() != base) {
                    instance.setBaseValue(base);
                }
            }
        }
        player.setFoodLevel(20);
        player.setSaturation(20f);
        player.setHealth(Objects.requireNonNull(player.getAttribute(FixtureVersion.MAX_HEALTH)).getValue());
        player.setAbsorptionAmount(0D);
        player.setFallDistance(0f);
        hideNameTag(player);
        player.teleport(absolute(opponent ? current.opponentStart() : current.actorStart()));
        removeStrays();
        player.setLevel(0);
        player.setExp(0f);
        player.setTotalExperience(0);
        player.setRemainingAir(player.getMaximumAir());
        player.setFireTicks(0);
        player.setArrowsInBody(0);
        player.updateInventory();
        return "ADAPT_QA DEMO ACTOR " + playerName;
    }

    public String park(String playerName) {
        Player player = onlinePlayer(playerName);
        player.setGameMode(GameMode.SPECTATOR);
        player.teleport(Bukkit.getWorlds().getFirst().getSpawnLocation());
        return "ADAPT_QA DEMO PARK " + playerName;
    }

    public String sparring() {
        requireSet();
        removeSparring();
        for (DemoSet.Sparring spawn : current.sparring()) {
            Location location = new Location(world, originX + spawn.x(), originY + spawn.y(), originZ + spawn.z());
            Entity entity = world.spawnEntity(location, EntityType.valueOf(spawn.entityType()), false);
            prepareSparring(entity);
            sparringIds.add(entity.getUniqueId());
        }
        return "ADAPT_QA DEMO SPARRING " + sparringIds.size();
    }

    public String hit(String playerName, String amount) {
        requireSet();
        double damage = Double.parseDouble(amount);
        Player player = onlinePlayer(playerName);
        LivingEntity source = nearestSparring(player);
        if (source == null) {
            player.damage(damage);
        } else {
            player.damage(damage, source);
        }
        return "ADAPT_QA DEMO HIT " + playerName + " " + amount;
    }

    public String sync(String playerName) {
        onlinePlayer(playerName).updateInventory();
        return "ADAPT_QA DEMO SYNC " + playerName;
    }

    public String bearingDash(String playerName, String operation) {
        if (!(current instanceof StructureApproach approach)) {
            throw new IllegalStateException("Bearing Dash requires the discovery structure approach set");
        }
        Player player = onlinePlayer(playerName);
        BearingDashProof proof = approach.bearingDash();
        return switch (operation) {
            case "stage" -> proof.stage(player, absolute(approach.actorStart()));
            case "sample" -> proof.sample(player);
            case "result" -> proof.result();
            case "clear" -> {
                player.teleport(absolute(approach.actorStart()));
                proof.clear();
                yield "ADAPT_QA DEMO BEARING_DASH cleared";
            }
            default -> throw new IllegalArgumentException("Unknown Bearing Dash probe operation " + operation);
        };
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void bearingDashClick(PlayerInteractEvent event) {
        if (event.getAction() == Action.LEFT_CLICK_AIR && current instanceof StructureApproach approach) {
            BearingDashProof proof = approach.bearingDash();
            if (proof != null) {
                proof.trigger(event.getPlayer());
            }
        }
    }

    public String reset() {
        requirePlate();
        removeSparring();
        removeStrays();
        if (current != null) {
            current.clear(world, originX, originY, originZ);
        }
        for (int dx = -PLATE_HALF_WIDTH; dx <= PLATE_HALF_WIDTH; dx++) {
            for (int dz = -PLATE_NORTH; dz <= PLATE_SOUTH; dz++) {
                world.getBlockAt(originX + dx, originY - 1, originZ + dz).setType(ground.top(), false);
                for (int dy = 0; dy <= CLEAR_HEIGHT; dy++) {
                    world.getBlockAt(originX + dx, originY + dy, originZ + dz).setType(Material.AIR, false);
                }
            }
        }
        current = null;
        return "ADAPT_QA DEMO RESET";
    }

    private PlateSurvey survey() {
        if (ground(world) == Ground.NETHERRACK) {
            return new NetherSurvey(world, PaperFallback.mainThreadExecutor(plugin));
        }
        return IrisSurvey.create(world);
    }

    private void cancelSearch() {
        if (search != null) {
            search.cancel();
            search = null;
        }
    }

    private static Player onlinePlayer(String name) {
        return Objects.requireNonNull(Bukkit.getPlayerExact(name), "Player not online: " + name);
    }

    private static World loadedWorld(String name) {
        NamespacedKey key = name.contains(":") ? NamespacedKey.fromString(name) : null;
        return key == null ? Bukkit.getWorld(name) : PaperFallback.world(key);
    }

    private int medianSurface(int x, int z) {
        int[] heights = new int[SAMPLE_X_OFFSETS.size() * SAMPLE_Z_OFFSETS.size()];
        int index = 0;
        for (int dx : SAMPLE_X_OFFSETS) {
            for (int dz : SAMPLE_Z_OFFSETS) {
                heights[index] = world.getHighestBlockYAt(x + dx, z + dz, HeightMap.MOTION_BLOCKING_NO_LEAVES);
                index++;
            }
        }
        Arrays.sort(heights);
        return heights[heights.length / 2];
    }

    private int netherFloor(int x, int z) {
        OptionalInt floor = NetherSurvey.floor(world, x, z);
        if (floor.isEmpty()) {
            throw new IllegalStateException("No Nether floor with " + NetherSurvey.HEADROOM + " blocks of headroom at " + x + " " + z);
        }
        return floor.getAsInt();
    }

    private static void prepareSparring(Entity entity) {
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        living.setRemoveWhenFarAway(false);
        if (living instanceof Zombie zombie) {
            if (BURN_TOGGLE) {
                zombie.setShouldBurnInDay(false);
            }
            Objects.requireNonNull(zombie.getEquipment()).setHelmet(new ItemStack(Material.LEATHER_HELMET));
        }
        if (living instanceof AbstractSkeleton skeleton) {
            if (BURN_TOGGLE) {
                skeleton.setShouldBurnInDay(false);
            } else {
                // Spigot cannot stop the burn; a helmet keeps the skeleton out of the noon sun.
                Objects.requireNonNull(skeleton.getEquipment()).setHelmet(new ItemStack(Material.LEATHER_HELMET));
            }
            Objects.requireNonNull(skeleton.getEquipment()).setItemInMainHand(new ItemStack(Material.BOW));
        }
    }

    private void resetGameRules() {
        FixtureVersion.resetPlateRules(world, RANDOM_TICK_SPEED);
        if (world.getEnvironment() == World.Environment.NORMAL) {
            world.setTime(6000);
        }
        world.setStorm(false);
        world.setThundering(false);
    }

    private BoundingBox plateBox() {
        return new BoundingBox(originX - PLATE_HALF_WIDTH, originY - PLATE_DEPTH, originZ - PLATE_NORTH,
                originX + PLATE_HALF_WIDTH + 1, originY + CLEAR_HEIGHT + 1, originZ + PLATE_SOUTH + 1);
    }

    private void removeStrays() {
        for (Entity entity : world.getNearbyEntities(plateBox())) {
            if (!(entity instanceof Player) && !sparringIds.contains(entity.getUniqueId())) {
                entity.remove();
            }
        }
    }

    private void removeSparring() {
        for (UUID id : sparringIds) {
            Entity entity = Bukkit.getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        sparringIds.clear();
    }

    private LivingEntity nearestSparring(Player player) {
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        Location playerLocation = player.getLocation();
        for (UUID id : sparringIds) {
            Entity entity = Bukkit.getEntity(id);
            if (!(entity instanceof LivingEntity living) || !living.isValid() || !living.getWorld().equals(player.getWorld())) {
                continue;
            }
            double distance = living.getLocation().distanceSquared(playerLocation);
            if (distance < best) {
                best = distance;
                nearest = living;
            }
        }
        return nearest;
    }

    private Location absolute(DemoSet.Pose pose) {
        return new Location(world, originX + pose.x(), originY + pose.y(), originZ + pose.z(), pose.yaw(), pose.pitch());
    }

    private String json(DemoSet set, GolemancyDemoFixtures.Cleared cleared) {
        String camera = set.followCamera() ? followJson(set.camera()) : json(absolute(set.camera()));
        return "{\"actor\":" + json(absolute(set.actorStart())) + ",\"camera\":" + camera + ",\"cleared\":" + cleared.total()
                + ",\"refunds\":" + cleared.nodes() + "}";
    }

    private static String followJson(DemoSet.Pose pose) {
        return "{\"x\":" + pose.x() + ",\"y\":" + pose.y() + ",\"z\":" + pose.z()
                + ",\"yaw\":" + pose.yaw() + ",\"pitch\":" + pose.pitch() + ",\"follow\":true}";
    }

    private static String json(Location location) {
        return "{\"x\":" + location.getX() + ",\"y\":" + location.getY() + ",\"z\":" + location.getZ()
                + ",\"yaw\":" + location.getYaw() + ",\"pitch\":" + location.getPitch() + "}";
    }

    private static void hideNameTag(Player player) {
        Scoreboard scoreboard = Bukkit.getScoreboardManager().getMainScoreboard();
        Team team = scoreboard.getTeam(TEAM);
        if (team == null) {
            team = scoreboard.registerNewTeam(TEAM);
        }
        team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.NEVER);
        team.addEntry(player.getName());
    }

    private static Ground ground(World world) {
        return world.getEnvironment() == World.Environment.NETHER ? Ground.NETHERRACK : Ground.GRASSLAND;
    }

    private void requireWorld() {
        if (world == null) {
            throw new IllegalStateException("Run demo world <name> first");
        }
    }

    private void requirePlate() {
        requireWorld();
        if (!plated) {
            throw new IllegalStateException("Run demo plate <x> <z> first");
        }
    }

    private void requireSet() {
        requirePlate();
        if (current == null) {
            throw new IllegalStateException("Run demo set <name> first");
        }
    }

    private enum Ground {
        GRASSLAND(Material.DIRT, Material.GRASS_BLOCK),
        NETHERRACK(Material.NETHERRACK, Material.NETHERRACK);

        private final Material fill;
        private final Material top;

        Ground(Material fill, Material top) {
            this.fill = fill;
            this.top = top;
        }

        Material fill() {
            return fill;
        }

        Material top() {
            return top;
        }
    }
}
