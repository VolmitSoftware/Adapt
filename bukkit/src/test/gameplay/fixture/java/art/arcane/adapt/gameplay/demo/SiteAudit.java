package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.demo.CameraAudit.Vec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * {@code demo site-audit <site>}: every viewpoint of a site and every set at its viewpoint (open and spread sets at every
 * hashed viewpoint), one per tick. For each it checks the actor start, the set camera, the siteview band eyes and the first-person
 * view, and at night-lit sites the pad light. Each failure is one line; the first call starts the job, later calls poll
 * it, and {@code demo site-audit <site> page <n>} reads the failure lines in pages that fit one RCON packet.
 */
public final class SiteAudit {
    public static final int PAGE_LINES = 20;
    private static final String PREFIX = "ADAPT_QA DEMO SITE_AUDIT ";

    /** Builds a unit on the stage: the set (or none) at the viewpoint; returns the absolute poses. */
    public interface Builder {
        Built build(String set, String viewpoint);
    }

    /** Absolute actor start, camera eye pose (null without a set) and the world they are in. */
    public record Built(World world, Location actor, Location camera) {
    }

    private record Unit(String viewpoint, String set) {
    }

    private final String site;
    private final DemoSite definition;
    private final Builder builder;
    private final Runnable finish;
    private final List<Unit> units = new ArrayList<>();
    private final List<String> lines = new ArrayList<>();
    private int failures;
    private BukkitTask task;
    private int next;
    private int checks;
    private String error;

    private SiteAudit(String site, DemoSite definition, Builder builder, Runnable finish) {
        this.site = site;
        this.definition = definition;
        this.builder = builder;
        this.finish = finish;
    }

    /** Lists the units and starts stepping them, one per tick. */
    public static SiteAudit start(Plugin plugin, DemoSite site, List<String> openSets, boolean takesOpenSets, Builder builder, Runnable finish) {
        SiteAudit audit = new SiteAudit(site.id(), site, builder, finish);
        for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
            audit.units.add(new Unit(viewpoint.id(), null));
        }
        for (String set : site.sets()) {
            if (!site.spread().contains(set)) {
                audit.units.add(new Unit(site.assignment(set, null, false).viewpoint().id(), set));
                continue;
            }
            for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
                if (viewpoint.hashed()) {
                    audit.units.add(new Unit(viewpoint.id(), set));
                }
            }
        }
        if (takesOpenSets) {
            for (String set : openSets) {
                if (site.assign().containsKey(set)) {
                    audit.units.add(new Unit(site.assign().get(set), set));
                    continue;
                }
                for (DemoSite.Viewpoint viewpoint : site.viewpoints()) {
                    if (viewpoint.hashed()) {
                        audit.units.add(new Unit(viewpoint.id(), set));
                    }
                }
            }
        }
        audit.task = Bukkit.getScheduler().runTaskTimer(plugin, audit::step, 1L, 1L);
        return audit;
    }

    public String site() {
        return site;
    }

    public boolean finished() {
        return next >= units.size() || error != null;
    }

    public void cancel() {
        if (task != null) {
            task.cancel();
        }
    }

    public String poll() {
        if (error != null) {
            return "ADAPT_QA ERROR site-audit " + site + " failed: " + error;
        }
        if (!finished()) {
            return PREFIX + site + " PENDING " + next + "/" + units.size();
        }
        int pages = (lines.size() + PAGE_LINES - 1) / PAGE_LINES;
        return PREFIX + site + " DONE {\"units\":" + units.size() + ",\"checks\":" + checks + ",\"failures\":" + failures
                + ",\"lines\":" + lines.size() + ",\"pages\":" + pages + "}";
    }

    /**
     * Lines of one page, 0-based: failures {@code AUDIT <site> <viewpoint> <set|-> <check> <detail>} and the sky share of
     * every overworld band camera {@code MEASURE <site> <viewpoint> <set|-> <camera>-sky <share>}, in check order.
     */
    public String page(int page) {
        if (!finished() || error != null) {
            return poll();
        }
        StringBuilder text = new StringBuilder(PREFIX + site + " PAGE " + page);
        for (int index = page * PAGE_LINES; index < Math.min(lines.size(), (page + 1) * PAGE_LINES); index++) {
            text.append('\n').append(lines.get(index));
        }
        return text.toString();
    }

    private void step() {
        if (finished()) {
            task.cancel();
            return;
        }
        Unit unit = units.get(next);
        next++;
        Built built;
        try {
            built = builder.build(unit.set(), unit.viewpoint());
        } catch (RuntimeException | LinkageError failure) {
            checks++;
            fail(unit, "build", String.valueOf(failure));
            built = null;
        }
        if (built != null) {
            try {
                check(unit, built);
            } catch (RuntimeException failure) {
                error = unit.viewpoint() + " " + (unit.set() == null ? "-" : unit.set()) + ": " + failure.getMessage();
            }
        }
        if (finished()) {
            task.cancel();
            finish.run();
        }
    }

    private void fail(Unit unit, String check, String detail) {
        failures++;
        lines.add("AUDIT " + site + " " + unit.viewpoint() + " " + (unit.set() == null ? "-" : unit.set()) + " " + check + " " + detail);
    }

    private void check(Unit unit, Built built) {
        World world = built.world();
        Location actor = built.actor();
        Vec start = new Vec(actor.getX(), actor.getY(), actor.getZ());
        Vec head = start.plus(new Vec(0, CameraAudit.EYE, 0));
        Vec chest = start.plus(new Vec(0, 1.0, 0));
        checks++;
        Block feet = world.getBlockAt(actor.getBlockX(), actor.getBlockY(), actor.getBlockZ());
        Block under = feet.getRelative(0, -1, 0);
        Block over = feet.getRelative(0, 1, 0);
        boolean water = Sightline.medium(feet).equals("water");
        if (!feet.isPassable() || !over.isPassable() || under.isPassable() && !water) {
            fail(unit, "start", "feet=" + key(feet) + " head=" + key(over) + " under=" + key(under));
        }
        Vec subject = subject(world, head, actor.getYaw(), actor.getPitch());
        if (unit.set() != null) {
            checks++;
            double wall = hit(world, head, CameraAudit.direction(actor.getYaw(), actor.getPitch()), CameraAudit.WALL_DISTANCE, false);
            if (CameraAudit.wallFails(wall, definition.walls().contains(unit.set()))) {
                fail(unit, "fp-wall", String.format(Locale.ROOT, "%.1f blocks ahead", wall));
            }
        }
        if (built.camera() != null) {
            Location camera = built.camera();
            camera(world, unit, "camera", new Vec(camera.getX(), camera.getY(), camera.getZ()), camera.getYaw(), camera.getPitch(), head, chest,
                    subject);
        }
        DemoSite.Viewpoint viewpoint = definition.viewpoint(unit.viewpoint());
        DemoSite.Cell anchor = definition.anchor();
        for (int index = 0; index < viewpoint.cameraBands().size(); index++) {
            DemoSite.Rect rect = viewpoint.cameraBands().get(index).rect();
            DemoSite.Rect absolute = new DemoSite.Rect(rect.x1() + anchor.x(), rect.z1() + anchor.z(), rect.x2() + anchor.x(), rect.z2() + anchor.z());
            Vec eye = CameraAudit.bandEye(start, absolute);
            double[] look = CameraAudit.facing(eye, chest);
            camera(world, unit, "band" + index, eye, look[0], look[1], head, chest, subject);
        }
        if (unit.set() == null && definition.night() != null && definition.night().lights()) {
            checks++;
            double light = padLight(world, actor);
            if (CameraAudit.lightFails(light)) {
                fail(unit, "night-light", String.format(Locale.ROOT, "mean block light %.1f under %.1f", light, CameraAudit.NIGHT_LIGHT_FLOOR));
            }
        }
    }

    private void camera(World world, Unit unit, String name, Vec eye, double yaw, double pitch, Vec head, Vec chest, Vec subject) {
        checks += 5;
        Block cell = buried(world, eye);
        if (cell != null) {
            fail(unit, name + "-buried", String.format(Locale.ROOT, "eye %.1f,%.1f,%.1f in %s at %d,%d,%d", eye.x(), eye.y(), eye.z(), key(cell),
                    cell.getX(), cell.getY(), cell.getZ()));
            return;
        }
        Sightline.Verdict toHead = Sightline.test(world, vector(eye), vector(head));
        if (toHead.kind() != Sightline.Kind.CLEAR) {
            fail(unit, name + "-head", toHead.kind().name().toLowerCase(Locale.ROOT) + (toHead.hit() == null ? "" : " at " + toHead.hit().getType().getKey()));
        }
        Sightline.Verdict toSubject = Sightline.test(world, vector(eye), vector(subject));
        if (toSubject.kind() != Sightline.Kind.CLEAR) {
            fail(unit, name + "-subject", toSubject.kind().name().toLowerCase(Locale.ROOT)
                    + (toSubject.hit() == null ? "" : " at " + toSubject.hit().getType().getKey()));
        }
        int near = 0;
        List<Vec> frame = CameraAudit.frame(yaw, pitch, CameraAudit.NEAR_COLUMNS, CameraAudit.NEAR_ROWS, false);
        for (Vec ray : frame) {
            if (hit(world, eye, ray, CameraAudit.NEAR_DISTANCE, false) >= 0) {
                near++;
            }
        }
        double nearShare = CameraAudit.share(near, frame.size());
        if (CameraAudit.nearFails(nearShare)) {
            fail(unit, name + "-near", String.format(Locale.ROOT, "%.0f%% of the frame within %.0f blocks", nearShare * 100, CameraAudit.NEAR_DISTANCE));
        }
        if (world.getEnvironment() == World.Environment.NORMAL && name.startsWith("band")) {
            int sky = 0;
            List<Vec> upper = CameraAudit.frame(yaw, pitch, CameraAudit.SKY_COLUMNS, CameraAudit.SKY_ROWS, true);
            for (Vec ray : upper) {
                if (hit(world, eye, ray, CameraAudit.SKY_REACH, true) < 0) {
                    sky++;
                }
            }
            double skyShare = CameraAudit.share(sky, upper.size());
            if (CameraAudit.skyFails(skyShare)) {
                fail(unit, name + "-sky", String.format(Locale.ROOT, "%.0f%% of the upper half is sky", skyShare * 100));
            }
            lines.add("MEASURE " + site + " " + unit.viewpoint() + " " + (unit.set() == null ? "-" : unit.set()) + " " + name + "-sky "
                    + String.format(Locale.ROOT, "%.2f", skyShare));
        }
    }

    /** The point the effects of a set play at: SUBJECT_REACH ahead of the actor eye, or just before a block on the way. */
    private static Vec subject(World world, Vec head, float yaw, float pitch) {
        Vec direction = CameraAudit.direction(yaw, pitch);
        double distance = hit(world, head, direction, CameraAudit.SUBJECT_REACH, false);
        double reach = distance < 0 ? CameraAudit.SUBJECT_REACH : Math.max(0.0, distance - 0.6);
        return head.plus(direction.times(reach));
    }

    /** Distance to the first block hit along a ray, or -1 for none within reach. */
    private static double hit(World world, Vec from, Vec direction, double reach, boolean fluids) {
        RayTraceResult result = world.rayTraceBlocks(new Location(world, from.x(), from.y(), from.z()), vector(direction), reach,
                fluids ? FluidCollisionMode.ALWAYS : FluidCollisionMode.NEVER, true);
        if (result == null || result.getHitBlock() == null) {
            return -1;
        }
        return result.getHitPosition().distance(vector(from));
    }

    /** Mean block light of the open cells over solid ground within 3 blocks of the start, on the start's level +-1. */
    private static double padLight(World world, Location actor) {
        int total = 0;
        int cells = 0;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    Block cell = world.getBlockAt(actor.getBlockX() + dx, actor.getBlockY() + dy, actor.getBlockZ() + dz);
                    if (cell.isPassable() && !cell.getRelative(0, -1, 0).isPassable()) {
                        total += cell.getLightFromBlocks();
                        cells++;
                        break;
                    }
                }
            }
        }
        return cells == 0 ? 0.0 : total / (double) cells;
    }

    /** The first opaque cell within the camera's near clearance of the eye, or null when the eye is free. */
    private static Block buried(World world, Vec eye) {
        double reach = CameraAudit.EYE_CLEARANCE;
        double[][] offsets = {{0, 0, 0}, {reach, 0, 0}, {-reach, 0, 0}, {0, reach, 0}, {0, -reach, 0}, {0, 0, reach}, {0, 0, -reach}};
        for (double[] offset : offsets) {
            Block cell = world.getBlockAt((int) Math.floor(eye.x() + offset[0]), (int) Math.floor(eye.y() + offset[1]),
                    (int) Math.floor(eye.z() + offset[2]));
            if (Sightline.opaqueForEye(cell)) {
                return cell;
            }
        }
        return null;
    }

    private static Vector vector(Vec vec) {
        return new Vector(vec.x(), vec.y(), vec.z());
    }

    private static String key(Block block) {
        return block.getType().getKey().getKey();
    }
}
