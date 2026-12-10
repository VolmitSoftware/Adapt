package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonObject;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.generator.structure.GeneratedStructure;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Stages a safe approach to a generated structure returned by the handler's scan. */
public final class BearingDashProof {
    private static final int SCAN_CHUNKS = 3;
    private static final double MIN_AIM_DOT = Math.cos(Math.toRadians(30));
    private static final int[] START_DISTANCES = {36, 30, 24, 42, 18};
    private static final int MAX_TARGETS = 6;

    private final Target setTarget;
    private final Set<Block> runway = new HashSet<>();
    private Target target;
    private UUID actor;
    private Location approach;
    private Location trigger;
    private JsonObject evidence = new JsonObject();

    public BearingDashProof(Structure selected, BoundingBox bounds) {
        this.setTarget = new Target(selected, bounds);
    }

    public String stage(Player player, Location setApproach) {
        clear();
        Set<Target> pending = new LinkedHashSet<>();
        Set<Target> checked = new LinkedHashSet<>();
        pending.add(setTarget);
        StringBuilder scans = new StringBuilder();
        while (!pending.isEmpty() && checked.size() < MAX_TARGETS) {
            Target requested = pending.iterator().next();
            pending.remove(requested);
            checked.add(requested);
            for (int distance : START_DISTANCES) {
                Lane lane = planLane(setApproach, requested, distance);
                if (lane == null) {
                    continue;
                }
                Candidate found = lane.nearest();
                scans.append(" [start=").append(lane.start().toVector()).append(" standoff=").append(distance)
                        .append(" requested=").append(requested).append(" nearest=").append(found).append(']');
                if (found == null) {
                    continue;
                }
                Target actual = found.target();
                if (requested.equals(actual)) {
                    Bukkit.getLogger().info("Bearing Dash runway scans:" + scans);
                    return stageLane(player, setApproach, lane, actual);
                }
                if (!checked.contains(actual)) {
                    pending.add(actual);
                }
            }
        }
        throw new IllegalStateException("No safe runway for the set target or a generated neighbour within the Bearing Dash scan: " + scans);
    }

    private static Lane planLane(Location setApproach, Target requested, int distance) {
        World world = setApproach.getWorld();
        Vector center = requested.bounds().getCenter();
        Vector outward = setApproach.toVector().subtract(center).setY(0).normalize();
        Vector forward = outward.clone().multiply(-1);
        Vector side = new Vector(-forward.getZ(), 0, forward.getX());
        Vector start = center.clone().add(outward.multiply(distance));
        Set<Vector> footprint = new HashSet<>();
        for (double along = -2; along <= 29; along += 0.5) {
            for (double across = -2; across <= 2; across += 0.5) {
                Vector block = start.clone().add(forward.clone().multiply(along)).add(side.clone().multiply(across));
                footprint.add(new Vector(block.getBlockX(), 0, block.getBlockZ()));
            }
        }
        int floor = (int) Math.ceil(requested.bounds().getMaxY()) + 1;
        for (Vector block : footprint) {
            floor = Math.max(floor, world.getHighestBlockYAt(block.getBlockX(), block.getBlockZ()) + 1);
        }
        if (floor + 6 >= world.getMaxHeight()) {
            return null;
        }
        Location startAt = new Location(world, start.getX(), floor + 1, start.getZ()).setDirection(forward);
        Candidate found = nearest(startAt.clone().add(forward.multiply(4)), true);
        return new Lane(startAt, footprint, found);
    }

    private String stageLane(Player player, Location setApproach, Lane lane, Target chosen) {
        Location start = lane.start();
        World world = start.getWorld();
        for (Vector block : lane.footprint()) {
            Block deck = world.getBlockAt(block.getBlockX(), start.getBlockY() - 1, block.getBlockZ());
            if (!deck.getType().isAir()) {
                clear();
                throw new IllegalStateException("Bearing Dash runway would replace a non-air block");
            }
            deck.setType(Material.DEEPSLATE, false);
            runway.add(deck);
        }
        if (!player.teleport(start)) {
            clear();
            throw new IllegalStateException("Bearing Dash actor could not reach the runway");
        }
        player.setFallDistance(0);
        actor = player.getUniqueId();
        target = chosen;
        approach = setApproach;
        trigger = null;
        evidence = new JsonObject();
        return "ADAPT_QA DEMO BEARING_DASH staged " + chosen + " from " + setTarget
                + " via chunk " + lane.nearest().chunkX() + "," + lane.nearest().chunkZ() + " actor=" + start;
    }

    /** Records the same loaded-chunk selection and horizontal aim the handler uses, on the air click itself. */
    public void trigger(Player player) {
        if (!player.getUniqueId().equals(actor) || trigger != null) {
            return;
        }
        trigger = player.getLocation();
        Candidate nearest = nearest(trigger, false);
        BoundingBox bounds = target.bounds();
        Vector toward = bounds.getCenter().subtract(trigger.toVector()).setY(0);
        Vector setSide = approach.toVector().subtract(bounds.getCenter()).setY(0);
        double aim = trigger.getDirection().setY(0).normalize().dot(toward.clone().normalize());
        boolean nearSide = toward.dot(setSide) < 0;
        evidence.addProperty("ready", !player.isOnGround() && nearSide && nearest != null
                && target.equals(nearest.target()) && aim >= MIN_AIM_DOT);
        evidence.addProperty("airborne", !player.isOnGround());
        evidence.addProperty("nearSide", nearSide);
        evidence.addProperty("aimDot", aim);
        evidence.addProperty("selected", target.structure().toString());
        evidence.addProperty("bounds", bounds.toString());
        evidence.addProperty("setTarget", setTarget.toString());
        evidence.addProperty("trigger", trigger.toVector().toString());
        if (nearest != null) {
            evidence.addProperty("nearest", nearest.target().structure().toString());
            evidence.addProperty("nearestBounds", nearest.target().bounds().toString());
            evidence.addProperty("chunkX", nearest.chunkX());
            evidence.addProperty("chunkZ", nearest.chunkZ());
            evidence.addProperty("nearestDistance", Math.sqrt(nearest.distanceSquared()));
        }
    }

    public String sample(Player player) {
        if (player.getUniqueId().equals(actor) && trigger != null) {
            Vector toward = target.bounds().getCenter().subtract(trigger.toVector()).setY(0).normalize();
            Vector travel = player.getLocation().toVector().subtract(trigger.toVector());
            double carry = travel.dot(toward);
            evidence.addProperty("carry", carry);
            evidence.addProperty("carryCentiblocks", (int) Math.floor(carry * 100));
        }
        return result();
    }

    public String result() {
        return "ADAPT_QA DEMO BEARING_DASH " + evidence;
    }

    public void clear() {
        for (Block deck : runway) {
            if (deck.getType() == Material.DEEPSLATE) {
                deck.setType(Material.AIR, false);
            }
        }
        runway.clear();
        actor = null;
    }

    private static Candidate nearest(Location at, boolean loadGenerated) {
        World world = at.getWorld();
        Vector position = at.toVector();
        Candidate nearest = null;
        double best = Double.MAX_VALUE;
        for (int x = (at.getBlockX() >> 4) - SCAN_CHUNKS; x <= (at.getBlockX() >> 4) + SCAN_CHUNKS; x++) {
            for (int z = (at.getBlockZ() >> 4) - SCAN_CHUNKS; z <= (at.getBlockZ() >> 4) + SCAN_CHUNKS; z++) {
                if (!world.isChunkLoaded(x, z) && (!loadGenerated || !world.isChunkGenerated(x, z))) {
                    continue;
                }
                for (GeneratedStructure structure : world.getChunkAt(x, z).getStructures()) {
                    double distance = structure.getBoundingBox().getCenter().distanceSquared(position);
                    if (distance < best) {
                        best = distance;
                        nearest = new Candidate(new Target(structure.getStructure(), structure.getBoundingBox()), x, z, distance);
                    }
                }
            }
        }
        return nearest;
    }

    private record Target(Structure structure, BoundingBox bounds) {
    }

    private record Candidate(Target target, int chunkX, int chunkZ, double distanceSquared) {
    }

    private record Lane(Location start, Set<Vector> footprint, Candidate nearest) {
    }
}
