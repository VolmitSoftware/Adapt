package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The site catalog: {@code demo-sites/world.json} plus one file per listed site, read from the fixture jar (no directory
 * listing), validated as CONTRACT-STAGE 10.1 describes. A catalog with problems keeps its problems and its sitesSha256,
 * so {@code demo worlds} still reports the hash while the site routes refuse with the first problem.
 */
public final class DemoSites {
    public static final String FLAT_ID = "flat";
    public static final String FOLDER = "demo-sites/";
    public static final int OVERWORLD_SPACING = 150;
    public static final int QUARRY_CAVE_SPACING = 64;
    public static final int NETHER_SPACING = 96;
    /** The reserved site for flat lane servers; its anchor y is found when it is first activated. */
    public static final DemoSite FLAT = new DemoSite(FLAT_ID, DemoSite.OVERWORLD, null, List.of(),
            new DemoSite.Box(-15, -3, -60, 15, 32, 10), 0,
            List.of(new DemoSite.Pad(new DemoSite.Rect(-15, -60, 15, 10), 0, 32, "air")),
            List.of(new DemoSite.Viewpoint("home", new DemoSite.Cell(0, 0, 0), true, List.of())), Map.of(), List.of(), List.of(),
            new DemoSite.Views(new DemoSite.Range(0, 191), new DemoSite.Range(0, 191)), 6000, List.of("clear", "rain", "thunder"),
            new DemoSite.Night(18000, false), List.of(), List.of(), List.of(), List.of(), List.of());

    private final WorldConfig config;
    private final Map<String, DemoSite> sites;
    private final List<String> problems;
    private final String sitesSha256;

    private DemoSites(WorldConfig config, Map<String, DemoSite> sites, List<String> problems, String sitesSha256) {
        this.config = config;
        this.sites = sites;
        this.problems = List.copyOf(problems);
        this.sitesSha256 = sitesSha256;
    }

    /** world.json fields the fixture uses. */
    public record WorldConfig(int format, String mc, Long seed, String paper, String template, String manifestSha256, String defaultSite,
            String netherSite, List<String> openSets, String spawnSite, List<String> sites, List<Keep> keep) {
    }

    public record Keep(String world, DemoSite.Cell at, int radiusChunks, String why) {
    }

    /**
     * Reads and validates the catalog. {@code resource} maps a jar path to its bytes or null; {@code registeredSets} is every
     * set name DemoSets knows, or null to skip the registration rules.
     */
    public static DemoSites load(Function<String, byte[]> resource, Collection<String> registeredSets) {
        List<String> problems = new ArrayList<>();
        byte[] worldBytes = resource.apply(FOLDER + "world.json");
        if (worldBytes == null) {
            problems.add("demo-sites/world.json is missing from the fixture jar");
            return new DemoSites(null, Map.of(), problems, null);
        }
        ByteArrayOutputStream hashed = new ByteArrayOutputStream();
        hashed.writeBytes(worldBytes);
        WorldConfig config = parseWorld(worldBytes, problems);
        Map<String, DemoSite> sites = new LinkedHashMap<>();
        if (config != null) {
            for (String id : config.sites()) {
                byte[] bytes = resource.apply(FOLDER + id + ".json");
                hashed.writeBytes((id + "\n").getBytes(StandardCharsets.UTF_8));
                if (bytes == null) {
                    problems.add(id + ": demo-sites/" + id + ".json is missing from the fixture jar");
                    continue;
                }
                hashed.writeBytes(bytes);
                hashed.writeBytes("\n".getBytes(StandardCharsets.UTF_8));
                JsonObject json = parseObject(bytes, id + ".json", problems);
                if (json == null) {
                    continue;
                }
                if (sites.containsKey(id)) {
                    problems.add("world.json lists " + id + " twice");
                    continue;
                }
                DemoSite site = DemoSite.parse(id, json, problems);
                if (site != null) {
                    sites.put(id, site);
                }
            }
            validateCatalog(config, sites, registeredSets, problems);
        }
        return new DemoSites(config, sites, problems, sha256(hashed.toByteArray()));
    }

    static WorldConfig parseWorld(byte[] bytes, List<String> problems) {
        JsonObject json = parseObject(bytes, "world.json", problems);
        if (json == null) {
            return null;
        }
        int before = problems.size();
        int format = json.has("format") && json.get("format").isJsonPrimitive() ? json.get("format").getAsInt() : -1;
        if (format != 1) {
            problems.add("world.json format " + format + " is not 1");
        }
        WorldConfig config = new WorldConfig(format, text(json, "mc"), json.has("seed") && !json.get("seed").isJsonNull()
                ? json.get("seed").getAsLong() : null, text(json, "paper"), text(json, "template"), text(json, "manifestSha256"),
                text(json, "defaultSite"), text(json, "netherSite"), strings(json, "openSets", problems), text(json, "spawnSite"),
                strings(json, "sites", problems), keeps(json, problems));
        for (String key : List.of("defaultSite", "netherSite", "spawnSite")) {
            if (text(json, key) == null) {
                problems.add("world.json " + key + " must name a site");
            }
        }
        return problems.size() > before ? null : config;
    }

    private static List<Keep> keeps(JsonObject json, List<String> problems) {
        List<Keep> keeps = new ArrayList<>();
        JsonElement value = json.get("keep");
        if (value == null || !value.isJsonArray()) {
            problems.add("world.json keep must be a list");
            return keeps;
        }
        for (JsonElement element : value.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                problems.add("world.json keep entries must be objects");
                continue;
            }
            JsonObject keep = element.getAsJsonObject();
            JsonArray at = keep.has("at") && keep.get("at").isJsonArray() ? keep.getAsJsonArray("at") : null;
            int radius = keep.has("radiusChunks") ? keep.get("radiusChunks").getAsInt() : 0;
            if (at == null || at.size() != 3 || radius < 1 || radius > 8) {
                problems.add("world.json keep entry " + keep + " needs at [x, y, z] and radiusChunks 1..8");
                continue;
            }
            keeps.add(new Keep(text(keep, "world"), new DemoSite.Cell(at.get(0).getAsInt(), at.get(1).getAsInt(), at.get(2).getAsInt()),
                    radius, text(keep, "why")));
        }
        return keeps;
    }

    static void validateCatalog(WorldConfig config, Map<String, DemoSite> sites, Collection<String> registeredSets, List<String> problems) {
        checkNamed(config.defaultSite(), "defaultSite", DemoSite.OVERWORLD, sites, problems);
        checkNamed(config.netherSite(), "netherSite", DemoSite.NETHER, sites, problems);
        checkNamed(config.spawnSite(), "spawnSite", DemoSite.OVERWORLD, sites, problems);
        Map<String, String> setOwners = new HashMap<>();
        Map<String, String> skillOwners = new HashMap<>();
        for (DemoSite site : sites.values()) {
            for (String set : site.sets()) {
                String owner = setOwners.putIfAbsent(set, site.id());
                if (owner != null) {
                    problems.add("set " + set + " is listed by both " + owner + " and " + site.id());
                }
                if (config.openSets().contains(set)) {
                    problems.add("open set " + set + " is listed in " + site.id() + " sets");
                }
                if (registeredSets != null && !registeredSets.contains(set)) {
                    problems.add("set " + set + " of " + site.id() + " is not a registered demo set");
                }
            }
            for (String set : site.assign().keySet()) {
                if (!site.sets().contains(set) && !config.openSets().contains(set)) {
                    problems.add(site.id() + ": assign " + set + " is neither hosted by the site nor an open set");
                }
            }
            for (String set : site.walls()) {
                if (!site.sets().contains(set) && !config.openSets().contains(set)) {
                    problems.add(site.id() + ": walls " + set + " is neither hosted by the site nor an open set");
                }
            }
            for (String set : site.spread()) {
                if (!site.sets().contains(set)) {
                    problems.add(site.id() + ": spread " + set + " is not hosted by the site");
                }
            }
            for (String skill : site.skills()) {
                String owner = skillOwners.putIfAbsent(skill, site.id());
                if (owner != null) {
                    problems.add("skill " + skill + " is listed by both " + owner + " and " + site.id());
                }
            }
        }
        if (registeredSets != null) {
            for (String set : registeredSets) {
                if (!config.openSets().contains(set) && !setOwners.containsKey(set)) {
                    problems.add("registered set " + set + " is hosted by no site");
                }
            }
        }
        List<DemoSite> pinned = new ArrayList<>();
        for (DemoSite site : sites.values()) {
            if (site.pinned()) {
                pinned.add(site);
            }
        }
        for (int first = 0; first < pinned.size(); first++) {
            for (int second = first + 1; second < pinned.size(); second++) {
                String problem = spacingProblem(pinned.get(first), pinned.get(second));
                if (problem != null) {
                    problems.add(problem);
                }
            }
        }
    }

    /** The spacing rule for two pinned sites, or null when they satisfy it. */
    static String spacingProblem(DemoSite first, DemoSite second) {
        if (!first.world().equals(second.world())) {
            return null;
        }
        double dx = first.anchor().x() - second.anchor().x();
        double dz = first.anchor().z() - second.anchor().z();
        double distance = Math.sqrt(dx * dx + dz * dz);
        int required = first.nether() ? NETHER_SPACING
                : Set.of(first.id(), second.id()).equals(Set.of("quarry", "cave")) ? QUARRY_CAVE_SPACING : OVERWORLD_SPACING;
        if (distance < required) {
            return first.id() + " and " + second.id() + " are " + Math.round(distance) + " apart, less than " + required;
        }
        DemoSite.Box firstSweep = first.sweepVolume().shift(first.anchor());
        DemoSite.Box secondSweep = second.sweepVolume().shift(second.anchor());
        if (firstSweep.intersects(secondSweep)) {
            return first.id() + " and " + second.id() + " sweep volumes intersect";
        }
        return null;
    }

    private static void checkNamed(String id, String key, String world, Map<String, DemoSite> sites, List<String> problems) {
        DemoSite site = sites.get(id);
        if (site == null) {
            problems.add("world.json " + key + " " + id + " is not a listed site");
        } else if (!site.world().equals(world)) {
            problems.add("world.json " + key + " " + id + " is not in " + world);
        }
    }

    public boolean valid() {
        return problems.isEmpty();
    }

    public List<String> problems() {
        return problems;
    }

    /** Null when world.json is missing. */
    public String sitesSha256() {
        return sitesSha256;
    }

    public WorldConfig config() {
        return config;
    }

    public Collection<DemoSite> sites() {
        return sites.values();
    }

    public Optional<DemoSite> find(String id) {
        return Optional.ofNullable(sites.get(id));
    }

    public boolean openSet(String set) {
        return config != null && config.openSets().contains(set);
    }

    /** sha256 of the bytes, lowercase hex. */
    public static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The dresser seed: the first 8 bytes of sha256("worldSeed:id") as a signed big-endian long. */
    public static long dresserSeed(long worldSeed, String id) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((worldSeed + ":" + id).getBytes(StandardCharsets.UTF_8));
            long seed = 0L;
            for (int index = 0; index < 8; index++) {
                seed = (seed << 8) | (digest[index] & 0xFFL);
            }
            return seed;
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The per-site entries of a template manifest ({@code plugins/AdaptGameplayFixture/template.json}). */
    public record TemplateSite(String world, DemoSite.Cell anchor, String digest) {
    }

    public static Map<String, TemplateSite> templateSites(byte[] manifest) {
        List<String> problems = new ArrayList<>();
        JsonObject json = parseObject(manifest, "template.json", problems);
        if (json == null) {
            throw new IllegalStateException(problems.getFirst());
        }
        Map<String, TemplateSite> entries = new HashMap<>();
        JsonObject sites = json.has("sites") && json.get("sites").isJsonObject() ? json.getAsJsonObject("sites") : new JsonObject();
        for (Map.Entry<String, JsonElement> entry : sites.entrySet()) {
            JsonObject site = entry.getValue().getAsJsonObject();
            JsonArray anchor = site.getAsJsonArray("anchor");
            entries.put(entry.getKey(), new TemplateSite(text(site, "world"),
                    new DemoSite.Cell(anchor.get(0).getAsInt(), anchor.get(1).getAsInt(), anchor.get(2).getAsInt()), text(site, "digest")));
        }
        return entries;
    }

    private static JsonObject parseObject(byte[] bytes, String name, List<String> problems) {
        try {
            JsonElement element = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!element.isJsonObject()) {
                problems.add(name + " is not a JSON object");
                return null;
            }
            return element.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException failure) {
            problems.add(name + " is not valid JSON: " + failure.getMessage());
            return null;
        }
    }

    private static String text(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    private static List<String> strings(JsonObject json, String key, List<String> problems) {
        List<String> values = new ArrayList<>();
        JsonElement value = json.get(key);
        if (value == null || !value.isJsonArray()) {
            problems.add("world.json " + key + " must be a list");
            return values;
        }
        for (JsonElement element : value.getAsJsonArray()) {
            values.add(element.getAsString());
        }
        return values;
    }
}
