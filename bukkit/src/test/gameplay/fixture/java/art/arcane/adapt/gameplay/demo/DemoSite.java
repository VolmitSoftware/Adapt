package art.arcane.adapt.gameplay.demo;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * One recording site parsed from {@code demo-sites/<id>.json}. Every coordinate except {@link #anchor} is relative to the
 * anchor, integer cells with inclusive corners; y 0 is the feet cell of the default actor start. A site has one or more
 * {@link Viewpoint}s; a set is built at one of them, and every set-relative coordinate resolves against that viewpoint.
 */
public record DemoSite(String id, String world, Cell anchor, List<String> biomes, Box box, int margin, List<Pad> pads,
        List<Viewpoint> viewpoints, Map<String, String> assign, List<String> walls, List<String> spread, Views views, int time,
        List<String> weathers, Night night, List<Pen> pens, List<Backdrop> backdrop, List<Feature> features, List<String> sets, List<String> skills) {
    public static final String OVERWORLD = "minecraft:overworld";
    public static final String NETHER = "minecraft:the_nether";
    public static final Pattern ID = Pattern.compile("^[a-z0-9]+(-[a-z0-9]+)*$");
    public static final Set<String> BACKDROP_TYPES = Set.of("SHEEP", "PIG", "CHICKEN", "HORSE", "GOAT", "RABBIT", "LLAMA");
    public static final Set<String> WEATHERS = Set.of("clear", "rain", "thunder");
    public static final int PEN_MIN_DISTANCE = 26;
    public static final int PEN_MAX_REACH = 44;
    public static final int SNAPSHOT_GROWTH_Y = 4;
    public static final int RING_WIDTH = 4;
    public static final int SWEEP_GROWTH_XZ = 32;
    public static final int SWEEP_GROWTH_UP = 16;
    public static final int SWEEP_GROWTH_DOWN = 8;
    public static final int WORK_ZONE_GROWTH = 3;
    public static final int WORK_ZONE_DEPTH = 4;

    public DemoSite {
        biomes = List.copyOf(biomes);
        pads = List.copyOf(pads);
        viewpoints = List.copyOf(viewpoints);
        assign = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(assign));
        walls = List.copyOf(walls);
        spread = List.copyOf(spread);
        weathers = List.copyOf(weathers);
        pens = List.copyOf(pens);
        backdrop = List.copyOf(backdrop);
        features = List.copyOf(features);
        sets = List.copyOf(sets);
        skills = List.copyOf(skills);
    }

    public boolean pinned() {
        return anchor != null;
    }

    public boolean nether() {
        return NETHER.equals(world);
    }

    /** The pad holding column (0, 0); validation guarantees exactly one. */
    public Pad homePad() {
        for (Pad pad : pads) {
            if (pad.rect().contains(0, 0)) {
                return pad;
            }
        }
        throw new IllegalStateException("Site " + id + " has no home pad");
    }

    public DemoSite withAnchor(Cell value) {
        return new DemoSite(id, world, value, biomes, box, margin, pads, viewpoints, assign, walls, spread, views, time, weathers, night, pens,
                backdrop, features, sets, skills);
    }

    /** Every camera band of every viewpoint, in file order: the volumes dressers keep clear. */
    public List<CameraBand> cameraBands() {
        List<CameraBand> bands = new ArrayList<>();
        for (Viewpoint viewpoint : viewpoints) {
            bands.addAll(viewpoint.cameraBands());
        }
        return bands;
    }

    /** The first viewpoint, always at (0, 0, 0): where {@code demo site} and the S6/S7 views stand. */
    public Viewpoint homeViewpoint() {
        return viewpoints.getFirst();
    }

    public Viewpoint viewpoint(String viewpointId) {
        for (Viewpoint viewpoint : viewpoints) {
            if (viewpoint.id().equals(viewpointId)) {
                return viewpoint;
            }
        }
        throw new IllegalStateException("viewpoint " + viewpointId + " is not a viewpoint of site " + id);
    }

    /**
     * The viewpoint a set is built at (CONTRACT-STAGE 10.5): the site file's {@code assign} entry; else, for an open set
     * or a set the file lists in {@code spread}, with an entry key, the stable hash of the key; else the stable hash of the
     * set name. Hashes pick among the viewpoints
     * marked {@code hashed}, in file order.
     */
    public Assignment assignment(String set, String entryKey, boolean openSet) {
        String explicit = assign.get(set);
        if (explicit != null) {
            return new Assignment(viewpoint(explicit), "site");
        }
        List<Viewpoint> pool = new ArrayList<>();
        for (Viewpoint viewpoint : viewpoints) {
            if (viewpoint.hashed()) {
                pool.add(viewpoint);
            }
        }
        boolean byEntry = (openSet || spread.contains(set)) && entryKey != null && !entryKey.isEmpty();
        return new Assignment(pool.get(stableIndex(byEntry ? entryKey : set, pool.size())), byEntry ? "entry" : "set");
    }

    /** First 8 bytes of sha256("viewpoint\n" + text) as an unsigned big-endian number, modulo {@code count}. */
    public static int stableIndex(String text, int count) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(("viewpoint\n" + text).getBytes(StandardCharsets.UTF_8));
            long value = 0L;
            for (int index = 0; index < 8; index++) {
                value = (value << 8) | (digest[index] & 0xFFL);
            }
            return (int) Long.remainderUnsigned(value, count);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** V: the box grown by the margin in x and z and by 4 down and up. Snapshot, restore and digest cover it. */
    public Box snapshotVolume() {
        return box.grow(margin, SNAPSHOT_GROWTH_Y, SNAPSHOT_GROWTH_Y);
    }

    /** The outer bound of the ring R; R itself is this box minus V. */
    public Box ringBounds() {
        return snapshotVolume().grow(RING_WIDTH, RING_WIDTH, RING_WIDTH);
    }

    /** S: V grown by 32 in x and z, 16 up and 8 down. Entity sweep, baseline and forceload cover it. */
    public Box sweepVolume() {
        return snapshotVolume().grow(SWEEP_GROWTH_XZ, SWEEP_GROWTH_DOWN, SWEEP_GROWTH_UP);
    }

    /** W for one pad: its rect grown by 3, from pad.y - 4 to pad.y + clear. */
    public static Box workZone(Pad pad) {
        Rect rect = pad.rect().grow(WORK_ZONE_GROWTH);
        return new Box(rect.x1(), pad.y() - WORK_ZONE_DEPTH, rect.z1(), rect.x2(), pad.y() + pad.clear(), rect.z2());
    }

    public List<Box> workZones() {
        List<Box> zones = new ArrayList<>();
        for (Pad pad : pads) {
            zones.add(workZone(pad));
        }
        return zones;
    }

    public boolean hosts(String set) {
        return sets.contains(set);
    }

    /** A block cell; absolute for anchors, anchor-relative elsewhere. */
    public record Cell(int x, int y, int z) {
        public Cell offset(int dx, int dy, int dz) {
            return new Cell(x + dx, y + dy, z + dz);
        }
    }

    /** Horizontal rectangle, corners inclusive, x1 <= x2 and z1 <= z2. */
    public record Rect(int x1, int z1, int x2, int z2) {
        public boolean contains(int x, int z) {
            return x >= x1 && x <= x2 && z >= z1 && z <= z2;
        }

        public boolean contains(double x, double z) {
            return x >= x1 && x < x2 + 1 && z >= z1 && z < z2 + 1;
        }

        public boolean inside(Rect outer) {
            return x1 >= outer.x1 && x2 <= outer.x2 && z1 >= outer.z1 && z2 <= outer.z2;
        }

        public Rect grow(int amount) {
            return new Rect(x1 - amount, z1 - amount, x2 + amount, z2 + amount);
        }

        /** Chebyshev gap between two rectangles in coordinate steps; 0 when they touch or overlap. */
        public int distance(Rect other) {
            int gapX = Math.max(0, Math.max(other.x1 - x2, x1 - other.x2));
            int gapZ = Math.max(0, Math.max(other.z1 - z2, z1 - other.z2));
            return Math.max(gapX, gapZ);
        }

        public int width() {
            return x2 - x1 + 1;
        }

        public int depth() {
            return z2 - z1 + 1;
        }
    }

    /** A volume of cells, corners inclusive. */
    public record Box(int x1, int y1, int z1, int x2, int y2, int z2) {
        public Box grow(int xz, int down, int up) {
            return new Box(x1 - xz, y1 - down, z1 - xz, x2 + xz, y2 + up, z2 + xz);
        }

        public Box shift(Cell by) {
            return new Box(x1 + by.x(), y1 + by.y(), z1 + by.z(), x2 + by.x(), y2 + by.y(), z2 + by.z());
        }

        public Box clampY(int minY, int maxY) {
            return new Box(x1, Math.max(minY, y1), z1, x2, Math.min(maxY, y2), z2);
        }

        public boolean contains(int x, int y, int z) {
            return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
        }

        public boolean containsColumn(int x, int z) {
            return x >= x1 && x <= x2 && z >= z1 && z <= z2;
        }

        public boolean intersects(Box other) {
            return x1 <= other.x2 && x2 >= other.x1 && y1 <= other.y2 && y2 >= other.y1 && z1 <= other.z2 && z2 >= other.z1;
        }

        public Rect footprint() {
            return new Rect(x1, z1, x2, z2);
        }

        public int sizeX() {
            return x2 - x1 + 1;
        }

        public int sizeY() {
            return y2 - y1 + 1;
        }

        public int sizeZ() {
            return z2 - z1 + 1;
        }

        public long volume() {
            return (long) sizeX() * sizeY() * sizeZ();
        }

        /** Index of a cell in digest order: y ascending, then z, then x. */
        public int index(int x, int y, int z) {
            return ((y - y1) * sizeZ() + (z - z1)) * sizeX() + (x - x1);
        }
    }

    public record Pad(Rect rect, int y, int clear, String medium) {
        public boolean water() {
            return "water".equals(medium);
        }
    }

    public record CameraBand(Rect rect, int y1, int y2) {
    }

    /**
     * An actor start and the camera bands that go with it. {@code at} is the feet cell of the set start (0.5, 0, 0.5) when a
     * set is built here, so set builders, set poses and scenario coordinates resolve against anchor + at. There is no
     * rotation: the work face is north of every viewpoint.
     */
    public record Viewpoint(String id, Cell at, boolean hashed, List<CameraBand> cameraBands) {
        public Viewpoint {
            cameraBands = List.copyOf(cameraBands);
        }
    }

    /** A set's viewpoint and how it was chosen: {@code site} (the file's assign), {@code entry}, {@code set} or {@code request}. */
    public record Assignment(Viewpoint viewpoint, String by) {
    }

    public record Range(int min, int max) {
    }

    public record Views(Range north, Range west) {
    }

    public record Night(int time, boolean lights) {
    }

    public record Pen(String id, Rect rect, String fence) {
    }

    public record Backdrop(String type, double x, double z, String pen) {
    }

    public record Feature(String kind, String id, int x, int y, int z) {
    }

    /**
     * Parses one site file; every problem found is appended to {@code problems} with the site id in front, and null is
     * returned when any was found.
     */
    public static DemoSite parse(String expectedId, JsonObject json, List<String> problems) {
        Reader reader = new Reader(expectedId, problems);
        int before = problems.size();
        String id = reader.string(json, "id");
        if (id != null && !id.equals(expectedId)) {
            reader.problem("id " + id + " differs from the file name");
        }
        if (id != null && (!ID.matcher(id).matches() || id.equals(DemoSites.FLAT_ID))) {
            reader.problem("id " + id + " is not a valid site id");
        }
        String world = reader.string(json, "world");
        if (world != null && !world.equals(OVERWORLD) && !world.equals(NETHER)) {
            reader.problem("world " + world + " is neither " + OVERWORLD + " nor " + NETHER);
        }
        Cell anchor = json.has("anchor") && json.get("anchor").isJsonNull() ? null : reader.cell(json, "anchor");
        List<String> biomes = reader.strings(json, "biomes");
        Box box = reader.box(json, "box");
        int margin = reader.integer(json, "margin");
        List<Pad> pads = reader.pads(json);
        List<Viewpoint> viewpoints = reader.viewpoints(json);
        Map<String, String> assign = reader.assign(json);
        List<String> walls = reader.strings(json, "walls");
        List<String> spread = json.has("spread") ? reader.strings(json, "spread") : List.of();
        Views views = reader.views(json);
        int time = reader.integer(json, "time");
        List<String> weathers = reader.strings(json, "weathers");
        Night night = reader.night(json);
        List<Pen> pens = reader.pens(json);
        List<Backdrop> backdrop = reader.backdrop(json);
        List<Feature> features = reader.features(json);
        List<String> sets = reader.strings(json, "sets");
        List<String> skills = reader.strings(json, "skills");
        if (problems.size() > before) {
            return null;
        }
        DemoSite site = new DemoSite(id, world, anchor, biomes, box, margin, pads, viewpoints, assign, walls, spread, views, time, weathers, night,
                pens,
                backdrop, features, sets, skills);
        site.validate(problems);
        return problems.size() > before ? null : site;
    }

    /** Geometry and value rules of CONTRACT-STAGE 10.1 that need only this file. */
    void validate(List<String> problems) {
        Reader reader = new Reader(id, problems);
        if (box.x1() > box.x2() || box.y1() > box.y2() || box.z1() > box.z2()) {
            reader.problem("box corners are not ordered");
        }
        if (!box.contains(0, 0, 0)) {
            reader.problem("box does not contain (0, 0, 0)");
        }
        if (box.x1() < -64 || box.x2() > 64 || box.z1() < -64 || box.z2() > 64) {
            reader.problem("box reaches beyond 64 blocks horizontally");
        }
        if (box.y1() < -24 || box.y1() > 0 || box.y2() < 0 || box.y2() > 56) {
            reader.problem("box y must satisfy -24 <= y1 <= 0 <= y2 <= 56");
        }
        if (margin < 8 || margin > 16) {
            reader.problem("margin " + margin + " is outside 8..16");
        }
        int homes = 0;
        for (Pad pad : pads) {
            Rect rect = pad.rect();
            if (!ordered(rect)) {
                reader.problem("pad rect " + rect + " corners are not ordered");
            }
            if (!rect.inside(box.footprint()) || pad.y() < box.y1() || pad.y() > box.y2()) {
                reader.problem("pad " + rect + " at y " + pad.y() + " lies outside the box");
            }
            if (pad.clear() < 1) {
                reader.problem("pad " + rect + " clear must be at least 1");
            }
            if (!pad.medium().equals("air") && !pad.medium().equals("water")) {
                reader.problem("pad medium " + pad.medium() + " is neither air nor water");
            }
            if (rect.contains(0, 0)) {
                homes++;
            }
        }
        if (homes != 1) {
            reader.problem(homes + " pads contain column (0, 0); exactly one must");
        }
        validateViewpoints(reader);
        if (views.north().min() > views.north().max() || views.west().min() > views.west().max()) {
            reader.problem("views min exceeds max");
        }
        if (time < 0 || time > 23999) {
            reader.problem("time " + time + " is outside 0..23999");
        }
        if (!WEATHERS.containsAll(weathers) || !weathers.contains("clear")) {
            reader.problem("weathers " + weathers + " must be a subset of clear, rain, thunder containing clear");
        }
        if (nether() && !weathers.equals(List.of("clear"))) {
            reader.problem("Nether weathers must be [clear]");
        }
        if (night != null && (night.time() < 13000 || night.time() > 23000)) {
            reader.problem("night time " + night.time() + " is outside 13000..23000");
        }
        if (nether() && night != null) {
            reader.problem("Nether night must be null");
        }
        Rect footprint = box.footprint();
        Rect reach = footprint.grow(PEN_MAX_REACH);
        List<String> penIds = new ArrayList<>();
        for (Pen pen : pens) {
            if (penIds.contains(pen.id())) {
                reader.problem("pen " + pen.id() + " is listed twice");
            }
            penIds.add(pen.id());
            if (!ordered(pen.rect())) {
                reader.problem("pen " + pen.id() + " corners are not ordered");
            }
            if (pen.rect().distance(footprint) < PEN_MIN_DISTANCE) {
                reader.problem("pen " + pen.id() + " is " + pen.rect().distance(footprint) + " blocks from the box, less than "
                        + PEN_MIN_DISTANCE);
            }
            if (!pen.rect().inside(reach)) {
                reader.problem("pen " + pen.id() + " reaches beyond the box grown by " + PEN_MAX_REACH);
            }
        }
        for (Backdrop animal : backdrop) {
            if (!BACKDROP_TYPES.contains(animal.type())) {
                reader.problem("backdrop type " + animal.type() + " is not allowed");
            }
            Pen pen = null;
            for (Pen candidate : pens) {
                if (candidate.id().equals(animal.pen())) {
                    pen = candidate;
                }
            }
            if (pen == null) {
                reader.problem("backdrop pen " + animal.pen() + " does not exist");
            } else if (!pen.rect().contains(animal.x(), animal.z())) {
                reader.problem("backdrop " + animal.type() + " at " + animal.x() + ", " + animal.z() + " lies outside pen " + pen.id());
            }
        }
        for (Feature feature : features) {
            if (!feature.kind().equals("structure") && !feature.kind().equals("block")) {
                reader.problem("feature kind " + feature.kind() + " is neither structure nor block");
            }
        }
    }

    private void validateViewpoints(Reader reader) {
        if (viewpoints.isEmpty()) {
            reader.problem("viewpoints must hold at least one viewpoint");
            return;
        }
        if (!homeViewpoint().at().equals(new Cell(0, 0, 0))) {
            reader.problem("the first viewpoint must be at [0, 0, 0]");
        }
        List<String> ids = new ArrayList<>();
        boolean hashed = false;
        for (Viewpoint viewpoint : viewpoints) {
            String name = "viewpoint " + viewpoint.id();
            if (!ID.matcher(viewpoint.id()).matches()) {
                reader.problem(name + " is not a valid viewpoint id");
            }
            if (ids.contains(viewpoint.id())) {
                reader.problem(name + " is listed twice");
            }
            ids.add(viewpoint.id());
            hashed |= viewpoint.hashed();
            Cell at = viewpoint.at();
            if (!box.contains(at.x(), at.y(), at.z())) {
                reader.problem(name + " at " + at + " lies outside the box");
            }
            boolean standing = false;
            for (Pad pad : pads) {
                standing |= pad.rect().contains(at.x(), at.z()) && pad.y() == at.y();
            }
            // The home viewpoint is the anchor itself; cliff and shore start their sets above it, on the ledge or the dock.
            if (!standing && viewpoint != homeViewpoint()) {
                reader.problem(name + " at " + at + " does not stand on a pad at its y");
            }
            for (CameraBand band : viewpoint.cameraBands()) {
                if (!ordered(band.rect()) || band.y1() > band.y2()) {
                    reader.problem(name + " camera band " + band.rect() + " corners are not ordered");
                }
                Box volume = snapshotVolume();
                if (!band.rect().inside(volume.footprint()) || band.y1() < volume.y1() || band.y2() > volume.y2()) {
                    reader.problem(name + " camera band " + band.rect() + " lies outside the snapshot volume");
                }
            }
        }
        if (!hashed) {
            reader.problem("no viewpoint is hashed; at least one must take the sets the site file does not assign");
        }
        for (Map.Entry<String, String> entry : assign.entrySet()) {
            if (!ids.contains(entry.getValue())) {
                reader.problem("assign " + entry.getKey() + " names viewpoint " + entry.getValue() + ", which does not exist");
            }
        }
        for (String set : spread) {
            if (assign.containsKey(set)) {
                reader.problem("spread " + set + " is also assigned to a viewpoint");
            }
        }
    }

    private static boolean ordered(Rect rect) {
        return rect.x1() <= rect.x2() && rect.z1() <= rect.z2();
    }

    /** Typed field access that records a problem instead of throwing. */
    private static final class Reader {
        private final String id;
        private final List<String> problems;

        Reader(String id, List<String> problems) {
            this.id = id;
            this.problems = problems;
        }

        void problem(String text) {
            problems.add(id + ": " + text);
        }

        String string(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                problem(key + " must be a string");
                return null;
            }
            return value.getAsString();
        }

        int integer(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                problem(key + " must be an integer");
                return 0;
            }
            return integer(value, key);
        }

        int integer(JsonElement value, String key) {
            double number = value.getAsDouble();
            if (number != Math.rint(number)) {
                problem(key + " must be an integer, not " + number);
            }
            return (int) number;
        }

        double number(JsonElement value, String key) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
                problem(key + " must be a number");
                return 0D;
            }
            return value.getAsDouble();
        }

        boolean bool(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
                problem(key + " must be true or false");
                return false;
            }
            return value.getAsBoolean();
        }

        List<String> strings(JsonObject json, String key) {
            JsonArray array = array(json, key);
            List<String> values = new ArrayList<>();
            if (array == null) {
                return values;
            }
            for (JsonElement element : array) {
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
                    problem(key + " must hold strings");
                } else {
                    values.add(element.getAsString());
                }
            }
            return values;
        }

        JsonArray array(JsonObject json, String key) {
            JsonElement value = json.get(key);
            if (value == null || !value.isJsonArray()) {
                problem(key + " must be a list");
                return null;
            }
            return value.getAsJsonArray();
        }

        JsonObject object(JsonElement value, String key) {
            if (value == null || !value.isJsonObject()) {
                problem(key + " must be an object");
                return new JsonObject();
            }
            return value.getAsJsonObject();
        }

        int[] ints(JsonElement value, String key, int count) {
            int[] values = new int[count];
            if (value == null || !value.isJsonArray() || value.getAsJsonArray().size() != count) {
                problem(key + " must be a list of " + count + " integers");
                return values;
            }
            JsonArray array = value.getAsJsonArray();
            for (int index = 0; index < count; index++) {
                JsonElement element = array.get(index);
                if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
                    problem(key + " must be a list of " + count + " integers");
                    return values;
                }
                values[index] = integer(element, key);
            }
            return values;
        }

        Cell cell(JsonObject json, String key) {
            int[] values = ints(json.get(key), key, 3);
            return new Cell(values[0], values[1], values[2]);
        }

        Box box(JsonObject json, String key) {
            int[] values = ints(json.get(key), key, 6);
            return new Box(values[0], values[1], values[2], values[3], values[4], values[5]);
        }

        Rect rect(JsonElement value, String key) {
            int[] values = ints(value, key, 4);
            return new Rect(values[0], values[1], values[2], values[3]);
        }

        List<Pad> pads(JsonObject json) {
            List<Pad> pads = new ArrayList<>();
            JsonArray array = array(json, "pads");
            if (array == null) {
                return pads;
            }
            for (JsonElement element : array) {
                JsonObject pad = object(element, "pads entry");
                String medium = string(pad, "medium");
                pads.add(new Pad(rect(pad.get("rect"), "pad rect"), integer(pad, "y"), integer(pad, "clear"), medium == null ? "" : medium));
            }
            return pads;
        }

        List<CameraBand> bands(JsonObject json) {
            List<CameraBand> bands = new ArrayList<>();
            JsonArray array = array(json, "cameraBands");
            if (array == null) {
                return bands;
            }
            for (JsonElement element : array) {
                JsonObject band = object(element, "cameraBands entry");
                int[] y = ints(band.get("y"), "camera band y", 2);
                bands.add(new CameraBand(rect(band.get("rect"), "camera band rect"), y[0], y[1]));
            }
            return bands;
        }

        List<Viewpoint> viewpoints(JsonObject json) {
            List<Viewpoint> viewpoints = new ArrayList<>();
            JsonArray array = array(json, "viewpoints");
            if (array == null) {
                return viewpoints;
            }
            for (JsonElement element : array) {
                JsonObject viewpoint = object(element, "viewpoints entry");
                String viewpointId = string(viewpoint, "id");
                viewpoints.add(new Viewpoint(viewpointId == null ? "" : viewpointId, cell(viewpoint, "at"), bool(viewpoint, "hashed"),
                        bands(viewpoint)));
            }
            return viewpoints;
        }

        Map<String, String> assign(JsonObject json) {
            Map<String, String> assign = new LinkedHashMap<>();
            JsonObject object = object(json.get("assign"), "assign");
            for (Map.Entry<String, JsonElement> entry : object.entrySet()) {
                JsonElement value = entry.getValue();
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
                    problem("assign " + entry.getKey() + " must name a viewpoint");
                } else {
                    assign.put(entry.getKey(), value.getAsString());
                }
            }
            return assign;
        }

        Views views(JsonObject json) {
            JsonObject views = object(json.get("views"), "views");
            return new Views(range(views.get("north"), "views.north"), range(views.get("west"), "views.west"));
        }

        Range range(JsonElement value, String key) {
            JsonObject range = object(value, key);
            return new Range(integer(range, "min"), integer(range, "max"));
        }

        Night night(JsonObject json) {
            JsonElement value = json.get("night");
            if (value == null) {
                problem("night must be present (an object or null)");
                return null;
            }
            if (value.isJsonNull()) {
                return null;
            }
            JsonObject night = object(value, "night");
            return new Night(integer(night, "time"), bool(night, "lights"));
        }

        List<Pen> pens(JsonObject json) {
            List<Pen> pens = new ArrayList<>();
            JsonArray array = array(json, "pens");
            if (array == null) {
                return pens;
            }
            for (JsonElement element : array) {
                JsonObject pen = object(element, "pens entry");
                String penId = string(pen, "id");
                String fence = string(pen, "fence");
                pens.add(new Pen(penId == null ? "" : penId, rect(pen.get("rect"), "pen rect"), fence == null ? "" : fence));
            }
            return pens;
        }

        List<Backdrop> backdrop(JsonObject json) {
            List<Backdrop> animals = new ArrayList<>();
            JsonArray array = array(json, "backdrop");
            if (array == null) {
                return animals;
            }
            for (JsonElement element : array) {
                JsonObject animal = object(element, "backdrop entry");
                String type = string(animal, "type");
                String pen = string(animal, "pen");
                JsonElement at = animal.get("at");
                double x = 0D;
                double z = 0D;
                if (at == null || !at.isJsonArray() || at.getAsJsonArray().size() != 2) {
                    problem("backdrop at must be [x, z]");
                } else {
                    x = number(at.getAsJsonArray().get(0), "backdrop at");
                    z = number(at.getAsJsonArray().get(1), "backdrop at");
                }
                animals.add(new Backdrop(type == null ? "" : type, x, z, pen == null ? "" : pen));
            }
            return animals;
        }

        List<Feature> features(JsonObject json) {
            List<Feature> features = new ArrayList<>();
            JsonArray array = array(json, "features");
            if (array == null) {
                return features;
            }
            for (JsonElement element : array) {
                JsonObject feature = object(element, "features entry");
                String kind = string(feature, "kind");
                String key = string(feature, "id");
                int[] at = ints(feature.get("at"), "feature at", 3);
                features.add(new Feature(kind == null ? "" : kind, key == null ? "" : key, at[0], at[1], at[2]));
            }
            return features;
        }
    }
}
