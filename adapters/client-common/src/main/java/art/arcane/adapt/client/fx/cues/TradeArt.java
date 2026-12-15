package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;
import java.util.Set;

/**
 * Surfaces for the trade skills: enchanting glyph circles, pickaxe fractures and stone chips, excavation heaves,
 * discovery compass roses and survey rings, architect blueprint frames and crafting straps and soul crowns. The glyph
 * circle, chip trail, heave, rose, survey ring and frame also stand alone as {@code adapt:look/*} cues whose length is
 * their {@code ticks} argument.
 */
public final class TradeArt {
    public static final Id GLYPHS_CUE = Id.adapt("look/glyphs");
    public static final Id CHIPS_CUE = Id.adapt("look/chips");
    public static final Id HEAVE_CUE = Id.adapt("look/heave");
    public static final Id ROSE_CUE = Id.adapt("look/rose");
    public static final Id PING_CUE = Id.adapt("look/ping");
    public static final Id FRAME_CUE = Id.adapt("look/frame");
    static final Id GLYPHS = Shells.texture("glyph_ring");
    static final Id FRACTURE = Shells.texture("fracture");
    static final Id ROSE = Shells.texture("rose");
    static final Id BEZEL = Shells.texture("bezel");
    static final Id BLUEPRINT = Shells.texture("blueprint");
    static final Id STITCH = Shells.texture("stitch");
    static final Id FLAME = Shells.texture("flame_crown");
    static final Id CLEAVE = Shells.texture("cleave");
    static final Id NEEDLE = Shells.texture("needle");
    static final int CRACK = 0x2B2724;
    static final int SOUL = 0x7FE6F0;
    private static final double GRAVITY = 0.045D;
    private static final Set<String> TEXTURED = Set.of("stone", "cobblestone", "deepslate", "cobbled_deepslate", "andesite",
            "granite", "diorite", "tuff", "calcite", "netherrack", "blackstone", "end_stone", "obsidian", "dirt",
            "coarse_dirt", "rooted_dirt", "gravel", "sand", "red_sand", "clay", "mud", "packed_mud", "soul_sand", "soul_soil",
            "snow", "terracotta", "sandstone", "oak_planks", "spruce_planks", "amethyst_block", "iron_block", "gold_block",
            "copper_block", "coal_ore", "iron_ore", "copper_ore", "gold_ore", "redstone_ore", "lapis_ore", "diamond_ore",
            "emerald_ore", "deepslate_coal_ore", "deepslate_iron_ore", "deepslate_copper_ore", "deepslate_gold_ore",
            "deepslate_redstone_ore", "deepslate_lapis_ore", "deepslate_diamond_ore", "deepslate_emerald_ore",
            "nether_quartz_ore", "nether_gold_ore", "spawner", "lapis_block");

    private TradeArt() {
    }

    static void register() {
        look(GLYPHS_CUE, TradeArt::glyphsCue);
        look(CHIPS_CUE, TradeArt::chipsCue);
        look(HEAVE_CUE, TradeArt::heaveCue);
        look(ROSE_CUE, TradeArt::roseCue);
        look(PING_CUE, TradeArt::pingCue);
        look(FRAME_CUE, TradeArt::frameCue);
    }

    private static void look(Id id, CueSet.Drawing drawing) {
        CueRuntime.register(id, (CueInstance cue) -> {
            int ticks = Math.max(2, Math.min(200, cue.args().integer("ticks", 12)));
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                drawing.draw(kit);
            }
            return cue.age() + 1 < ticks;
        });
    }

    /** Eased share of the cue's life, 0 to 1. */
    static double eased(CueKit k) {
        return Shells.ease((k.age() + 1.0D) / k.lifetime());
    }

    /** A stable seed for this cue's random shapes, from where it plays. */
    static long seed(CueKit k) {
        Vec3 at = k.anchor();
        long bits = Double.doubleToLongBits(at.x() * 31.0D + at.y() * 17.0D + at.z() * 13.0D);
        return bits ^ (bits >>> 29) ^ 0x5DEECE66DL;
    }

    /** A flat circle of glyphs whose outer edge lies at {@code radius}, turned {@code turn} radians. */
    static void glyphRing(CueKit k, int slot, Vec3 center, double radius, double turn, double strength, int tint) {
        double outer = Math.max(0.2D, radius);
        double width = Math.min(0.5D, outer * 0.45D);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * outer / (width * 4.0D)));
        k.mesh(slot, WorldMeshes.disc(GLYPHS, center, outer - width, outer).segments(Math.max(24, Math.min(96, tiles * 10)))
                .repeat(tiles).turn(turn).tint(tint).alpha(strength));
    }

    /** An upright hoop of glyphs round {@code center}, {@code height} tall, turned {@code turn} radians. */
    static void glyphHoop(CueKit k, int slot, Vec3 center, double radius, double height, double turn, double strength,
                          int tint) {
        double r = Math.max(0.15D, radius);
        double h = Math.max(0.1D, height);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / (h * 4.0D)));
        k.mesh(slot, WorldMeshes.band(GLYPHS, center, r, -h * 0.5D, h * 0.5D).segments(Math.max(24, Math.min(96, tiles * 10)))
                .repeat(tiles).turn(turn).tint(tint).alpha(strength));
    }

    /** Cracks running out over the ground to {@code radius}. */
    static void fracture(CueKit k, int slot, Vec3 center, double radius, double strength) {
        fracture(k, slot, center, Vec3.UP, radius, strength);
    }

    /** Cracks running out to {@code radius} over a face looking along {@code normal}. */
    static void fracture(CueKit k, int slot, Vec3 center, Vec3 normal, double radius, double strength) {
        double turn = (seed(k) & 0xFFFF) / 65535.0D * Math.PI * 2.0D;
        Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
        k.mesh(slot, WorldMeshes.disc(FRACTURE, center.add(n.multiply(0.03D)), 0.0D, Math.max(0.2D, radius)).axis(n)
                .segments(48).repeat(3.0D).turn(turn).tint(CRACK).alpha(strength));
    }

    /** The lathe angle of {@code direction} round the up axis, for turning a flat disc's texture toward it. */
    static double angle(Vec3 direction) {
        return Math.atan2(-direction.z(), direction.x());
    }

    /** A crescent of light {@code radius} out from {@code center}, its middle on {@code direction}, swept {@code sweep} radians. */
    static void cleave(CueKit k, int slot, Vec3 center, Vec3 direction, double radius, double sweep, double strength, int tint) {
        double r = Math.max(0.4D, radius);
        k.mesh(slot, WorldMeshes.disc(CLEAVE, center, r - 0.45D, r).segments(64).repeat(1.0D)
                .turn(angle(direction) - Math.PI * 0.25D + sweep).tint(tint).alpha(strength));
    }

    /**
     * {@code count} chips of {@code block} thrown out of a face looking along {@code normal}, {@code age} ticks after the
     * throw, shrinking away by {@code life}.
     */
    static void chipsOut(CueKit k, int slot, Vec3 origin, Vec3 normal, Id block, int count, double speed, int age, int life) {
        Random random = new Random(seed(k) ^ 0x2545F491L);
        Id texture = blockTexture(block);
        Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
        Vec3 u = CueKit.side(n);
        Vec3 v = n.cross(u).normalize();
        double t = Math.max(0, age);
        double left = Math.max(0.0D, Math.min(1.0D, (life - t) / 4.0D));
        for (int index = 0; index < count; index++) {
            double spread = random.nextDouble() * 0.8D;
            double turn = Math.PI * 2.0D * random.nextDouble();
            Vec3 launch = n.add(u.multiply(Math.cos(turn) * spread)).add(v.multiply(Math.sin(turn) * spread)).normalize()
                    .multiply(speed * (0.6D + random.nextDouble() * 0.6D));
            Vec3 at = origin.add(launch.multiply(t)).add(0.0D, -GRAVITY * t * t * 0.5D, 0.0D);
            chip(k, slot + index, at, texture, (0.06D + random.nextDouble() * 0.05D) * left, turn + t * 0.5D, (index & 1) == 0);
        }
    }

    /**
     * {@code count} chips of {@code block} thrown from {@code origin} at {@code speed} blocks a tick, rising {@code up},
     * {@code age} ticks after the throw, shrinking away by {@code life}.
     */
    static void chips(CueKit k, int slot, Vec3 origin, Id block, int count, double speed, double up, int age, int life) {
        Random random = new Random(seed(k));
        Id texture = blockTexture(block);
        double t = Math.max(0, age);
        double left = Math.max(0.0D, Math.min(1.0D, (life - t) / 4.0D));
        for (int index = 0; index < count; index++) {
            double angle = Math.PI * 2.0D * (index + random.nextDouble() * 0.6D) / count;
            double pace = speed * (0.6D + random.nextDouble() * 0.6D);
            double lift = up * (0.6D + random.nextDouble() * 0.8D);
            double size = 0.06D + random.nextDouble() * 0.05D;
            Vec3 at = origin.add(Math.cos(angle) * pace * t, lift * t - GRAVITY * t * t * 0.5D, Math.sin(angle) * pace * t);
            if (at.y() < origin.y() - 0.05D) {
                at = new Vec3(at.x(), origin.y() - 0.05D, at.z());
            }
            chip(k, slot + index, at, texture, size * left, angle + t * 0.5D, (index & 1) == 0);
        }
    }

    /** {@code count} chips of {@code block} flying from {@code from} to {@code to}, each {@code spacing} of the way behind the last. */
    static void chipTrail(CueKit k, int slot, Vec3 from, Vec3 to, Id block, int count, double share, double spacing) {
        Id texture = blockTexture(block);
        Vec3 span = to.subtract(from);
        double arc = Math.min(0.6D, span.length() * 0.08D);
        for (int index = 0; index < count; index++) {
            double s = share - index * spacing;
            if (s <= 0.0D || s > 1.15D) {
                continue;
            }
            double along = Math.min(1.0D, s);
            double size = (0.09D - index * 0.008D) * Math.min(1.0D, (1.15D - s) / 0.15D);
            Vec3 at = from.add(span.multiply(along)).add(0.0D, Math.sin(along * Math.PI) * arc, 0.0D);
            chip(k, slot + index, at, texture, size, s * 9.0D + index, (index & 1) == 1);
        }
    }

    private static void chip(CueKit k, int slot, Vec3 at, Id texture, double size, double spin, boolean tipped) {
        if (size <= 0.004D) {
            return;
        }
        Vec3 axis = tipped ? new Vec3(Math.cos(spin), 0.6D, Math.sin(spin)) : new Vec3(Math.sin(spin), 1.0D, Math.cos(spin) * 0.4D);
        k.mesh(slot, WorldMeshes.lathe(texture, at, new double[]{0.0D, size, size * 0.65D, 0.0D},
                        new double[]{size * 0.85D, size * 0.4D, -size * 0.55D, -size})
                .axis(axis).segments(4).repeat(0.5D).rows(0.0D, 0.5D).turn(spin).tint(0xC8C8C8));
    }

    /** A mound of {@code texture} ringing {@code center} with its crest at {@code radius}, {@code height} tall. */
    static void heave(CueKit k, int slot, Vec3 center, double radius, double width, double height, double strength, Id block) {
        double outer = Math.max(0.3D, radius);
        double inner = Math.max(0.05D, outer - width);
        int tiles = Math.max(3, (int) Math.round(Math.PI * 2.0D * outer));
        k.mesh(slot, WorldMeshes.lathe(blockTexture(block), center.add(0.0D, -0.02D, 0.0D),
                        new double[]{inner, (inner + outer) * 0.5D, outer}, new double[]{0.0D, height, 0.0D})
                .segments(Math.max(12, Math.min(48, tiles * 2))).panels(SurfaceProfile.EARTH).repeat(tiles).rows(0.0D, width).tint(0xB4B4B4)
                .fades(0.0D, 1.0D, 0.0D).alpha(strength));
    }

    /**
     * {@link #heave} running from {@code from} to {@code to} between ticks {@code start} and {@code end}, rising to
     * {@code height} midway and settling back as it fades.
     */
    static void heaveRun(CueKit k, int slot, Vec3 center, double from, double to, double height, int start, int end, Id block) {
        int age = k.age();
        if (age < start || age > end) {
            return;
        }
        double t = (age - start + 1.0D) / (end - start + 1.0D);
        double strength = Math.min(Shells.ease((age - start + 1.0D) / 2.0D), Shells.ease((end + 1.0D - age) / 3.0D));
        double width = Math.max(0.3D, Math.min(0.6D, Math.abs(to - from) * 0.4D + 0.25D));
        heave(k, slot, center, from + (to - from) * Shells.ease(t), width, height * Math.sin(Math.min(1.0D, t) * Math.PI), strength,
                block);
    }

    /** A compass rose {@code radius} across with its red needle on the Minecraft yaw {@code yaw} radians, with its bezel. */
    static void rose(CueKit k, int slot, Vec3 center, double radius, double yaw, double strength, int tint) {
        Vec3 at = center.add(0.0D, 0.05D, 0.0D);
        double r = Math.max(0.3D, radius);
        double toward = -yaw - Math.PI * 0.5D;
        k.mesh(slot, WorldMeshes.disc(ROSE, at.add(0.0D, 0.01D, 0.0D), 0.0D, r).segments(32).repeat(4.0D)
                .turn(toward - Math.PI * 0.25D).tint(tint).alpha(strength));
        k.mesh(slot + 1, WorldMeshes.disc(ROSE, at, 0.0D, r * 0.6D).segments(32).repeat(4.0D).turn(toward)
                .tint(tint).alpha(strength * 0.85D));
        k.mesh(slot + 2, WorldMeshes.disc(NEEDLE, at.add(0.0D, 0.02D, 0.0D), 0.0D, r * 1.05D).segments(96).repeat(1.0D)
                .turn(toward - Math.PI).alpha(strength));
        bezel(k, slot + 3, at, r * 0.82D, 0.0D, strength * 0.9D, tint);
    }

    /** A compass bezel ring with its outer edge at {@code radius}. */
    static void bezel(CueKit k, int slot, Vec3 center, double radius, double turn, double strength, int tint) {
        double outer = Math.max(0.2D, radius);
        double width = Math.min(0.25D, outer * 0.3D);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * outer / (width * 8.0D)));
        k.mesh(slot, WorldMeshes.disc(BEZEL, center, outer - width, outer).segments(Math.max(24, Math.min(96, tiles * 8)))
                .repeat(tiles).turn(turn).tint(tint).alpha(strength));
    }

    /**
     * A {@code sides}-sided frame of {@code texture} round {@code center} facing {@code normal}, its sides {@code half}
     * from the centre and {@code width} wide.
     */
    static void frame(CueKit k, int slot, Id texture, Vec3 center, Vec3 normal, int sides, double half, double width,
                      double turn, double strength, int tint) {
        int n = Math.max(3, sides);
        double corner = 1.0D / Math.cos(Math.PI / n);
        double outer = Math.max(0.05D, half) * corner;
        double inner = Math.max(0.01D, half - width) * corner;
        k.mesh(slot, WorldMeshes.disc(texture, center, inner, outer).axis(normal).segments(n).repeat(n)
                .turn(Math.PI / n + turn).tint(tint).alpha(strength));
    }

    /** A square blueprint frame round a block face, {@code half} from the centre. */
    static void blueprint(CueKit k, int slot, Vec3 center, Vec3 normal, double half, double strength, int tint) {
        frame(k, slot, BLUEPRINT, center, normal, 4, half, Math.min(0.25D, half * 0.35D), 0.0D, strength, tint);
    }

    /** A stitched leather strap hoop round {@code center}. */
    static void strap(CueKit k, int slot, Vec3 center, double radius, double strength) {
        double r = Math.max(0.1D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / 1.0D));
        k.mesh(slot, WorldMeshes.band(STITCH, center, r, -0.125D, 0.125D).segments(Math.max(16, tiles * 8)).repeat(tiles)
                .alpha(strength));
    }

    /** A ring of flame tongues standing on {@code center}, {@code height} tall. */
    static void crown(CueKit k, int slot, Vec3 center, double radius, double height, double turn, double strength, int tint) {
        double r = Math.max(0.15D, radius);
        int tiles = Math.max(2, (int) Math.round(Math.PI * 2.0D * r / (height * 2.0D)));
        k.mesh(slot, WorldMeshes.band(FLAME, center, r, 0.0D, height).segments(Math.max(16, tiles * 8)).repeat(tiles)
                .turn(turn).tint(tint).alpha(strength));
        k.mesh(slot + 1, WorldMeshes.band(FLAME, center, r * 0.7D, 0.0D, height * 0.7D).segments(Math.max(16, tiles * 6))
                .repeat(Math.max(2, tiles - 1)).turn(-turn * 1.3D + 0.4D).tint(tint).alpha(strength * 0.6D));
    }

    /** The block texture for {@code block}, stone for blocks without a plain one. */
    static Id blockTexture(Id block) {
        String name = block == null ? "stone" : block.path();
        name = switch (name) {
            case "basalt", "polished_basalt" -> "basalt_side";
            case "magma_block" -> "magma";
            case "ancient_debris" -> "ancient_debris_side";
            default -> name;
        };
        if (!TEXTURED.contains(name) && !name.endsWith("_side") && !name.equals("magma")) {
            name = name.contains("deepslate") ? "deepslate" : name.contains("dirt") || name.contains("grass") ? "dirt"
                    : name.contains("sand") ? "sand" : "stone";
        }
        return Id.minecraft("textures/block/" + name + ".png");
    }

    private static void glyphsCue(CueKit k) {
        double from = k.number("radius", 1.0D);
        double to = k.number("to", from);
        double share = eased(k);
        double strength = Looks.strength(k, 3.0D, Math.max(3.0D, k.lifetime() * 0.4D));
        Vec3 at = k.at(0.0D, k.number("rise", 0.0D) * share, 0.0D);
        double r = from + (to - from) * share;
        double turn = k.age() * k.number("spin", 0.05D);
        int tint = Looks.tint(k);
        if (k.flag("upright")) {
            glyphHoop(k, 0, at, r, k.number("height", 0.4D), turn, strength, tint);
        } else {
            glyphRing(k, 0, at, r, turn, strength, tint);
        }
        if (k.flag("twin")) {
            glyphRing(k, 1, at.add(0.0D, 0.35D, 0.0D), r * 0.7D, -turn * 1.4D, strength * 0.8D, tint);
        }
    }

    private static void chipsCue(CueKit k) {
        Vec3 to = k.vector("to", k.anchor());
        double share = (k.age() + 1.0D) / Math.max(2.0D, k.lifetime() - 3.0D);
        chipTrail(k, 0, k.anchor(), to, k.id("block", null), Math.min(8, k.integer("chips", 5)), share, 0.09D);
    }

    private static void heaveCue(CueKit k) {
        double from = k.number("from", 0.4D);
        double to = k.number("radius", 2.0D);
        double share = eased(k);
        double rise = Math.sin(Math.min(1.0D, (k.age() + 1.0D) / k.lifetime()) * Math.PI);
        heave(k, 0, k.anchor(), from + (to - from) * share, 0.5D, k.number("height", 0.25D) * rise,
                Looks.strength(k, 2.0D, 4.0D), k.id("block", null));
    }

    private static void roseCue(CueKit k) {
        double settle = Shells.ease((k.age() + 1.0D) / Math.max(3.0D, k.lifetime() * 0.4D));
        double yaw = k.number("yaw", 0.0D) + (1.0D - settle) * Math.PI * 0.75D;
        double grow = Shells.ease((k.age() + 1.0D) / 4.0D);
        rose(k, 0, k.anchor(), k.number("radius", 1.0D) * (0.5D + 0.5D * grow), yaw,
                Looks.strength(k, 3.0D, Math.max(3.0D, k.lifetime() * 0.35D)), Looks.tint(k));
    }

    private static void pingCue(CueKit k) {
        double from = k.number("from", 0.4D);
        double to = k.number("radius", 3.0D);
        double r = from + (to - from) * eased(k);
        bezel(k, 0, k.at(0.0D, 0.06D, 0.0D), r, k.age() * 0.03D, Looks.strength(k, 2.0D, Math.max(3.0D, k.lifetime() * 0.5D)),
                Looks.tint(k));
    }

    private static void frameCue(CueKit k) {
        double from = k.number("from", 0.8D);
        double to = k.number("radius", 0.5D);
        double share = eased(k);
        Vec3 normal = k.vector("normal", Vec3.UP);
        Vec3 at = k.anchor().add(normal.multiply(k.number("rise", 0.0D) * share));
        double strength = Looks.strength(k, 2.0D, Math.max(3.0D, k.lifetime() * 0.45D));
        String style = k.args().text("style", "blueprint");
        double half = from + (to - from) * share;
        switch (style) {
            case "strap" -> strap(k, 0, at, half, strength);
            case "gem" -> frame(k, 0, BLUEPRINT, at, normal, 8, half, Math.min(0.2D, half * 0.3D), 0.0D, strength, Looks.tint(k));
            case "planks" -> frame(k, 0, Id.minecraft("textures/block/oak_planks.png"), at, normal, 4, half,
                    Math.min(0.2D, half * 0.3D), 0.0D, strength, 0xFFFFFF);
            default -> blueprint(k, 0, at, normal, half, strength, Looks.tint(k));
        }
    }
}
