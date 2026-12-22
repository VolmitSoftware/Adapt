package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Architect's looks that sit on blocks while a state holds: tincture stains, iron braces, blast-proof seams, the
 * basalt crust over lava, the delay dial and the scaffold's air pocket, with the one-shot cues that set them.
 */
final class ArchitectStateCues {
    /** Faces in the order of a {@code faces} bit mask: up, down, north, south, east, west. */
    static final Vec3[] FACES = {Vec3.UP, new Vec3(0.0D, -1.0D, 0.0D), new Vec3(0.0D, 0.0D, -1.0D), new Vec3(0.0D, 0.0D, 1.0D),
            new Vec3(1.0D, 0.0D, 0.0D), new Vec3(-1.0D, 0.0D, 0.0D)};
    static final int MAX_STAINS = 7;
    static final int MAX_BRACED = 8;
    static final Id SPLAT = Shells.texture("gear_splat");
    static final Id LINE = Shells.texture("line");
    static final Id IMPACT = Shells.texture("impact");
    static final Id RIPPLE = Shells.texture("ripple");
    static final Id FOAM = Shells.texture("foam");
    static final Id BASALT = Id.minecraft("smooth_basalt");
    static final double STAIN_ALPHA = 0.45D;
    static final double STAIN_FLOOR = 0.15D;
    static final double POCKET_TOP = 0.36D;
    private static final double[] POCKET_RADII = {0.42D, 0.40D, 0.33D, 0.20D, 0.0D};
    private static final double[] POCKET_DEPTHS = {0.0D, -0.07D, -0.15D, -0.21D, -0.24D};
    private static final int FADE = 6;
    private static final int MAX_REMEMBERED = 256;
    private static final Map<String, Map<String, Stain>> STAINS = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Map<String, Stain>> eldest) {
            return size() > MAX_REMEMBERED;
        }
    };

    private ArchitectStateCues() {
    }

    static void register(CueSet cues) {
        cues.timed("tincture_stain", 400, ArchitectStateCues::tinctureStain);
        cues.cue("tincture_set", 10, ArchitectStateCues::tinctureSet);
        cues.timed("strap_fade", 400, ArchitectStateCues::strapFade);
        cues.timed("brace_set", 14, ArchitectStateCues::braceSet);
        cues.cue("ward_set", 14, ArchitectStateCues::wardSet);
        cues.timed("ward_overlay", 400, ArchitectStateCues::wardOverlay);
        cues.timed("basalt_crust", 40, ArchitectStateCues::basaltCrust);
        cues.cue("scaffold_pocket", 1, ArchitectStateCues::scaffoldPocket);
        cues.cue("bubble_pocket", 12, ArchitectStateCues::bubblePocket);
    }

    /** One stain drawn by a tincture look: where, how wide, its colour and the ticks it had left when first seen. */
    private static final class Stain {
        private final Vec3 at;
        private final double radius;
        private final int tint;
        private int full;
        private int base;
        private int sentLeft;
        private int seen;
        private int gone;
        private double alpha;

        private Stain(Vec3 at, double radius, int tint, int left) {
            this.at = at;
            this.radius = radius;
            this.tint = tint;
            this.full = Math.max(1, left);
            this.sentLeft = left;
        }
    }

    /**
     * A tinctured block's stain: a translucent potion-coloured splat on its top. It fades in when the brew soaks in,
     * thins as the tincture runs dry, fades out in its last ten ticks, and fades away when the server drops it.
     */
    static void tinctureStain(CueKit k) {
        double share = BlockLooks.share(k);
        Map<String, Stain> remembered;
        synchronized (STAINS) {
            remembered = STAINS.computeIfAbsent(BlockLooks.instance(k), (String ignored) -> new LinkedHashMap<>());
        }
        List<String> present = new ArrayList<>();
        for (int i = 0; i < MAX_STAINS; i++) {
            Vec3 at = k.vector("p" + i, i == 0 ? k.anchor() : null);
            if (at == null) {
                continue;
            }
            int left = k.integer("e" + i, k.lifetime());
            String id = (int) Math.floor(at.x()) + "," + (int) Math.floor(at.y() - 0.05D) + "," + (int) Math.floor(at.z());
            Stain stain = remembered.get(id);
            if (stain == null) {
                stain = new Stain(at, k.number("r" + i, 0.46D), k.color("c" + i, SkillMaterial.BREWING_GLASS).packed(), left);
                remembered.put(id, stain);
            }
            if (left != stain.sentLeft) {
                stain.sentLeft = left;
                stain.base = stain.seen;
                stain.full = Math.max(stain.full, left);
            }
            stain.seen++;
            stain.gone = 0;
            present.add(id);
        }
        int slot = 0;
        int wisps = 0;
        for (Iterator<Map.Entry<String, Stain>> iterator = remembered.entrySet().iterator(); iterator.hasNext(); ) {
            Map.Entry<String, Stain> entry = iterator.next();
            Stain stain = entry.getValue();
            double alpha;
            if (present.contains(entry.getKey())) {
                int left = stain.sentLeft - (stain.seen - 1 - stain.base);
                alpha = stainAlpha(stain.seen - 1, left, stain.full);
                stain.alpha = alpha;
            } else {
                stain.gone++;
                if (stain.gone > FADE) {
                    iterator.remove();
                    continue;
                }
                alpha = stain.alpha * Shells.ease(1.0D - (double) stain.gone / FADE);
            }
            alpha *= share;
            if (alpha > 0.0D && slot < MAX_STAINS * 2) {
                double turn = (TradeArt.seed(stain.at) & 0xFFFF) / 65535.0D * Math.PI * 2.0D;
                k.mesh(slot++, WorldMeshes.disc(SPLAT, stain.at, 0.0D, stain.radius).axis(Vec3.UP).segments(48).turn(turn)
                        .tint(stain.tint).alpha(alpha));
                if (stain.gone == 0 && k.every(30) && wisps < 4) {
                    wisps++;
                    double angle = k.random().nextDouble() * Math.PI * 2.0D;
                    double reach = Math.sqrt(k.random().nextDouble()) * stain.radius;
                    k.point(k.brush("adapt:brewing/fume", "minecraft:effect").tint(Rgb.of(stain.tint)),
                            stain.at.add(Math.cos(angle) * reach, 0.05D, Math.sin(angle) * reach), new Vec3(0.0D, 0.015D, 0.0D));
                }
            }
        }
    }

    /**
     * A stain's alpha {@code age} ticks after it first showed with {@code left} of its {@code full} ticks to go: up to
     * {@link #STAIN_ALPHA} over six ticks, thinning toward {@link #STAIN_FLOOR} as it runs dry, gone over its last ten.
     */
    static double stainAlpha(int age, int left, int full) {
        double in = Shells.ease((age + 1.0D) / FADE);
        double rest = Math.max(0.0D, Math.min(1.0D, (double) left / Math.max(1, full)));
        double body = STAIN_FLOOR + (STAIN_ALPHA - STAIN_FLOOR) * rest;
        double out = Math.max(0.0D, Math.min(1.0D, (left - 1.0D) / 10.0D));
        return in * body * out;
    }

    /** The brew sets: three drops fall onto the block top and burst into a small splash. */
    static void tinctureSet(CueKit k) {
        int tint = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double radius = k.number("radius", 0.46D);
        if (k.age() < 4) {
            double fall = Shells.ease((k.age() + 1.0D) / 4.0D);
            for (int drop = 0; drop < 3; drop++) {
                Vec3 spread = CueKit.turn(new Vec3(radius * 0.35D, 0.0D, 0.0D), 120.0D * drop + 30.0D);
                k.mesh(drop, WorldMeshes.sphere(SPLAT, k.anchor().add(spread).add(0.0D, 0.35D * (1.0D - fall) + 0.04D, 0.0D), 0.04D)
                        .tint(tint).alpha(0.7D));
            }
        } else {
            double splash = Shells.ease((k.age() - 3.0D) / 3.0D);
            k.mesh(3, WorldMeshes.disc(SPLAT, k.at(0.0D, 0.005D, 0.0D), 0.0D, 0.1D * (0.5D + splash)).axis(Vec3.UP)
                    .tint(tint).alpha(0.7D * Shells.ease((10.0D - k.age()) / 6.0D)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.5D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.pointed_dripstone.drip_water", 0.4D, 1.2D);
        }
    }

    /**
     * Iron straps clamped across each open face of a braced block (bit mask {@code faces}): two thin bands per face with
     * chalk rivets at their ends. They clamp in from a little wide, hold bright for a second, then stay faint.
     */
    static void strapFade(CueKit k) {
        double share = BlockLooks.share(k);
        if (share <= 0.0D) {
            return;
        }
        int faces = k.integer("faces", 1);
        Vec3 from = k.vector("from", k.anchor().add(k.heading()));
        double scale = 1.0D + 0.15D * (1.0D - Shells.ease((k.age() + 1.0D) / 3.0D));
        double alpha = share * (k.age() < 20 ? 0.9D : 0.35D + 0.55D * Shells.ease((26.0D - k.age()) / 6.0D));
        int slot = 0;
        for (int face = 0; face < FACES.length; face++) {
            if ((faces & (1 << face)) == 0) {
                continue;
            }
            Vec3 normal = FACES[face];
            Vec3 offsetAxis = strapOffset(normal, from.subtract(k.anchor()));
            Vec3 run = normal.cross(offsetAxis).normalize();
            Vec3 centre = k.anchor().add(normal.multiply(0.515D));
            for (int side = -1; side <= 1; side += 2) {
                Vec3 middle = centre.add(offsetAxis.multiply(0.25D * side));
                Vec3 start = middle.subtract(run.multiply(0.5D * scale));
                k.mesh(slot++, WorldMeshes.card(LINE, start, new double[]{0.045D, 0.045D}, new double[]{scale, 0.0D})
                        .axis(run).across(offsetAxis).tint(SkillMaterial.ARCHITECT_MORTAR.packed()).alpha(alpha));
                for (int end = -1; end <= 1; end += 2) {
                    Vec3 rivet = middle.add(run.multiply(0.45D * scale * end)).add(normal.multiply(0.002D)).subtract(run.multiply(0.04D));
                    k.mesh(slot++, WorldMeshes.card(LINE, rivet, new double[]{0.04D, 0.04D}, new double[]{0.08D, 0.0D})
                            .axis(run).across(offsetAxis).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(alpha));
                }
            }
        }
    }

    /**
     * Which way a face's two straps sit apart: up the face on a side face, and on a top or bottom face along the
     * level axis that points most toward {@code toward}.
     */
    static Vec3 strapOffset(Vec3 normal, Vec3 toward) {
        if (Math.abs(normal.y()) < 0.5D) {
            return Vec3.UP;
        }
        return Math.abs(toward.x()) >= Math.abs(toward.z()) ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, 1.0D);
    }

    /**
     * The brace clamps on, nearest blocks first: on each block {@code b<i>}, {@code d<i>} ticks after the smash, a small
     * orange impact flick shows on its open face nearest the landing; the chain clank and the nearest three hits are heard.
     */
    static void braceSet(CueKit k) {
        for (int i = 0; i < MAX_BRACED; i++) {
            Vec3 block = k.vector("b" + i, null);
            if (block == null) {
                continue;
            }
            int delay = Math.max(0, k.integer("d" + i, 0));
            int since = k.age() - delay;
            if (since == 0 && i == 0) {
                k.sound(Id.minecraft("block.chain.place"), block, 0.6D, 0.8D);
            }
            if (since == 0 && i < 3) {
                k.sound(Id.minecraft("block.stone.hit"), block, 0.3D, 1.0D);
            }
            if (since < 0 || since >= 4) {
                continue;
            }
            Vec3 normal = nearestFace(k.integer("f" + i, 1), k.anchor().subtract(block));
            if (normal == null) {
                continue;
            }
            double alpha = 0.9D * Shells.ease((4.0D - since) / 4.0D);
            Vec3 across = Math.abs(normal.y()) > 0.5D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP;
            Vec3 axis = normal.cross(across).normalize();
            k.mesh(i, WorldMeshes.card(IMPACT, block.add(normal.multiply(0.52D)), new double[]{0.2D, 0.2D}, new double[]{0.2D, -0.2D})
                    .axis(axis).across(across).tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha(alpha));
        }
    }

    /** The open face in {@code faces} whose normal points most along {@code toward}, or null when none is open. */
    static Vec3 nearestFace(int faces, Vec3 toward) {
        Vec3 best = null;
        double most = Double.NEGATIVE_INFINITY;
        for (int face = 0; face < FACES.length; face++) {
            if ((faces & (1 << face)) != 0 && FACES[face].dot(toward) > most) {
                most = FACES[face].dot(toward);
                best = FACES[face];
            }
        }
        return best;
    }

    /** Blast-proof mortar sets: hot ember joints round each open face's edges cool to dark basalt as two embers drop. */
    static void wardSet(CueKit k) {
        int faces = k.integer("faces", 1);
        double cooled = Math.min(1.0D, k.age() / 12.0D);
        int tint = mix(SkillMaterial.NETHER_EMBER, SkillMaterial.NETHER_CRUST, cooled);
        double alpha = k.age() < 8 ? 0.9D : 0.9D * Shells.ease((14.0D - k.age()) / 6.0D);
        seams(k, faces, 0.02D, tint, alpha);
        if (k.at(0)) {
            for (int ember = 0; ember < 2; ember++) {
                Vec3 edge = k.at(0.5D * (ember * 2 - 1) * k.random().nextDouble(), 0.5D, 0.5D * (ember * 2 - 1));
                k.point(k.brush("adapt:ember", "minecraft:small_flame"), edge, new Vec3(0.0D, -0.03D, 0.0D));
            }
            k.sound("minecraft:block.respawn_anchor.set_spawn", 0.25D, 1.6D);
        }
    }

    /** The cooled seam a blast-proof block keeps: thin dark basalt joints round each open face, until the proof ends. */
    static void wardOverlay(CueKit k) {
        double share = BlockLooks.share(k);
        if (share > 0.0D) {
            seams(k, k.integer("faces", 1), 0.015D, SkillMaterial.NETHER_CRUST.packed(), share * 0.5D * Shells.ease((k.age() + 1.0D) / 12.0D));
        }
    }

    private static void seams(CueKit k, int faces, double lift, int tint, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        for (int face = 0; face < FACES.length; face++) {
            if ((faces & (1 << face)) != 0) {
                Vec3 normal = FACES[face];
                TradeArt.frame(k, face, LINE, k.anchor().add(normal.multiply(0.5D + lift)), normal, 4, 0.5D, 0.06D, 0.0D, alpha, tint);
            }
        }
    }

    /**
     * Smooth basalt skins over the lava cell the player stands on: it glows orange through cracks and cools on its first
     * cue, is kept by later cues for the same cell without forming again, and sinks back into the lava over eight ticks
     * once the player ({@code owner}) moves more than {@code reach} + 0.5 away or the last cue's ticks run short.
     */
    static void basaltCrust(CueKit k) {
        double share = BlockLooks.share(k);
        if (share <= 0.0D) {
            return;
        }
        String cell = k.args().text("key", BlockLooks.instance(k));
        Vec3 owner = k.entity("owner");
        double reach = k.number("reach", 1.5D) + 0.5D;
        boolean near = owner == null || Math.hypot(owner.x() - k.anchor().x(), owner.z() - k.anchor().z()) <= reach;
        boolean holding = near && k.age() < k.lifetime() - 8;
        int[] form = BlockLooks.counter("crust-form:" + cell);
        int[] run = BlockLooks.counter("crust-sink:" + cell + "#" + k.integer("stamp", 0));
        if (run[0] > 0 || !holding) {
            run[0]++;
        }
        int sunk = run[0];
        int formed = form[0];
        if (share >= 1.0D && sunk == 0) {
            form[0]++;
        } else if (share >= 1.0D && sunk >= 8) {
            form[0] = 0;
        }
        double sink = Math.min(1.0D, sunk / 8.0D);
        double cooled = Math.min(1.0D, formed / 10.0D);
        int tint = mix(SkillMaterial.NETHER_EMBER, new Rgb(255, 255, 255), cooled * (1.0D - sink));
        double alpha = share * (1.0D - Shells.ease(sink));
        Vec3 top = new Vec3(k.anchor().x(), Math.floor(k.anchor().y()) + 0.895D - 0.1D * sink, k.anchor().z());
        if (alpha > 0.0D) {
            crustSlab(k, top, tint, alpha);
            if (formed < 10) {
                double turn = (TradeArt.seed(top) & 0xFFFF) / 65535.0D * Math.PI * 2.0D;
                k.mesh(5, TradeArt.fractureMesh(top, Vec3.UP, 0.45D, turn, SkillMaterial.NETHER_EMBER.packed(),
                        alpha * (1.0D - formed / 10.0D)));
            }
        }
        if (sunk == 0 && formed == 0) {
            for (int ember = 0; ember < 2; ember++) {
                Vec3 edge = CueKit.turn(new Vec3(0.5D, 0.0D, 0.0D), 180.0D * ember + 45.0D);
                k.point(k.brush("adapt:ember", "minecraft:small_flame"), top.add(edge), edge.multiply(0.04D).add(0.0D, -0.02D, 0.0D));
            }
            k.sound("minecraft:block.basalt.step", 0.5D, 1.2D);
        }
        if (sunk == 0 && formed == 3) {
            k.sound("minecraft:block.basalt.place", 0.4D, 1.3D);
        }
        if (sunk == 1 && share >= 1.0D) {
            k.sound("minecraft:block.lava.pop", 0.3D, 1.0D);
        }
    }

    private static void crustSlab(CueKit k, Vec3 top, int tint, double alpha) {
        Id texture = TradeArt.blockTexture(BASALT);
        Vec3 north = new Vec3(0.0D, 0.0D, -1.0D);
        k.mesh(0, WorldMeshes.card(texture, top, new double[]{0.49D, 0.49D}, new double[]{0.49D, -0.49D}).axis(north)
                .across(new Vec3(1.0D, 0.0D, 0.0D)).tint(tint).alpha(alpha));
        for (int side = 0; side < 4; side++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 90.0D * side);
            k.mesh(1 + side, WorldMeshes.card(texture, top.add(out.multiply(0.49D)), new double[]{0.49D, 0.49D}, new double[]{0.0D, -0.1D})
                    .axis(Vec3.UP).across(CueKit.side(out)).tint(tint).alpha(alpha));
        }
    }

    /**
     * The air a breathing scaffold holds: a silvery cap hanging belly-down under its top plate with a foam ring where it
     * meets the plate. It shrinks as its {@code ticks} run down; from inside the block only the ring shows.
     */
    static void scaffoldPocket(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", 2400));
        double life = pocketLife(k.age(), ticks);
        double alpha = 0.55D * FieldLookCues.rise(k) * Math.min(1.0D, (ticks - k.age()) / 10.0D);
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 top = k.at(0.0D, POCKET_TOP, 0.0D);
        double across = pocketRadiusScale(life);
        k.mesh(0, WorldMeshes.disc(FOAM, top, 0.36D * across, 0.44D * across).axis(new Vec3(0.0D, -1.0D, 0.0D)).segments(32)
                .tint(SkillMaterial.SEABORNE_WATER.packed()).alpha(alpha));
        Vec3 eye = FieldLookCues.viewer(k);
        if (eye != null && Math.floor(eye.x()) == Math.floor(k.anchor().x()) && Math.floor(eye.y()) == Math.floor(k.anchor().y())
                && Math.floor(eye.z()) == Math.floor(k.anchor().z())) {
            return;
        }
        k.mesh(1, pocketCap(top, life, 1.0D, k.age()).alpha(alpha));
    }

    /** The share of a pocket's life left {@code age} ticks into its {@code ticks}. */
    static double pocketLife(int age, int ticks) {
        return Math.max(0.0D, Math.min(1.0D, 1.0D - (double) age / Math.max(1, ticks)));
    }

    /** The cap's width scale at {@code life} of its life left: full 0.42 down to 0.2. */
    static double pocketRadiusScale(double life) {
        return (0.2D + 0.22D * life) / 0.42D;
    }

    /** The cap's depth scale at {@code life} of its life left: full 0.24 down to 0.1. */
    static double pocketDepthScale(double life) {
        return (0.1D + 0.14D * life) / 0.24D;
    }

    /** The pocket's cap hung from {@code top}: flat side up, belly down, scaled by its life left and {@code size}. */
    static WorldMeshes.Mesh pocketCap(Vec3 top, double life, double size, int age) {
        double across = pocketRadiusScale(life) * size;
        double down = pocketDepthScale(life) * size;
        double[] radii = new double[POCKET_RADII.length];
        double[] heights = new double[POCKET_DEPTHS.length];
        for (int i = 0; i < radii.length; i++) {
            radii[i] = POCKET_RADII[i] * across;
            heights[i] = POCKET_DEPTHS[i] * down;
        }
        return WorldMeshes.lathe(RIPPLE, top, radii, heights).segments(24).scroll(0.0D, age * 0.004D)
                .tint(SkillMaterial.SEABORNE_FOAM.packed());
    }

    /**
     * A swimmer breathes from the pocket: four bubbles leave its belly toward {@code to} and stop 0.8 short of it, fading
     * near any camera, while the cap dimples for six ticks.
     */
    static void bubblePocket(CueKit k) {
        double life = Math.max(0.0D, Math.min(1.0D, k.number("life", 1.0D)));
        Vec3 top = k.at(0.0D, POCKET_TOP, 0.0D);
        Vec3 belly = top.add(0.0D, -0.24D * pocketDepthScale(life), 0.0D);
        Vec3 to = k.vector("to", null);
        if (to != null) {
            Vec3 span = to.subtract(belly);
            double travel = Math.max(0.0D, span.length() - 0.8D);
            Vec3 along = span.lengthSquared() > 1.0E-6D ? span.normalize() : Vec3.UP;
            for (int bubble = 0; bubble < 4; bubble++) {
                int since = k.age() - bubble * 2;
                if (since < 0) {
                    continue;
                }
                Vec3 at = belly.add(along.multiply(Math.min(travel, 0.12D * since)));
                double alpha = 0.8D * k.nearCamera(at) * Shells.ease((k.lifetime() - k.age()) / 4.0D);
                if (alpha > 0.0D) {
                    k.mesh(2 + bubble, WorldMeshes.sprite(FOAM, at, 0.08D, 0.08D).tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(alpha));
                }
            }
        }
        if (k.age() < 6) {
            k.mesh(0, pocketCap(top, life, 0.95D, k.age()).alpha(0.3D * Shells.ease((6.0D - k.age()) / 6.0D)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.3D);
        }
    }

    static Vec3 unit(Vec3 vector) {
        return vector.lengthSquared() > 1.0E-6D ? vector.normalize() : Vec3.UP;
    }

    static int mix(Rgb from, Rgb to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * t),
                (int) Math.round(from.green() + (to.green() - from.green()) * t),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * t)).packed();
    }
}
