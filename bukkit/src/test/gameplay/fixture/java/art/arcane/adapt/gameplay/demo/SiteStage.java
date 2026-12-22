package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.gameplay.FixtureVersion;
import art.arcane.adapt.gameplay.PaperFallback;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

/**
 * The stage's site state: which site is current, its snapshot, journal and forceloads, and the template the stage was
 * cloned from. Site errors are thrown as IllegalStateException with the contract's message.
 */
public final class SiteStage implements Listener {
    public static final String MARKER = "world-build";
    public static final String TEMPLATE = "template.json";
    public static final int RANDOM_TICK_SPEED = 3;

    private final Plugin plugin;
    private final SiteJournal journal = new SiteJournal();
    private final Map<String, SiteSnapshot> snapshots = new HashMap<>();
    private final Map<String, DemoSite> anchoredFlat = new HashMap<>();
    private final List<long[]> forced = new ArrayList<>();
    private DemoSites sites;
    private Map<String, DemoSites.TemplateSite> template;
    private boolean worldBuild;
    private DemoSite current;
    private World currentWorld;
    private long newChunks;

    public SiteStage(Plugin plugin) {
        this.plugin = plugin;
    }

    /** What activating a site did. */
    public record Activation(DemoSite site, World world, boolean switched, boolean first, String digest, int restored, int journal,
            int baseline) {
    }

    /** Reads the catalog and template.json; a template stage keeps random ticks off until each site's first capture. */
    public void enable(List<String> registeredSets) {
        sites = DemoSites.load(SiteStage::resource, registeredSets);
        File folder = plugin.getDataFolder();
        worldBuild = new File(folder, MARKER).isFile();
        File manifest = new File(folder, TEMPLATE);
        template = null;
        if (manifest.isFile()) {
            try {
                template = DemoSites.templateSites(Files.readAllBytes(manifest.toPath()));
            } catch (IOException | RuntimeException failure) {
                throw new IllegalStateException("template.json is unreadable: " + failure.getMessage(), failure);
            }
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Bukkit.getPluginManager().registerEvents(journal, plugin);
        Bukkit.getPluginManager().registerEvents(new BackdropGuard(), plugin);
        if (template != null || worldBuild) {
            for (World world : Bukkit.getWorlds()) {
                FixtureVersion.freezeDemoWorld(world);
                FixtureVersion.resetDemoRules(world, 0);
            }
        }
    }

    private static byte[] resource(String path) {
        try (InputStream stream = SiteStage.class.getClassLoader().getResourceAsStream(path)) {
            return stream == null ? null : stream.readAllBytes();
        } catch (IOException failure) {
            return null;
        }
    }

    public DemoSites sites() {
        return sites;
    }

    public boolean worldBuild() {
        return worldBuild;
    }

    public DemoSite current() {
        return current;
    }

    public World currentWorld() {
        return currentWorld;
    }

    public long newChunks() {
        return newChunks;
    }

    public SiteSnapshot snapshot() {
        return current == null ? null : snapshots.get(current.id());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void chunkLoad(ChunkLoadEvent event) {
        if (event.isNewChunk()) {
            newChunks++;
        }
    }

    /** The site of an id with its anchor, after the catalog, pin, world and template checks. */
    public DemoSite resolve(String id, boolean checkTemplate) {
        if (!sites.valid()) {
            throw new IllegalStateException("sites invalid " + sites.problems().getFirst());
        }
        if (DemoSites.FLAT_ID.equals(id)) {
            return flat();
        }
        DemoSite site = sites.find(id).orElseThrow(() -> new IllegalStateException("site unknown " + id));
        if (!site.pinned()) {
            throw new IllegalStateException("site unpinned " + id);
        }
        world(site);
        if (checkTemplate && !worldBuild) {
            DemoSites.TemplateSite entry = template == null ? null : template.get(id);
            if (entry == null) {
                throw new IllegalStateException("site unbuilt " + id);
            }
            if (!entry.anchor().equals(site.anchor())) {
                throw new IllegalStateException("site stale " + id);
            }
        }
        return site;
    }

    private DemoSite flat() {
        World overworld = Bukkit.getWorlds().getFirst();
        if (overworld.getWorldType() != WorldType.FLAT) {
            throw new IllegalStateException("site flat requires a flat overworld");
        }
        return anchoredFlat.computeIfAbsent(DemoSites.FLAT_ID,
                ignored -> DemoSites.FLAT.withAnchor(new DemoSite.Cell(0, overworld.getHighestBlockYAt(0, 0) + 1, 0)));
    }

    public World world(DemoSite site) {
        World world = PaperFallback.world(NamespacedKey.fromString(site.world()));
        if (world == null) {
            throw new IllegalStateException("site world " + site.world() + " not loaded");
        }
        return world;
    }

    /** {@code demo site} and the activation step of {@code demo set}. */
    public Activation activate(String id) {
        DemoSite site = resolve(id, true);
        World world = world(site);
        boolean switched = current == null || !current.id().equals(site.id());
        int restored = 0;
        int replayed = 0;
        if (current != null && switched) {
            leave();
        }
        forceload(world, site);
        SiteSnapshot snapshot = snapshots.get(site.id());
        boolean first = snapshot == null;
        if (first) {
            String expected = expectedDigest(site);
            if (expected != null) {
                String actual = SiteSnapshot.liveDigest(world, site);
                if (!actual.equals(expected)) {
                    unforce();
                    throw new IllegalStateException("site drift " + site.id() + " expected=" + expected + " actual=" + actual);
                }
            }
            snapshot = SiteSnapshot.capture(world, site);
            snapshots.put(site.id(), snapshot);
            current = site;
            currentWorld = world;
            journal.begin(snapshot);
        } else {
            current = site;
            currentWorld = world;
            if (switched) {
                journal.begin(snapshot);
            }
            Restore result = restore(snapshot);
            restored = result.blocks();
            replayed = result.journal();
        }
        applyWorldState(site, world);
        return new Activation(site, world, switched, first, snapshot.digest(), restored, replayed, snapshot.baselineCount());
    }

    /** Restores the current site ({@code demo reset}). */
    public Restore resetCurrent() {
        if (current == null) {
            throw new IllegalStateException("no site is active; run demo site <id> first");
        }
        Restore result = restore(snapshots.get(current.id()));
        applyWorldState(current, currentWorld);
        return result;
    }

    public record Restore(int blocks, int journal) {
    }

    private Restore restore(SiteSnapshot snapshot) {
        boolean overflow = journal.overflowed();
        boolean ringTouched = journal.ringTouched();
        SiteSnapshot.Restore result = snapshot.restore();
        int replayed = journal.replay();
        String dirty = result.dirty();
        if (dirty == null && overflow) {
            dirty = "journal-overflow";
        }
        if (dirty == null && (ringTouched || snapshot.checkDue())) {
            dirty = snapshot.dirtyReason(expectedDigest(snapshot.site()) == null ? snapshot.digest() : expectedDigest(snapshot.site()));
        }
        if (dirty != null) {
            throw new IllegalStateException("site dirty " + snapshot.site().id() + " " + dirty);
        }
        return new Restore(result.blocks(), replayed);
    }

    /** Restores and releases the current site, leaving no site current; a switch to another site starts with this. */
    private void leave() {
        if (current == null) {
            return;
        }
        DemoSite leaving = current;
        try {
            restore(snapshots.get(leaving.id()));
        } finally {
            journal.stop();
            unforce();
            current = null;
            currentWorld = null;
        }
    }

    /**
     * Forgets a site's snapshot without restoring it, so the next {@code demo site} captures the world as it is now.
     * site-build calls this before dressing; otherwise the snapshot taken before the build would undo the dressing.
     */
    public void discard(String id) {
        if (current != null && current.id().equals(id)) {
            journal.stop();
            unforce();
            current = null;
            currentWorld = null;
        }
        snapshots.remove(id);
    }

    private String expectedDigest(DemoSite site) {
        if (worldBuild || template == null || DemoSites.FLAT_ID.equals(site.id())) {
            return null;
        }
        DemoSites.TemplateSite entry = template.get(site.id());
        return entry == null ? null : entry.digest();
    }

    /** Removes the non-baseline entities of the current site's S, keeping the given ids. */
    public int sweep(Set<UUID> keep) {
        SiteSnapshot snapshot = snapshot();
        return snapshot == null ? 0 : snapshot.sweep(keep);
    }

    /** Freezes both dimensions, NORMAL difficulty, the site's time by the vanilla command, clear weather in the overworld. */
    public void applyWorldState(DemoSite site, World world) {
        for (World loaded : Bukkit.getWorlds()) {
            if (loaded.getEnvironment() == World.Environment.NORMAL || loaded.getEnvironment() == World.Environment.NETHER) {
                FixtureVersion.freezeDemoWorld(loaded);
                FixtureVersion.resetDemoRules(loaded, worldBuild ? 0 : RANDOM_TICK_SPEED);
                loaded.setDifficulty(Difficulty.NORMAL);
            }
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute in " + site.world() + " run time set " + site.time());
        if (!site.nether()) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "execute in " + site.world() + " run weather clear");
        }
    }

    private void forceload(World world, DemoSite site) {
        DemoSite.Box sweep = SiteSnapshot.clamp(site.sweepVolume().shift(site.anchor()), world);
        for (int cx = sweep.x1() >> 4; cx <= sweep.x2() >> 4; cx++) {
            for (int cz = sweep.z1() >> 4; cz <= sweep.z2() >> 4; cz++) {
                if (!world.isChunkForceLoaded(cx, cz)) {
                    world.setChunkForceLoaded(cx, cz, true);
                    forced.add(new long[] {cx, cz});
                }
                world.getChunkAt(cx, cz).getEntities();
            }
        }
        currentWorld = world;
    }

    private void unforce() {
        World world = currentWorld;
        if (world != null) {
            for (long[] chunk : forced) {
                world.setChunkForceLoaded((int) chunk[0], (int) chunk[1], false);
            }
        }
        forced.clear();
    }

    /** {@code demo site-digest}: hashes the live V, forceloading only while it reads when the site is not current. */
    public String siteDigest(String id) {
        DemoSite site = resolve(id, false);
        World world = world(site);
        boolean isCurrent = current != null && current.id().equals(site.id());
        List<long[]> added = new ArrayList<>();
        if (!isCurrent) {
            DemoSite.Box volume = SiteSnapshot.absoluteVolume(site, world);
            for (int cx = volume.x1() >> 4; cx <= volume.x2() >> 4; cx++) {
                for (int cz = volume.z1() >> 4; cz <= volume.z2() >> 4; cz++) {
                    if (!world.isChunkForceLoaded(cx, cz)) {
                        world.setChunkForceLoaded(cx, cz, true);
                        added.add(new long[] {cx, cz});
                    }
                }
            }
        }
        try {
            String digest = SiteSnapshot.liveDigest(world, site);
            SiteSnapshot snapshot = snapshots.get(site.id());
            int[] changed = snapshot == null ? new int[] {-1, -1} : snapshot.changedCounts();
            return "ADAPT_QA DEMO SITE_DIGEST " + site.id() + " " + digest + " blocks=" + SiteSnapshot.blockCount(world, site) + " changed="
                    + changed[0] + " outside=" + changed[1];
        } finally {
            for (long[] chunk : added) {
                world.setChunkForceLoaded((int) chunk[0], (int) chunk[1], false);
            }
        }
    }

    /** {@code demo sightline}: eye and aim point relative to {@code anchor} (the studio's origin) on the current site. */
    public String sightline(DemoSite.Cell anchor, double x, double y, double z, double tx, double ty, double tz) {
        if (current == null) {
            throw new IllegalStateException("no site is active; run demo site <id> first");
        }
        Sightline.Verdict verdict = Sightline.test(currentWorld, new Vector(anchor.x() + x, anchor.y() + y, anchor.z() + z),
                new Vector(anchor.x() + tx, anchor.y() + ty, anchor.z() + tz));
        return "ADAPT_QA DEMO SIGHTLINE " + verdict.reply(anchor);
    }

    /** {@code demo worlds}. */
    @SuppressWarnings("deprecation")
    public String worlds() {
        JsonObject reply = new JsonObject();
        reply.addProperty("paper", Bukkit.getVersion());
        reply.addProperty("dataVersion", Bukkit.getUnsafe().getDataVersion());
        reply.addProperty("sitesSha256", sites.sitesSha256());
        reply.addProperty("newChunks", newChunks);
        JsonArray worlds = new JsonArray();
        Path root = Path.of("").toAbsolutePath().normalize();
        for (World world : Bukkit.getWorlds()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("key", world.getKey().toString());
            entry.addProperty("environment", world.getEnvironment().name());
            Path folder = world.getWorldFolder().toPath().toAbsolutePath().normalize();
            entry.addProperty("folder", folder.startsWith(root) ? root.relativize(folder).toString() : folder.toString());
            entry.addProperty("seed", world.getSeed());
            entry.addProperty("generator", world.getWorldType() == WorldType.FLAT ? "flat" : "normal");
            worlds.add(entry);
        }
        reply.add("worlds", worlds);
        return "ADAPT_QA DEMO WORLDS " + reply;
    }

    /** Pens of the current site as absolute boxes, for the walk-in planner. */
    public List<org.bukkit.util.BoundingBox> penBounds() {
        List<org.bukkit.util.BoundingBox> pens = new ArrayList<>();
        if (current == null) {
            return pens;
        }
        DemoSite.Cell anchor = current.anchor();
        for (DemoSite.Pen pen : current.pens()) {
            DemoSite.Rect rect = pen.rect();
            pens.add(new org.bukkit.util.BoundingBox(anchor.x() + rect.x1(), currentWorld.getMinHeight(), anchor.z() + rect.z1(),
                    anchor.x() + rect.x2() + 1, currentWorld.getMaxHeight(), anchor.z() + rect.z2() + 1));
        }
        return pens;
    }
}
