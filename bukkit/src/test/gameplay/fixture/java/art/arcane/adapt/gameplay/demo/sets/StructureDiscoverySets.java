package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.Adapt;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.gameplay.demo.BearingDashProof;
import art.arcane.adapt.gameplay.demo.DemoSet;
import art.arcane.adapt.gameplay.demo.DemoSetProvider;
import art.arcane.adapt.gameplay.demo.DemoSite;
import art.arcane.adapt.platform.value.Id;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.Structure;
import org.bukkit.generator.structure.StructureType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.StructureSearchResult;

public final class StructureDiscoverySets implements DemoSetProvider {
    private final List<DemoSet> sets = List.of(new StructureApproach());

    @Override
    public String skill() {
        return "discovery";
    }

    @Override
    public List<DemoSet> sets() {
        return sets;
    }

    public static String preference(Player player, String adaptationId, String controlId, String value) {
        AdaptPlayer learner = Adapt.instance.getAdaptServer().getPlayer(BukkitRefs.player(player));
        // Upgrades and mutated adaptations are registered separately from the base skill list.
        Adaptation<?> adaptation = Adapt.instance.getAdaptServer().getSkillRegistry().getAdaptation(Id.tryParseAdapt(adaptationId));
        if (adaptation == null) {
            throw new IllegalArgumentException("Unknown adaptation " + adaptationId);
        }
        for (PlayerPreference<?> control : adaptation.getPlayerPreferences()) {
            if (control.id().equals(controlId)) {
                if (!setPreference(adaptation, learner, control, value)) {
                    throw new IllegalArgumentException("Preference value is unavailable: " + controlId + "=" + value);
                }
                return "ADAPT_QA DEMO PREFERENCE " + adaptationId + " " + controlId + " " + value;
            }
        }
        throw new IllegalArgumentException("Unknown preference " + controlId + " for " + adaptationId);
    }

    private static <E extends Enum<E>> boolean setPreference(Adaptation<?> adaptation, AdaptPlayer learner, PlayerPreference<E> control, String value) {
        E selected = control.parse(value).orElse(null);
        return selected != null && PlayerPreferences.set(adaptation, learner, control, selected);
    }

    public static final class StructureApproach implements DemoSet {
        private static final int SEARCH_CHUNKS = 128;
        private static final int[] STANDOFFS = {128, 96, 160, 192, 224};
        private static final int SURFACE_SEARCH = 24;
        private static final String SITE = "ruins";
        /** On the ruins site the actor stands on the pad centre and looks up the trail to the village feature. */
        private static final Pose SITE_ACTOR = new Pose(0.5, 0, 0.5, 163.6F, 2F);
        private static final Pose SITE_CAMERA = new Pose(8.7, 4.0, 3.4, 109.5F, 14F);
        private Pose actor;
        private Pose camera;
        private BearingDashProof bearingDash;

        @Override
        public String name() {
            return "discovery-structure-approach";
        }

        @Override
        public void build(World world, int originX, int originY, int originZ) {
            clear(world, originX, originY, originZ);
            if (world.getWorldType() != WorldType.FLAT) {
                buildOnSite(world, originX, originY, originZ);
                return;
            }
            Location origin = new Location(world, originX, originY, originZ);
            StructureSearchResult target = world.locateNearestStructure(origin, StructureType.JIGSAW, SEARCH_CHUNKS, false);
            if (target == null || target.getLocation() == null || target.getLocation().getWorld() != world) {
                throw new IllegalStateException("No native JIGSAW structure can be located in the approved Iris world");
            }
            BoundingBox bounds = FixtureVersion.generatedStructureBounds(world, target);
            if (bounds == null) {
                throw new IllegalStateException("Located JIGSAW structure has no generated Bukkit structure metadata");
            }
            // the first standoff is the original pick; the rest only run where its four sides have no clear approach
            for (int standoff : STANDOFFS) {
                int[][] approaches = {
                        {(int) Math.floor(bounds.getCenterX()), (int) Math.ceil(bounds.getMaxZ()) + standoff},
                        {(int) Math.ceil(bounds.getMaxX()) + standoff, (int) Math.floor(bounds.getCenterZ())},
                        {(int) Math.floor(bounds.getCenterX()), (int) Math.floor(bounds.getMinZ()) - standoff},
                        {(int) Math.floor(bounds.getMinX()) - standoff, (int) Math.floor(bounds.getCenterZ())}
                };
                for (int[] approach : approaches) {
                    for (int distance = 0; distance <= SURFACE_SEARCH; distance += 4) {
                        for (int dx = -distance; dx <= distance; dx += 4) {
                            if (select(world, target.getLocation(), bounds, originX, originY, originZ, approach[0] + dx, approach[1] - distance)
                                    || select(world, target.getLocation(), bounds, originX, originY, originZ, approach[0] + dx, approach[1] + distance)) {
                                bearingDash = new BearingDashProof(target.getStructure(), bounds);
                                Bukkit.getLogger().info("Demo structure approach: " + target.getStructure() + " at "
                                        + target.getLocation().getBlockX() + " " + target.getLocation().getBlockZ()
                                        + " with generated bounds " + bounds + " standoff " + standoff);
                                return;
                            }
                        }
                    }
                }
            }
            Bukkit.getLogger().warning("Demo structure approach: none clear around " + target.getStructure() + " at "
                    + target.getLocation().getBlockX() + " " + target.getLocation().getBlockZ() + " with generated bounds " + bounds);
            throw new IllegalStateException("No safe surface approach outside generated structure bounds within Sixth Sense range");
        }

        /** The ruins site names its village, so the approach is fixed: no locate, the poses are constants. */
        private void buildOnSite(World world, int originX, int originY, int originZ) {
            DemoSite site = site();
            if (site.anchor().x() != originX || site.anchor().y() != originY || site.anchor().z() != originZ) {
                throw new IllegalStateException(name() + " is staged on the " + SITE + " site only");
            }
            DemoSite.Feature village = site.features().stream().filter(feature -> feature.kind().equals("structure")).findFirst()
                    .orElseThrow(() -> new IllegalStateException(SITE + " names no structure feature"));
            Structure structure = RegistryAccess.registryAccess().getRegistry(RegistryKey.STRUCTURE).get(NamespacedKey.fromString(village.id()));
            if (structure == null) {
                throw new IllegalStateException("Unknown structure " + village.id());
            }
            Location location = new Location(world, originX + village.x(), originY + village.y(), originZ + village.z());
            StructureSearchResult target = new StructureSearchResult() {
                @Override
                public Structure getStructure() {
                    return structure;
                }

                @Override
                public Location getLocation() {
                    return location;
                }
            };
            BoundingBox bounds = FixtureVersion.generatedStructureBounds(world, target);
            if (bounds == null) {
                throw new IllegalStateException("No generated " + village.id() + " near the " + SITE + " feature at " + location.getBlockX() + " "
                        + location.getBlockZ());
            }
            actor = SITE_ACTOR;
            camera = SITE_CAMERA;
            bearingDash = new BearingDashProof(structure, bounds);
        }

        private static DemoSite site() {
            try (InputStream stream = StructureDiscoverySets.class.getClassLoader().getResourceAsStream("demo-sites/" + SITE + ".json")) {
                if (stream == null) {
                    throw new IllegalStateException("demo-sites/" + SITE + ".json is missing");
                }
                JsonObject json = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
                List<String> problems = new ArrayList<>();
                DemoSite site = DemoSite.parse(SITE, json, problems);
                if (site == null || !problems.isEmpty()) {
                    throw new IllegalStateException(SITE + " site is invalid: " + problems);
                }
                return site;
            } catch (IOException failure) {
                throw new IllegalStateException(SITE + " site is unreadable", failure);
            }
        }

        @Override
        public void clear(World world, int originX, int originY, int originZ) {
            if (bearingDash != null) {
                bearingDash.clear();
                bearingDash = null;
            }
        }

        public BearingDashProof bearingDash() {
            return bearingDash;
        }

        private boolean select(World world, Location target, BoundingBox bounds, int originX, int originY, int originZ, int x, int z) {
            if (Math.abs(x - originX) <= 24 && z - originZ >= -72 && z - originZ <= 24) {
                return false;
            }
            int y = world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES) + 1;
            Block ground = world.getBlockAt(x, y - 1, z);
            if (!ground.getType().isSolid() || Tag.LOGS.isTagged(ground.getType()) || Tag.LEAVES.isTagged(ground.getType())
                    || !world.getBlockAt(x, y, z).isPassable() || world.getBlockAt(x, y, z).isLiquid()
                    || !world.getBlockAt(x, y + 1, z).isPassable() || bounds.contains(x + 0.5D, y, z + 0.5D)) {
                return false;
            }
            double dx = target.getX() - x - 0.5D;
            double dz = target.getZ() - z - 0.5D;
            double horizontal = Math.hypot(dx, dz);
            if (horizontal < 80D || horizontal > 450D) {
                return false;
            }
            for (int step = 1; step <= 12; step++) {
                int aheadX = (int) Math.floor(x + 0.5D + dx / horizontal * step);
                int aheadZ = (int) Math.floor(z + 0.5D + dz / horizontal * step);
                int aheadY = world.getHighestBlockYAt(aheadX, aheadZ, HeightMap.MOTION_BLOCKING);
                if (aheadY > y || world.getBlockAt(aheadX, aheadY, aheadZ).isLiquid()) {
                    return false;
                }
            }
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            clearPlants(world, x, y, z, dx / horizontal, dz / horizontal);
            actor = new Pose(x - originX + 0.5D, y - originY, z - originZ + 0.5D, yaw, 2F);
            double cameraX = x + 0.5D + dz / horizontal * 7D - dx / horizontal * 5D;
            double cameraZ = z + 0.5D - dx / horizontal * 7D - dz / horizontal * 5D;
            float cameraYaw = (float) Math.toDegrees(Math.atan2(cameraX - x - 0.5D, z + 0.5D - cameraZ));
            camera = new Pose(cameraX - originX, y - originY + 4D, cameraZ - originZ, cameraYaw, 18F);
            return true;
        }

        private static void clearPlants(World world, int x, int y, int z, double directionX, double directionZ) {
            for (int step = 0; step <= 12; step++) {
                for (int side = -1; side <= 1; side++) {
                    int plantX = (int) Math.floor(x + 0.5D + directionX * step + directionZ * side);
                    int plantZ = (int) Math.floor(z + 0.5D + directionZ * step - directionX * side);
                    for (int height = 0; height < 2; height++) {
                        Block plant = world.getBlockAt(plantX, y + height, plantZ);
                        Material material = plant.getType();
                        if (!material.isAir() && !material.isSolid() && !plant.isLiquid() && Tag.REPLACEABLE.isTagged(material)) {
                            plant.setType(Material.AIR, false);
                        }
                    }
                }
            }
        }

        @Override
        public Pose actorStart() {
            if (actor == null) {
                throw new IllegalStateException("Select a generated structure approach before positioning actors");
            }
            return actor;
        }

        @Override
        public Pose camera() {
            if (camera == null) {
                throw new IllegalStateException("Select a generated structure approach before positioning the camera");
            }
            return camera;
        }

        @Override
        public List<Sparring> sparring() {
            return List.of();
        }
    }
}
