package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.FixtureVersion;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Painting;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

/**
 * {@code demo site-build <id>} on a world-build server: generate the kept chunks, dress, clean the work zone, clear the
 * area of mobs, fence the pens and place the backdrop, let the site settle, then hash V. One job at a time, stepped once
 * per tick; every call after the first polls it.
 */
public final class SiteBuild {
    public static final int KEEP_CHUNKS = 14;
    public static final int CLEAR_RADIUS = 220;
    private static final int IN_FLIGHT = 32;
    private static final int SETTLE_TICKS = 20;
    private static final int SETTLE_TRIES = 10;
    private static final String PREFIX = "ADAPT_QA DEMO SITE_BUILD ";

    private enum Phase {
        SURVEY, GENERATE, DRESS, ENTITIES, SETTLE, DONE
    }

    private final Plugin plugin;
    private final SiteStage stage;
    private final DemoSite site;
    private final World world;
    private final Deque<long[]> queue = new ArrayDeque<>();
    private final List<CompletableFuture<Chunk>> inFlight = new ArrayList<>();
    private final List<Chunk> waitingEntities = new ArrayList<>();
    private final List<long[]> forced = new ArrayList<>();
    private final JsonObject checks = new JsonObject();
    private Phase phase;
    private SiteSurvey survey;
    private BukkitTask task;
    private int total;
    private int done;
    private boolean dressed;
    private int removedEntities;
    private int backdrop;
    private int settleWait;
    private int settleTries;
    private String lastDigest;
    private BlockData[] lastCells;
    private String reply;

    private SiteBuild(Plugin plugin, SiteStage stage, DemoSite site, World world) {
        this.plugin = plugin;
        this.stage = stage;
        this.site = site;
        this.world = world;
    }

    /** Validates the request and starts the job; the caller keeps it and polls. */
    public static SiteBuild start(Plugin plugin, SiteStage stage, String id) {
        if (!new File(plugin.getDataFolder(), SiteStage.MARKER).isFile()) {
            throw new IllegalStateException("site-build runs only on a world-build server");
        }
        if (!stage.sites().valid()) {
            throw new IllegalStateException("sites invalid " + stage.sites().problems().getFirst());
        }
        DemoSite site = stage.sites().find(id).orElseThrow(() -> new IllegalStateException("site unknown " + id));
        World world = stage.world(site);
        stage.discard(site.id());
        SiteBuild job = new SiteBuild(plugin, stage, site, world);
        for (World loaded : Bukkit.getWorlds()) {
            FixtureVersion.freezeDemoWorld(loaded);
            FixtureVersion.resetDemoRules(loaded, 0);
        }
        if (!site.pinned()) {
            List<DemoSite> pinned = new ArrayList<>();
            for (DemoSite other : stage.sites().sites()) {
                if (other.pinned()) {
                    pinned.add(other);
                }
            }
            job.survey = SiteSurvey.start(plugin, world, site, pinned);
            job.phase = Phase.SURVEY;
        } else {
            job.queueKeptChunks();
            job.phase = Phase.GENERATE;
        }
        job.task = Bukkit.getScheduler().runTaskTimer(plugin, job::step, 1L, 1L);
        return job;
    }

    public String id() {
        return site.id();
    }

    public boolean finished() {
        return phase == Phase.DONE;
    }

    public void cancel() {
        if (task != null) {
            task.cancel();
        }
        if (survey != null) {
            survey.cancel();
        }
        release();
        phase = Phase.DONE;
    }

    /** The reply for this poll. */
    public String poll() {
        if (reply != null) {
            return reply;
        }
        return switch (phase) {
            case SURVEY -> PREFIX + site.id() + " PENDING survey";
            case GENERATE -> PREFIX + site.id() + " PENDING generate " + done + "/" + total;
            case DRESS -> PREFIX + site.id() + " PENDING dress";
            case ENTITIES -> PREFIX + site.id() + " PENDING entities " + done + "/" + total;
            case SETTLE -> PREFIX + site.id() + " PENDING settle " + settleTries + "/" + SETTLE_TRIES;
            case DONE -> PREFIX + site.id() + " PENDING finishing";
        };
    }

    private void step() {
        try {
            switch (phase) {
                case SURVEY -> stepSurvey();
                case GENERATE -> stepChunks(true);
                case DRESS -> dress();
                case ENTITIES -> stepChunks(false);
                case SETTLE -> stepSettle();
                case DONE -> task.cancel();
            }
        } catch (RuntimeException failure) {
            plugin.getLogger().log(Level.SEVERE, "site-build " + site.id() + " failed", failure);
            checks.addProperty("error", String.valueOf(failure.getMessage()));
            finish(false);
        }
    }

    private void stepSurvey() {
        String result = survey.poll();
        if (result.startsWith(SiteSurvey.DONE)) {
            String body = result.substring(SiteSurvey.DONE.length()).trim();
            JsonObject candidates = new JsonObject();
            candidates.add("candidates", body.isEmpty() ? new JsonArray() : JsonParser.parseString(body));
            reply = PREFIX + site.id() + " UNPINNED " + candidates;
            phase = Phase.DONE;
            task.cancel();
        }
    }

    /** Every chunk within 14 of a chunk that intersects S, plus the keep entries of world.json. */
    private void queueKeptChunks() {
        Set<Long> chunks = new LinkedHashSet<>();
        DemoSite.Box sweep = site.sweepVolume().shift(site.anchor());
        for (int cx = (sweep.x1() >> 4) - KEEP_CHUNKS; cx <= (sweep.x2() >> 4) + KEEP_CHUNKS; cx++) {
            for (int cz = (sweep.z1() >> 4) - KEEP_CHUNKS; cz <= (sweep.z2() >> 4) + KEEP_CHUNKS; cz++) {
                chunks.add(((long) cx << 32) | (cz & 0xFFFFFFFFL));
            }
        }
        for (DemoSites.Keep keep : stage.sites().config().keep()) {
            if (site.world().equals(keep.world())) {
                int kx = keep.at().x() >> 4;
                int kz = keep.at().z() >> 4;
                for (int cx = kx - keep.radiusChunks(); cx <= kx + keep.radiusChunks(); cx++) {
                    for (int cz = kz - keep.radiusChunks(); cz <= kz + keep.radiusChunks(); cz++) {
                        chunks.add(((long) cx << 32) | (cz & 0xFFFFFFFFL));
                    }
                }
            }
        }
        for (long key : chunks) {
            queue.add(new long[] {key >> 32, (int) key});
        }
        total = queue.size();
        done = 0;
    }

    /** Within the clear radius of the anchor, for the mob sweep. */
    private void queueClearChunks() {
        int ax = site.anchor().x();
        int az = site.anchor().z();
        int reach = CLEAR_RADIUS + 16;
        for (int cx = (ax - reach) >> 4; cx <= (ax + reach) >> 4; cx++) {
            for (int cz = (az - reach) >> 4; cz <= (az + reach) >> 4; cz++) {
                double nearestX = Math.max(cx << 4, Math.min(ax, (cx << 4) + 15));
                double nearestZ = Math.max(cz << 4, Math.min(az, (cz << 4) + 15));
                if (Math.hypot(nearestX - ax, nearestZ - az) <= CLEAR_RADIUS) {
                    queue.add(new long[] {cx, cz});
                }
            }
        }
        total = queue.size();
        done = 0;
    }

    /** Loads chunks with a bounded number in flight; in the entity phase each stays ticketed until its entities are loaded. */
    private void stepChunks(boolean generate) {
        inFlight.removeIf(future -> {
            if (!future.isDone()) {
                return false;
            }
            Chunk chunk = future.join();
            if (generate) {
                done++;
            } else {
                chunk.addPluginChunkTicket(plugin);
                waitingEntities.add(chunk);
            }
            return true;
        });
        waitingEntities.removeIf(chunk -> {
            if (!chunk.isEntitiesLoaded()) {
                return false;
            }
            for (Entity entity : chunk.getEntities()) {
                if (removable(entity)) {
                    entity.remove();
                    removedEntities++;
                }
            }
            chunk.removePluginChunkTicket(plugin);
            done++;
            return true;
        });
        while (inFlight.size() + waitingEntities.size() < IN_FLIGHT && !queue.isEmpty()) {
            long[] chunk = queue.poll();
            inFlight.add(world.getChunkAtAsync((int) chunk[0], (int) chunk[1], true));
        }
        if (queue.isEmpty() && inFlight.isEmpty() && waitingEntities.isEmpty()) {
            if (generate) {
                phase = Phase.DRESS;
            } else {
                placeBackdrop();
                phase = Phase.SETTLE;
                settleWait = SETTLE_TICKS;
            }
        }
    }

    private boolean removable(Entity entity) {
        if (entity instanceof Player || entity instanceof ItemFrame || entity instanceof GlowItemFrame || entity instanceof Painting) {
            return false;
        }
        Location at = entity.getLocation();
        return Math.hypot(at.getX() - site.anchor().x(), at.getZ() - site.anchor().z()) <= CLEAR_RADIUS;
    }

    /** Pre-dress checks, the dresser, the work-zone clean-out; then the mob sweep starts. */
    private void dress() {
        DemoSite.Box sweep = SiteSnapshot.clamp(site.sweepVolume().shift(site.anchor()), world);
        for (int cx = sweep.x1() >> 4; cx <= sweep.x2() >> 4; cx++) {
            for (int cz = sweep.z1() >> 4; cz <= sweep.z2() >> 4; cz++) {
                if (!world.isChunkForceLoaded(cx, cz)) {
                    world.setChunkForceLoaded(cx, cz, true);
                    forced.add(new long[] {cx, cz});
                }
                world.getChunkAt(cx, cz);
            }
        }
        record(SiteChecks.run(world, site, SiteChecks.Phase.PRE));
        SiteShaping shape = SiteShaping.forSite(world, site, stage.sites().config().sites().indexOf(site.id()));
        SiteDresser dresser = SiteDresser.forSite(site.id()).orElse(null);
        if (dresser != null) {
            dresser.dress(shape);
            dressed = true;
        }
        cleanWorkZone(shape);
        if (dresser == null || !dresser.buildsPens()) {
            for (DemoSite.Pen pen : site.pens()) {
                Material fence = Material.matchMaterial(pen.fence());
                if (fence == null || !Tag.FENCES.isTagged(fence)) {
                    throw new IllegalStateException("pen " + pen.id() + " fence " + pen.fence() + " is not a fence");
                }
                shape.fence(pen.rect(), fence, null);
            }
        }
        shape.settleCover();
        if (stage.sites().config().spawnSite().equals(site.id())) {
            world.setSpawnLocation(site.anchor().x(), site.anchor().y(), site.anchor().z());
        }
        queueClearChunks();
        phase = Phase.ENTITIES;
    }

    /** S8: no ore, logs, leaves or crops in any work zone, and no fluid except water on water pads (features kept). */
    private void cleanWorkZone(SiteShaping shape) {
        BlockData host = (site.nether() ? Material.NETHERRACK : Material.STONE).createBlockData();
        BlockData filler = (site.nether() ? Material.NETHERRACK : Material.DIRT).createBlockData();
        BlockData air = Material.AIR.createBlockData();
        BlockData water = Material.WATER.createBlockData();
        for (DemoSite.Pad pad : site.pads()) {
            DemoSite.Box zone = DemoSite.workZone(pad);
            shape.replaceOres(zone, host);
            for (int x = zone.x1(); x <= zone.x2(); x++) {
                for (int y = zone.y1(); y <= zone.y2(); y++) {
                    for (int z = zone.z1(); z <= zone.z2(); z++) {
                        if (feature(x, y, z)) {
                            continue;
                        }
                        Block block = shape.block(x, y, z);
                        Material type = block.getType();
                        boolean waterPad = pad.water() && pad.rect().contains(x, z);
                        if (Tag.LOGS.isTagged(type) || Tag.LEAVES.isTagged(type) || Tag.CROPS.isTagged(type)) {
                            block.setBlockData(waterPad && y >= pad.y() ? water : air, false);
                        } else if (type == Material.LAVA || type == Material.WATER && !waterPad) {
                            block.setBlockData(y < pad.y() ? filler : waterPad ? water : air, false);
                        } else if (!waterPad && block.getBlockData() instanceof Waterlogged logged && logged.isWaterlogged()) {
                            logged.setWaterlogged(false);
                            block.setBlockData(logged, false);
                        }
                    }
                }
            }
        }
    }

    private boolean feature(int x, int y, int z) {
        for (DemoSite.Feature feature : site.features()) {
            if (feature.kind().equals("block") && feature.x() == x && feature.y() == y && feature.z() == z) {
                return true;
            }
        }
        return false;
    }

    private void placeBackdrop() {
        SiteShaping shape = SiteShaping.forSite(world, site, stage.sites().config().sites().indexOf(site.id()));
        for (DemoSite.Backdrop animal : site.backdrop()) {
            int x = (int) Math.floor(animal.x());
            int z = (int) Math.floor(animal.z());
            int y = shape.ground(x, z) + 1;
            Location at = new Location(world, site.anchor().x() + animal.x(), site.anchor().y() + y, site.anchor().z() + animal.z(), 180f, 0f);
            Entity entity = world.spawnEntity(at, EntityType.valueOf(animal.type().toUpperCase(Locale.ROOT)), false);
            entity.addScoreboardTag(BackdropGuard.TAG);
            entity.setInvulnerable(true);
            entity.setPersistent(true);
            if (entity instanceof LivingEntity living) {
                living.setRemoveWhenFarAway(false);
                living.setAI(true);
            }
            backdrop++;
        }
    }

    /** Reads V every SETTLE_TICKS until two reads in a row agree, so flowing water and falling blocks are done first. */
    private void stepSettle() {
        if (--settleWait > 0) {
            return;
        }
        DemoSite.Box volume = SiteSnapshot.absoluteVolume(site, world);
        BlockData[] cells = SiteSnapshot.read(world, volume);
        settleTries++;
        String change = lastCells == null ? "first read" : firstChange(volume, lastCells, cells);
        lastCells = cells;
        if (change == null) {
            lastDigest = SiteSnapshot.liveDigest(world, site);
            record(SiteChecks.run(world, site, SiteChecks.Phase.POST));
            finish(true);
            return;
        }
        if (settleTries >= SETTLE_TRIES) {
            checks.addProperty("settle", "V still changing after " + SETTLE_TRIES * SETTLE_TICKS + " ticks: " + change);
            finish(false);
            return;
        }
        settleWait = SETTLE_TICKS;
    }

    /** Null when both reads agree, otherwise the changed cell count and the first changed cell, anchor-relative. */
    private String firstChange(DemoSite.Box volume, BlockData[] before, BlockData[] after) {
        int changed = 0;
        int first = -1;
        for (int index = 0; index < after.length; index++) {
            if (!after[index].equals(before[index])) {
                changed++;
                if (first < 0) {
                    first = index;
                }
            }
        }
        if (changed == 0) {
            return null;
        }
        int x = volume.x1() + first % volume.sizeX();
        int z = volume.z1() + (first / volume.sizeX()) % volume.sizeZ();
        int y = volume.y1() + first / (volume.sizeX() * volume.sizeZ());
        DemoSite.Cell anchor = site.anchor();
        return changed + " cells, first " + (x - anchor.x()) + "," + (y - anchor.y()) + "," + (z - anchor.z()) + " "
                + before[first].getAsString() + " -> " + after[first].getAsString();
    }

    private void record(List<SiteChecks.Check> results) {
        for (SiteChecks.Check check : results) {
            if (check.ok()) {
                checks.addProperty(check.id(), true);
            } else {
                checks.addProperty(check.id(), check.detail());
            }
        }
    }

    private void finish(boolean settled) {
        boolean failed = !settled;
        for (String key : checks.keySet()) {
            if (!checks.get(key).isJsonPrimitive() || !checks.get(key).getAsJsonPrimitive().isBoolean()) {
                failed = true;
            }
        }
        JsonObject body = new JsonObject();
        JsonArray anchor = new JsonArray();
        anchor.add(site.anchor().x());
        anchor.add(site.anchor().y());
        anchor.add(site.anchor().z());
        body.add("anchor", anchor);
        body.addProperty("dressed", dressed);
        if (!failed) {
            body.addProperty("digest", lastDigest);
            body.addProperty("removedEntities", removedEntities);
            body.addProperty("backdrop", backdrop);
        }
        body.add("checks", checks);
        reply = PREFIX + site.id() + (failed ? " FAILED " : " BUILT ") + body;
        release();
        phase = Phase.DONE;
        if (task != null) {
            task.cancel();
        }
    }

    private void release() {
        for (Chunk chunk : waitingEntities) {
            chunk.removePluginChunkTicket(plugin);
        }
        waitingEntities.clear();
        for (long[] chunk : forced) {
            world.setChunkForceLoaded((int) chunk[0], (int) chunk[1], false);
        }
        forced.clear();
    }
}
