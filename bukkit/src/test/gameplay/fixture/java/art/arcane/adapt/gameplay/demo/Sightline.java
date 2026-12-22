package art.arcane.adapt.gameplay.demo;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/** Whether a camera eye can see an aim point: the code behind {@code demo sightline} and the S5 check. */
public final class Sightline {
    /** A hit this much short of the target or less still counts as reaching it. */
    public static final double TOLERANCE = 0.5;

    private Sightline() {
    }

    public enum Kind {
        CLEAR, BURIED, BLOCKED
    }

    /** hit is the absolute cell of the first block on the way when blocked, else null. */
    public record Verdict(Kind kind, String eye, String target, Block hit) {
        /** The reply body after {@code ADAPT_QA DEMO SIGHTLINE}, with the hit cell relative to the anchor. */
        public String reply(DemoSite.Cell anchor) {
            String text = kind.name().toLowerCase(java.util.Locale.ROOT) + " eye=" + eye + " target=" + target;
            if (hit != null) {
                text += " hit=" + (hit.getX() - anchor.x()) + "," + (hit.getY() - anchor.y()) + "," + (hit.getZ() - anchor.z()) + ","
                        + hit.getType().getKey();
            }
            return text;
        }
    }

    public static Verdict test(World world, Vector eye, Vector target) {
        Block eyeCell = world.getBlockAt(eye.getBlockX(), eye.getBlockY(), eye.getBlockZ());
        Block below = eyeCell.getRelative(0, -1, 0);
        Block targetCell = world.getBlockAt(target.getBlockX(), target.getBlockY(), target.getBlockZ());
        String eyeMedium = medium(eyeCell);
        String targetMedium = medium(targetCell);
        if (opaqueForEye(eyeCell) || opaqueForEye(below)) {
            return new Verdict(Kind.BURIED, eyeMedium, targetMedium, null);
        }
        Vector direction = target.clone().subtract(eye);
        double distance = direction.length();
        if (distance < 1.0E-6) {
            return new Verdict(Kind.CLEAR, eyeMedium, targetMedium, null);
        }
        RayTraceResult result = world.rayTraceBlocks(new Location(world, eye.getX(), eye.getY(), eye.getZ()), direction.normalize(), distance,
                FluidCollisionMode.NEVER, true);
        double hitDistance = result == null || result.getHitBlock() == null ? -1D : result.getHitPosition().distance(eye);
        Kind kind = verdict(false, hitDistance, distance);
        return new Verdict(kind, eyeMedium, targetMedium, kind == Kind.BLOCKED ? result.getHitBlock() : null);
    }

    /** The decision itself: buried first, then a hit more than TOLERANCE short of the target blocks; hitDistance < 0 is no hit. */
    public static Kind verdict(boolean buried, double hitDistance, double distance) {
        if (buried) {
            return Kind.BURIED;
        }
        if (hitDistance >= 0D && hitDistance < distance - TOLERANCE) {
            return Kind.BLOCKED;
        }
        return Kind.CLEAR;
    }

    static boolean opaqueForEye(Block block) {
        return !block.isPassable() || Tag.LEAVES.isTagged(block.getType());
    }

    /** air, water, lava or solid. */
    public static String medium(Block block) {
        Material type = block.getType();
        BlockData data = block.getBlockData();
        if (type == Material.WATER || type == Material.BUBBLE_COLUMN || data instanceof Waterlogged waterlogged && waterlogged.isWaterlogged()) {
            return "water";
        }
        if (type == Material.LAVA) {
            return "lava";
        }
        return block.isPassable() ? "air" : "solid";
    }
}
