package art.arcane.adapt.gameplay.demo.sets;

import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.StructureSearchResult;

public final class NativeRuinSites {
    private static final int SEARCH_CHUNKS = 128;
    private static final int SITE_SEARCH = 12;
    private static final Id ANCIENT_CITY = Id.minecraft("ancient_city");
    private final Map<UUID, Site> byWorld = new HashMap<>();

    public String interior(Player player) {
        World world = player.getWorld();
        if (world.getEnvironment() != World.Environment.NORMAL) {
            throw new IllegalStateException("The ancient city probe requires the natural overworld");
        }
        Site site = byWorld.computeIfAbsent(world.getUID(), ignored -> locate(world, player.getLocation()));
        if (site.seed() != world.getSeed()) {
            throw new IllegalStateException("The ancient city fixture seed changed");
        }
        Location position = site.position();
        if (!player.teleport(position)) {
            throw new IllegalStateException("Failed to reach the verified ancient city site");
        }
        return receipt(player);
    }

    public String receipt(Player player) {
        World world = player.getWorld();
        Site site = byWorld.get(world.getUID());
        if (site == null || site.seed() != world.getSeed() || player.getLocation().distanceSquared(site.position()) > 144D) {
            return "ADAPT_QA DEMO RUIN_INTERIOR status=unbound";
        }
        Location position = site.position();
        int grindstoneX = position.getBlockX() >> 4;
        int grindstoneZ = (position.getBlockZ() - 2) >> 4;
        if (!containsGrindstoneReference(world, site.bounds(), position)) {
            throw new IllegalStateException("The grindstone chunk no longer reports the located ancient city");
        }
        return "ADAPT_QA DEMO RUIN_INTERIOR world=" + world.getKey() + " uuid=" + world.getUID()
                + " seed=" + site.seed() + " structure=minecraft:ancient_city found=" + blockPosition(site.found())
                + " bounds=" + site.bounds() + " actor=" + blockPosition(position)
                + " grindstoneChunk=" + grindstoneX + "," + grindstoneZ + " grindstoneReference=true";
    }

    private static Site locate(World world, Location origin) {
        StructureSearchResult result = world.locateNearestStructure(origin, Structure.ANCIENT_CITY, SEARCH_CHUNKS, false);
        if (result == null || result.getLocation() == null || result.getLocation().getWorld() != world
                || !Structure.ANCIENT_CITY.equals(result.getStructure())) {
            throw new IllegalStateException("No native ancient city located in the actor's overworld");
        }
        BoundingBox bounds = FixtureVersion.generatedStructureBounds(world, result);
        if (bounds == null) {
            throw new IllegalStateException("The located ancient city has no generated structure bounds");
        }
        Location found = result.getLocation();
        for (int radius = 0; radius <= SITE_SEARCH; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != radius) {
                        continue;
                    }
                    int x = found.getBlockX() + dx;
                    int z = found.getBlockZ() + dz;
                    Location position = interiorColumn(world, bounds, x, z);
                    if (position != null && containsGrindstoneReference(world, bounds, position)) {
                        return new Site(world.getSeed(), found, bounds, position);
                    }
                }
            }
        }
        throw new IllegalStateException("No dry standable site with a verified grindstone chunk in the ancient city");
    }

    private static boolean containsGrindstoneReference(World world, BoundingBox bounds, Location position) {
        int x = position.getBlockX();
        int y = position.getBlockY();
        int z = position.getBlockZ() - 2;
        Box expected = new Box(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(),
                bounds.getMaxX(), bounds.getMaxY(), bounds.getMaxZ());
        Vec3 center = new Vec3(x + 0.5D, y + 0.5D, z + 0.5D);
        return BukkitRefs.world(world).structuresAt(x >> 4, z >> 4).stream()
                .anyMatch(structure -> ANCIENT_CITY.equals(structure.structure())
                        && expected.equals(structure.bounds()) && structure.bounds().contains(center));
    }

    private static Location interiorColumn(World world, BoundingBox bounds, int x, int z) {
        if ((z >> 4) != ((z - 2) >> 4)) {
            return null;
        }
        int low = Math.max(world.getMinHeight() + 2, (int) Math.ceil(bounds.getMinY()) + 2);
        int high = Math.min(world.getMaxHeight() - 3, (int) Math.floor(bounds.getMaxY()) - 2);
        for (int y = high; y >= low; y--) {
            if (!bounds.contains(x + 0.5D, y + 1.5D, z + 0.5D)
                    || !bounds.contains(x + 0.5D, y + 0.5D, z - 1.5D)) {
                continue;
            }
            Block floor = world.getBlockAt(x, y - 1, z);
            Block feet = world.getBlockAt(x, y, z);
            Block head = world.getBlockAt(x, y + 1, z);
            if (floor.getType().isSolid() && feet.isPassable() && !feet.isLiquid()
                    && head.isPassable() && !head.isLiquid()) {
                return new Location(world, x + 0.5D, y, z + 0.5D, 180F, 0F);
            }
        }
        return null;
    }

    private static String blockPosition(Location location) {
        return location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }

    private record Site(long seed, Location found, BoundingBox bounds, Location position) {
    }
}
