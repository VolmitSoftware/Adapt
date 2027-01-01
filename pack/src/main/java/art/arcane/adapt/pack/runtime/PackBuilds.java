package art.arcane.adapt.pack.runtime;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.AdaptLog;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.asset.AssetCatalog;
import art.arcane.adapt.engine.asset.AssetSubscription;
import art.arcane.adapt.engine.asset.InstalledBundle;
import art.arcane.adapt.engine.asset.SkillLook;
import art.arcane.adapt.engine.asset.ThemeAssets;
import art.arcane.adapt.pack.bake.ArtPieces;
import art.arcane.adapt.pack.bake.BakeRequest;
import art.arcane.adapt.pack.bake.PackBake;
import art.arcane.adapt.pack.bake.PackPixels;
import art.arcane.adapt.pack.bake.PackValidator;
import art.arcane.adapt.pack.link.PackArtifact;
import art.arcane.adapt.pack.link.PackRelease;
import art.arcane.adapt.pack.link.PackSource;
import art.arcane.adapt.pack.manifest.PackManifest;
import art.arcane.adapt.pack.manifest.PackManifestReader;
import art.arcane.adapt.pack.manifest.PackManifests;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.util.common.scheduling.Tasks;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Keeps the server's pack built and chooses the pack it publishes. On start and on every catalog revision it reuses the
 * cached pack for that content or bakes one off the calling thread. A server whose own pack is the stock one (its hash is
 * the one the jar was built with) then serves, in this order, the first pack zip an operator put in the pack folder or
 * the copy fetched from {@code pack.releaseUrl}, when that pack validates and covers everything its own bake holds (see
 * {@link PackCoverage}); otherwise its own. The chosen zip is published as {@link PackSource} and its manifest, read
 * once, as {@link PackManifests}, both at once. The release is fetched at start, every {@link #REFETCH_TICKS} and after a
 * player fails to download it; players are sent there while the fetched copy is published and the last fetch worked.
 * A newer revision cancels a bake still running. A failed bake logs one error and keeps whatever was published before,
 * which at start is nothing, so menus stay chests.
 */
public final class PackBuilds {
    /** Twelve hours. */
    public static final int REFETCH_TICKS = 12 * 60 * 60 * 20;
    public static final String STOCK_SHA1 = "/art/arcane/adapt/pack/release.sha1";
    static final String RELEASE_FILE = "release/Adapt.Pack.zip";

    private final AssetCatalog catalog;
    private final String adapt;
    private final Path folder;
    private final PackCache cache;
    private final HostedPack hosted;
    private final PackRelease release;
    private final String stock;
    private final Executor executor;
    private final int threads;
    private final Baker baker;
    private final AtomicLong generation = new AtomicLong();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final PackSource source = new Source();
    private final PackManifests manifests = new Manifests();
    private final Object selecting = new Object();
    private volatile Built built;
    private volatile boolean reachable = true;
    private Own own;
    private PackCoverage ownCoverage;
    private AssetSubscription subscription;
    private TaskHandle refetching;
    private long scheduledRevision;
    private boolean running;

    /** What turns a request into a pack; {@link PackBake#build} outside tests. */
    @FunctionalInterface
    public interface Baker {
        PackBake.Result bake(BakeRequest request);
    }

    /** A pack to publish: its zip, its manifest, where it came from (null for the server's own) and whether it is the release. */
    private record Built(PackArtifact artifact, PackManifest manifest, String from, boolean hosted) {
    }

    /** The server's own pack for one revision, and whether it is the stock one. */
    private record Own(long ticket, String key, byte[] zip, Built built, boolean stock) {
    }

    /**
     * A server with Adapt {@code adapt} whose pack folder is {@code folder} (cached bakes in its {@code cache}), fetching
     * the release from {@code releaseUrl} (null for none), whose stock pack has the SHA-1 {@code stockSha1} (null when
     * unknown, so no other pack is ever served).
     */
    public PackBuilds(AssetCatalog catalog, String adapt, Path folder, URI releaseUrl, String stockSha1, Executor executor, int threads,
                      Baker baker) {
        this.catalog = catalog;
        this.adapt = adapt;
        this.folder = folder;
        this.cache = new PackCache(folder.resolve("cache"));
        this.hosted = releaseUrl == null ? null : new HostedPack(releaseUrl, folder.resolve(RELEASE_FILE));
        this.release = releaseUrl == null ? null : new PackRelease(releaseUrl.toString(), this::refetch);
        this.stock = stockSha1;
        this.executor = executor;
        this.threads = threads;
        this.baker = baker;
    }

    /**
     * Starts building the pack of {@code catalog} with Adapt {@code adapt} in the data folder's {@code pack} folder and
     * installs it as the pack source and manifest source. The release is fetched from {@code pack.releaseUrl} unless it
     * is blank, {@code pack.externalUrl} is set or the pack is merged. Returns null when the pack is off in the config.
     */
    public static PackBuilds install(AssetCatalog catalog, String adapt, Executor executor, String stockSha1) {
        AdaptConfig.Pack config = AdaptConfig.get().getPack();
        if (!config.isEnabled()) {
            return null;
        }
        boolean fetches = config.getExternalUrl().isEmpty() && !config.isMerged();
        URI releaseUrl = fetches ? releaseUrl(config.getReleaseUrl(), adapt) : null;
        PackBuilds builds = new PackBuilds(catalog, adapt, AdaptEnvironment.dataDirectory().resolve("pack"), releaseUrl, stockSha1, executor,
                config.bakeThreadCount(), PackBake::build);
        AdaptPorts.install(PackSource.class, builds.source());
        AdaptPorts.install(PackManifests.class, builds.manifests());
        builds.start();
        if (releaseUrl != null) {
            builds.refetching = Tasks.ar(builds::refetch, REFETCH_TICKS);
        }
        return builds;
    }

    /** Where the pack of Adapt {@code adapt} is released, by the configured {@code address}; null when blank or malformed. */
    static URI releaseUrl(String address, String adapt) {
        if (address.isEmpty()) {
            return null;
        }
        try {
            return URI.create(address.replace("{version}", adapt));
        } catch (IllegalArgumentException malformed) {
            AdaptLog.warn("pack.releaseUrl is not an address: " + malformed.getMessage());
            return null;
        }
    }

    /** The stock pack's SHA-1 stored next to {@code anchor}'s classes, or null when the jar holds none. */
    public static String stockSha1(Class<?> anchor) {
        try (InputStream in = anchor.getResourceAsStream(STOCK_SHA1)) {
            String text = in == null ? "" : new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim();
            return text.matches("[0-9a-f]{40}") ? text : null;
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** Stops building and removes the installed sources. */
    public void uninstall() {
        if (refetching != null) {
            refetching.cancel();
        }
        stop();
        AdaptPorts.uninstall(PackSource.class);
        AdaptPorts.uninstall(PackManifests.class);
    }

    public PackSource source() {
        return source;
    }

    public PackManifests manifests() {
        return manifests;
    }

    /** Where players are sent for the released pack, or null when the release is not fetched. */
    public PackRelease release() {
        return release;
    }

    public void start() {
        synchronized (this) {
            if (running) {
                return;
            }
            running = true;
            scheduledRevision = Long.MIN_VALUE;
            subscription = catalog.subscribe(this::changed);
            changed(catalog);
        }
        refetch();
    }

    public void stop() {
        boolean withdrawn;
        synchronized (this) {
            if (!running) {
                return;
            }
            running = false;
            generation.incrementAndGet();
            subscription.cancel();
            subscription = null;
            withdrawn = built != null;
            built = null;
        }
        if (withdrawn) {
            notifyListeners();
        }
    }

    /** Fetches the release again off the calling thread; nothing when there is no release or the builds are stopped. */
    public void refetch() {
        if (hosted != null && running) {
            executor.execute(this::fetch);
        }
    }

    private void fetch() {
        boolean changed = false;
        try {
            changed = hosted.fetch();
            reachable = true;
        } catch (IOException | RuntimeException failure) {
            reachable = false;
            warn("Could not fetch the Adapt pack from " + hosted.url() + ": " + failure.getMessage());
        }
        synchronized (selecting) {
            if (changed && own != null) {
                select(own);
            } else if (serveRelease()) {
                notifyListeners();
            }
        }
    }

    private synchronized void changed(AssetCatalog changed) {
        if (!running) {
            return;
        }
        long revision = changed.revision();
        if (revision == scheduledRevision) {
            return;
        }
        scheduledRevision = revision;
        long ticket = generation.incrementAndGet();
        executor.execute(() -> build(ticket));
    }

    private void build(long ticket) {
        BooleanSupplier cancelled = () -> generation.get() != ticket;
        try {
            if (cancelled.getAsBoolean()) {
                return;
            }
            long start = System.nanoTime();
            CatalogSnapshot snapshot = CatalogSnapshot.of(catalog);
            if (!PackBake.hasBuiltinArt(snapshot)) {
                AdaptLog.error("The asset catalog holds no Adapt kit art at revision " + snapshot.revision()
                        + "; the pack is not built and menus stay chests.");
                return;
            }
            BakeRequest request = BakeRequest.of(snapshot).withThreads(threads).withCancel(cancelled);
            String key = key(snapshot, request, adapt);
            Optional<PackCache.Entry> cached = cache.load(key);
            PackCache.Entry entry;
            if (cached.isPresent()) {
                entry = cached.get();
            } else {
                PackBake.Result result = baker.bake(request);
                entry = new PackCache.Entry(result.zip(), result.manifest().toJson());
                store(key, entry);
            }
            PackArtifact artifact = PackArtifact.of(entry.zip());
            Built bake = new Built(artifact, PackManifestReader.read(new StringReader(entry.manifest())), null, false);
            if (cancelled.getAsBoolean()) {
                return;
            }
            AdaptLog.info(String.format(Locale.ROOT, "%s Adapt pack in %.1f s: %.1f MB, sha1 %s.",
                    cached.isPresent() ? "Loaded the cached" : "Baked the", (System.nanoTime() - start) / 1e9,
                    artifact.size() / 1_048_576.0, artifact.sha1Hex()));
            synchronized (selecting) {
                own = new Own(ticket, key, entry.zip(), bake, artifact.sha1Hex().equals(stock));
                ownCoverage = null;
                select(own);
            }
        } catch (CancellationException superseded) {
            AdaptLog.debug("An Adapt pack bake was superseded by a newer asset revision.");
        } catch (RuntimeException | OutOfMemoryError | LinkageError failure) {
            if (!cancelled.getAsBoolean()) {
                AdaptLog.error("Could not build the Adapt resource pack; players keep chest menus: " + failure, failure);
            }
        }
    }

    /** Publishes the first pack zip in the pack folder, else the fetched release, that covers {@code own}; else {@code own}. */
    private void select(Own own) {
        Built chosen = null;
        if (own.stock()) {
            for (Path file : zips()) {
                chosen = accept(file.getFileName().toString(), file, null, own);
                if (chosen != null) {
                    break;
                }
            }
            byte[] fetched = chosen == null && hosted != null ? hosted.zip() : null;
            if (fetched != null) {
                chosen = accept(hosted.url().toString(), null, fetched, own);
            }
        }
        if (publish(own, chosen == null ? own.built() : chosen) && chosen != null) {
            AdaptLog.info(String.format(Locale.ROOT, "Using the Adapt pack %s: %.1f MB, sha1 %s, %d pages.", chosen.from(),
                    chosen.artifact().size() / 1_048_576.0, chosen.artifact().sha1Hex(), chosen.manifest().pages().size()));
        }
    }

    /**
     * The pack zip {@code name} (read from {@code file}, or {@code zip} when fetched) when it validates and covers
     * {@code own}; null after warning once why not.
     */
    private Built accept(String name, Path file, byte[] zip, Own own) {
        boolean fetched = file == null;
        try {
            byte[] bytes = fetched ? zip : Files.readAllBytes(file);
            PackArtifact artifact = PackArtifact.of(bytes);
            if (artifact.equals(own.built().artifact())) {
                return new Built(artifact, own.built().manifest(), name, fetched);
            }
            Map<String, byte[]> files = PackCache.unzip(bytes);
            List<String> problems = PackValidator.check(files);
            if (!problems.isEmpty()) {
                warn("Ignoring the Adapt pack " + name + ": it fails validation: " + problems.get(0));
                return null;
            }
            if (ownCoverage == null) {
                ownCoverage = PackCoverage.of(PackCache.unzip(own.zip()));
            }
            String missing = ownCoverage.missing(PackCoverage.of(files));
            if (missing != null) {
                warn("Ignoring the Adapt pack " + name + ": it has no " + missing);
                return null;
            }
            String manifest = new String(files.get(art.arcane.adapt.pack.bake.PackManifest.PATH), StandardCharsets.UTF_8);
            return new Built(artifact, PackManifestReader.read(new StringReader(manifest)), name, fetched);
        } catch (IOException | RuntimeException unreadable) {
            warn("Ignoring the Adapt pack " + name + ": it cannot be read: " + unreadable);
            return null;
        }
    }

    /** The zips in the pack folder, by file name. */
    private List<Path> zips() {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile)
                    .filter((Path file) -> file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                    .sorted(Comparator.comparing((Path file) -> file.getFileName().toString()))
                    .toList();
        } catch (IOException failure) {
            return List.of();
        }
    }

    /** Tells the release whether players should be sent there for the published pack; true when that changed. */
    private boolean serveRelease() {
        Built now = built;
        if (release == null || now == null) {
            return false;
        }
        boolean before = release.serves(now.artifact());
        release.serve(now.hosted() && reachable ? now.artifact().sha1Hex() : null);
        return before != release.serves(now.artifact());
    }

    private void warn(String line) {
        if (warned.add(line)) {
            AdaptLog.warn(line);
        }
    }

    private void store(String key, PackCache.Entry entry) {
        try {
            cache.store(key, entry);
        } catch (IOException failure) {
            AdaptLog.warn("Could not cache the Adapt pack in " + cache.directory() + ": " + failure.getMessage());
        }
    }

    private boolean publish(Own from, Built next) {
        synchronized (this) {
            if (!running || generation.get() != from.ticket()) {
                return false;
            }
            built = next;
        }
        cache.prune(from.key());
        serveRelease();
        notifyListeners();
        return true;
    }

    private void notifyListeners() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (RuntimeException failure) {
                AdaptLog.warn("An Adapt pack listener failed", failure);
            }
        }
    }

    private Runnable listen(Runnable changed) {
        listeners.add(changed);
        return () -> listeners.remove(changed);
    }

    /**
     * SHA-1 over everything the bake reads: its version, the Adapt version, the design, the fixed art, the catalog's hash
     * of every bundle and of every theme, generated ones included, and each registered skill's look, which its tint and
     * generated emblem and trim follow.
     */
    static String key(CatalogSnapshot snapshot, BakeRequest request, String adapt) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            text(digest, PackBake.VERSION);
            text(digest, adapt);
            text(digest, request.description());
            text(digest, request.design().hash());
            for (ArtPieces.Piece piece : request.art()) {
                text(digest, piece.path());
                text(digest, piece.role());
                digest.update(piece.png());
            }
            digest.update(PackPixels.bytes());
            for (InstalledBundle bundle : snapshot.bundles()) {
                text(digest, bundle.namespace());
                text(digest, bundle.hash());
            }
            for (Id skill : snapshot.themes()) {
                text(digest, skill.toString());
                text(digest, snapshot.theme(skill).map(ThemeAssets::hash).orElseThrow());
                text(digest, snapshot.look(skill).map((SkillLook look) -> look.rgb() + " " + look.icon()).orElse(""));
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-1 is unavailable", missing);
        }
    }

    private static void text(MessageDigest digest, String value) {
        digest.update(value.getBytes(StandardCharsets.UTF_8));
        digest.update((byte) 0);
    }

    private final class Source implements PackSource {
        @Override
        public Optional<PackArtifact> current() {
            Built now = built;
            return now == null ? Optional.empty() : Optional.of(now.artifact());
        }

        @Override
        public Runnable subscribe(Runnable changed) {
            return listen(changed);
        }
    }

    private final class Manifests implements PackManifests {
        @Override
        public Optional<PackManifest> current() {
            Built now = built;
            return now == null ? Optional.empty() : Optional.of(now.manifest());
        }

        @Override
        public Runnable subscribe(Runnable changed) {
            return listen(changed);
        }
    }
}
