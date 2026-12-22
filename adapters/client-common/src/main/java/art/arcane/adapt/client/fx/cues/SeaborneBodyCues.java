package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Seaborne cues worn on a body: water films, soaks, curses, ropes, hoses and the lava jet's crust. */
final class SeaborneBodyCues {
    static final int WATER = SkillMaterial.SEABORNE_WATER.packed();
    static final int FOAM = SkillMaterial.SEABORNE_FOAM.packed();
    static final Id RIPPLE = Shells.texture("ripple");
    static final Id FOAM_TEXTURE = Shells.texture("foam");
    static final Id VEIL = Shells.texture("veil");
    private static final Id LINE = Shells.texture("line");
    private static final int INK_CORE = 0x16161D;
    private static final int INK_INDIGO = 0x2A3050;
    private static final int INK_SHELL = 0x1E2238;
    private static final double GOLDEN = Math.PI * (3.0D - Math.sqrt(5.0D));
    private static final double GRAVITY = 0.04D;
    private static final int TRAIL_POINTS = 10;
    private static final Map<UUID, Deque<Vec3>> TRAILS = new ConcurrentHashMap<>();
    private static final Map<Integer, Vec3> CRUSTS = new ConcurrentHashMap<>();

    private SeaborneBodyCues() {
    }

    static void register(CueSet cues) {
        cues.cue("brine_film", 10, SeaborneBodyCues::brineFilm);
        cues.timed("ink_cloud", 1, SeaborneBodyCues::inkCloud);
        cues.timed("stormlord_soak", 1, SeaborneBodyCues::stormlordSoak);
        cues.cue("brine_drops", 10, SeaborneBodyCues::brineDrops);
        cues.timed("cursed_ink", 1, SeaborneBodyCues::cursedInk);
        cues.timed("harpoon", 1, SeaborneBodyCues::harpoon);
        cues.cue("harpoon_reel", 10, SeaborneBodyCues::harpoonReel);
        cues.timed("harpoon_trail", 1, SeaborneBodyCues::harpoonTrail);
        cues.cue("lava_jet", 14, SeaborneBodyCues::lavaJet);
    }

    /** Level unit direction from the body to whatever struck it: the {@code source} entity, else the {@code from} point. */
    static Vec3 hitDirection(CueKit k) {
        Vec3 source = k.entity("source");
        Vec3 from = source != null ? source : k.vector("from", null);
        if (from == null) {
            return null;
        }
        Vec3 flat = CueKit.flat(from.subtract(k.anchor()));
        return flat.lengthSquared() < 1.0E-6D ? null : flat.normalize();
    }

    /** Angle of a level direction as WorldMeshes sweeps measure it: 0 along +x, turning toward -z. */
    static double sweepAngle(Vec3 direction) {
        return Math.atan2(-direction.z(), direction.x());
    }

    static int lerp(int from, int to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        int r = (int) Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = (int) Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = (int) Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * A drop that leaves {@code start} at tick {@code born}, falls under gravity to {@code floorY} and leaves a disc of
     * {@code disc} there that shrinks away over {@code soak} ticks. Uses slots {@code slot} and {@code slot + 1}.
     */
    static void drop(CueKit k, int slot, Vec3 start, double floorY, int born, double radius, int tint, double alpha, double disc,
                     int soak) {
        int since = k.age() - born;
        if (since < 0 || alpha <= 0.0D) {
            return;
        }
        double fallen = GRAVITY * 0.5D * since * since;
        double depth = Math.max(0.0D, start.y() - floorY);
        if (fallen < depth) {
            k.mesh(slot, Shells.sphere(RIPPLE, start.add(0.0D, -fallen, 0.0D), radius).tint(tint).alpha(alpha));
            return;
        }
        double landed = Math.sqrt(2.0D * depth / GRAVITY);
        double left = 1.0D - (since - landed) / soak;
        if (left > 0.0D && disc > 0.0D) {
            k.mesh(slot + 1, WorldMeshes.disc(FOAM_TEXTURE, new Vec3(start.x(), floorY, start.z()), 0.0D, disc * left).segments(16)
                    .tint(FOAM).alpha(alpha * left));
        }
    }

    private static double floorY(CueKit k, Vec3 at) {
        Vec3 ground = k.groundAt(at);
        return ground == null ? k.ground().y() : ground.y();
    }

    /** Brine Skin turning a blow: a curved water patch on the struck side that slides off and drips, or foam at the feet after a fall. */
    static void brineFilm(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.splash", 0.35D, 1.3D);
        }
        Vec3 feet = k.anchor();
        if (k.flag("fall")) {
            double spread = Shells.ease((k.age() + 1.0D) / 6.0D);
            double fade = Shells.ease((k.lifetime() - k.age()) / 4.0D);
            k.mesh(0, WorldMeshes.disc(FOAM_TEXTURE, k.ground(), 0.25D * spread, 0.25D + 0.35D * spread).segments(32)
                    .tint(FOAM).alpha(0.5D * fade));
            return;
        }
        Vec3 hit = hitDirection(k);
        if (hit == null) {
            return;
        }
        boolean firstPerson = k.firstPersonActor();
        double middle = firstPerson ? 0.45D : 1.0D;
        double near = firstPerson ? k.nearCamera(feet.add(0.0D, middle, 0.0D), 1.5D) : 1.0D;
        double slide = k.age() < 3 ? 0.0D : 0.15D * Math.min(1.0D, (k.age() - 3) / 6.0D);
        double alpha = k.age() < 3 ? 0.55D * Math.min(1.0D, k.age() + 1.0D) : 0.55D * Math.max(0.0D, 1.0D - (k.age() - 3) / 6.0D);
        double angle = sweepAngle(hit);
        double half = Math.toRadians(35.0D);
        Vec3 center = feet.add(0.0D, middle - slide, 0.0D);
        if (alpha * near > 0.0D) {
            k.mesh(0, WorldMeshes.arcBand(RIPPLE, center, 0.36D, -0.25D, 0.25D, angle - half, angle + half)
                    .scroll(0.0D, -k.age() * 0.02D).tint(WATER).alpha(alpha * near));
            k.mesh(1, WorldMeshes.arcBand(FOAM_TEXTURE, center, 0.365D, -0.25D, -0.2D, angle - half, angle + half)
                    .tint(FOAM).alpha(alpha * near));
        }
        double floor = k.ground().y();
        for (int index = 0; index < 3; index++) {
            Vec3 side = CueKit.turn(hit, -20.0D + 20.0D * index).multiply(0.37D);
            Vec3 start = feet.add(side.x(), middle - 0.25D - 0.15D, side.z());
            drop(k, 2 + index * 2, start, floor, 3 + index, 0.035D, WATER, 0.7D * near, 0.12D, 4);
        }
    }

    /** Ink Veil's cloud: billows swell out of the burst and diffuse inside a dark held volume, clearing round the camera. */
    static void inkCloud(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        if (k.at(0)) {
            k.sound("minecraft:entity.squid.squirt", 0.8D, 0.9D);
            k.sound("minecraft:entity.generic.splash", 0.4D, 0.8D);
        }
        Vec3 viewer = FieldLookCues.viewer(k);
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).tint(INK_SHELL).shell(VEIL, 0.35D)
                .floor(VEIL, INK_SHELL, 0.25D).dome(false).drift(FieldLookCues.FieldVolume.Drift.NONE).draw(viewer);
        if (drawn.strength() <= 0.0D) {
            return;
        }
        double radius = FieldLookCues.radius(k);
        double life = Math.min(1.0D, k.age() / (double) ticks);
        double alpha = (0.55D - 0.25D * life) * drawn.strength();
        for (int index = 0; index < 6; index++) {
            Billow billow = billow(k.anchor(), radius, index, k.age(), ticks);
            if (viewer != null && !billowClear(viewer, billow)) {
                continue;
            }
            k.mesh(index, Shells.sphere(VEIL, billow.center(), billow.radius()).scroll(k.age() * 0.002D, 0.0D)
                    .tint(lerp(INK_CORE, INK_INDIGO, index / 5.0D)).alpha(alpha));
        }
        if (k.every(6)) {
            for (int puff = 0; puff < k.count(4); puff++) {
                k.point(k.brush("minecraft:squid_ink"), FieldLookCues.shell(k, k.anchor(), radius, false), Vec3.ZERO);
            }
        }
    }

    record Billow(Vec3 center, double radius) {
    }

    /** One of the six ink billows: out from the burst over 5 ticks to a golden-angle place, then drifting and swelling. */
    static Billow billow(Vec3 center, double radius, int index, int age, int ticks) {
        double y = 1.0D - (index + 0.5D) / 6.0D * 2.0D;
        double across = Math.sqrt(Math.max(0.0D, 1.0D - y * y));
        double theta = GOLDEN * index;
        Vec3 direction = new Vec3(Math.cos(theta) * across, y, Math.sin(theta) * across);
        double share = 0.35D + 0.25D * index / 5.0D;
        double out = Shells.ease((age + 1.0D) / 5.0D);
        double drift = 0.004D * Math.max(0, age - 4);
        double life = Math.min(1.0D, age / (double) Math.max(1, ticks));
        double size = (0.25D + (radius * 0.45D - 0.25D) * out) * (1.0D + 0.15D * life);
        return new Billow(center.add(direction.multiply(share * radius * out + drift)), Math.max(0.05D, size));
    }

    /** Whether a billow keeps its surface more than 1.5 blocks from the camera and does not hold it. */
    static boolean billowClear(Vec3 camera, Billow billow) {
        return camera.distance(billow.center()) >= billow.radius() + 1.5D;
    }

    /** Stormlord's soak on a creature: a splash at its feet, then water dripping off its sides until the soak ends. */
    static void stormlordSoak(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double width = k.number("width", 0.6D);
        double height = k.number("height", 1.8D);
        if (k.at(0) && k.flag("first")) {
            k.sound("minecraft:entity.player.splash", 0.5D, 1.2D);
        }
        if (k.age() < 6) {
            double life = (k.age() + 1.0D) / 6.0D;
            ElementLooks.splash(k, 0, k.anchor(), 0.3D + width * 0.4D, 0.5D * Math.sin(Math.PI * Math.min(1.0D, life * 1.3D)),
                    Shells.ease((6.0D - k.age()) / 6.0D));
        }
        int period = ticks - k.age() <= 20 ? 16 : 8;
        if (k.age() > 0 && k.age() < ticks && k.every(period)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            double half = width * 0.5D;
            Vec3 at = k.at(Math.cos(angle) * half, height * (0.2D + 0.4D * k.random().nextDouble()), Math.sin(angle) * half);
            k.point(k.brush("minecraft:dripping_water"), at, Vec3.ZERO);
        }
    }

    /** Where Brine Mend's mended item sits on the body. */
    static Vec3 slotPoint(CueKit k, String slot) {
        return switch (slot) {
            case "HEAD" -> k.at(0.0D, 1.75D, 0.0D);
            case "CHEST" -> k.at(0.0D, 1.3D, 0.0D);
            case "LEGS" -> k.at(0.0D, 0.8D, 0.0D);
            case "FEET" -> k.at(0.0D, 0.15D, 0.0D);
            case "OFF_HAND" -> hand(k, false);
            default -> hand(k, true);
        };
    }

    private static Vec3 hand(CueKit k, boolean main) {
        Vec3 side = k.handSide(main).multiply(0.35D);
        Vec3 ahead = CueKit.flat(k.look());
        ahead = ahead.lengthSquared() < 1.0E-6D ? Vec3.ZERO : ahead.normalize().multiply(0.3D);
        return k.anchor().add(side).add(ahead).add(0.0D, 0.9D, 0.0D);
    }

    /** Brine Mend: two drops of brine drift into the mended item and leave a small experience glint. */
    static void brineDrops(CueKit k) {
        String slot = k.args().text("slot", "MAIN_HAND");
        if (k.at(6)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.2D, 1.4D);
        }
        boolean firstPerson = k.firstPersonActor();
        if (firstPerson && "HEAD".equals(slot)) {
            return;
        }
        Vec3 point = slotPoint(k, slot);
        double near = firstPerson ? k.nearCamera(point) : 1.0D;
        if (near <= 0.0D) {
            return;
        }
        if (k.age() < 6) {
            double t = Shells.ease((k.age() + 1.0D) / 6.0D);
            for (int index = 0; index < 2; index++) {
                Vec3 out = CueKit.turn(new Vec3(0.3D, 0.1D - 0.2D * index, 0.0D), k.bodyYaw() + 90.0D + 180.0D * index);
                k.mesh(index, Shells.sphere(RIPPLE, point.add(out.multiply(1.0D - t)), 0.03D * (1.0D - 0.6D * t)).tint(WATER)
                        .alpha(0.7D * near));
            }
        }
        if (k.age() >= 6) {
            GearMeshes.glint(k, 2, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), point, 0.08D * near, 6, 4);
        }
    }

    /** Cursed Ink on a monster: ink rings tighten round its chest and bleed, dropping blood until the curse ends. */
    static void cursedInk(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double width = k.number("width", 0.6D);
        double height = k.number("height", 1.9D);
        if (k.at(0) && k.flag("first")) {
            k.sound("minecraft:block.sculk.spread", 0.5D, 1.2D);
        }
        double tighten = Shells.ease((k.age() + 1.0D) / 7.0D);
        double radius = (width * 0.6D + 0.1D) * (1.0D - 0.3D * tighten);
        int tint = lerp(INK_CORE, SkillMaterial.TRAGOUL_BLOOD.packed(), tighten);
        double alpha = 0.7D * Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((ticks - k.age()) / 10.0D));
        Vec3 chest = k.at(0.0D, height * 0.6D, 0.0D);
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.band(RIPPLE, chest.add(0.0D, 0.08D, 0.0D), radius, -0.03D, 0.03D).scroll(k.age() * 0.01D, 0.0D)
                    .tint(tint).alpha(alpha));
            k.mesh(1, WorldMeshes.band(RIPPLE, chest.add(0.0D, -0.08D, 0.0D), radius, -0.03D, 0.03D).scroll(-k.age() * 0.01D, 0.0D)
                    .tint(tint).alpha(alpha));
            k.mesh(2, WorldMeshes.band(LINE, chest.add(0.0D, 0.08D, 0.0D), radius * 1.01D, 0.03D, 0.045D)
                    .tint(SkillMaterial.TRAGOUL_IVORY.packed()).alpha(alpha));
        }
        double floor = floorY(k, chest);
        for (int born = 12; born < ticks && born <= k.age(); born += 12) {
            if (k.age() - born > 24) {
                continue;
            }
            Random place = new Random(k.seed() ^ born);
            double angle = place.nextDouble() * Math.PI * 2.0D;
            Vec3 start = chest.add(Math.cos(angle) * radius, -0.05D, Math.sin(angle) * radius);
            drop(k, 10 + (born / 12 % 3) * 2, start, floor, born, 0.03D, SkillMaterial.TRAGOUL_BLOOD.packed(), alpha / 0.7D * 0.8D, 0.08D, 8);
        }
    }

    /** The main-hand side of an entity standing at {@code feet} and facing {@code toward}: 1.0 up and 0.35 to its right. */
    static Vec3 handSideOf(Vec3 feet, Vec3 toward) {
        Vec3 ahead = CueKit.flat(toward.subtract(feet));
        Vec3 side = ahead.lengthSquared() < 1.0E-6D ? Vec3.ZERO : CueKit.side(ahead).multiply(0.35D);
        return feet.add(side).add(0.0D, 1.0D, 0.0D);
    }

    /** Trident Harpoon's line: a hide rope from the struck creature to the thrower's hand that pulls taut until the recall. */
    static void harpoon(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.fishing_bobber.retrieve", 0.4D, 0.7D);
        }
        Vec3 thrower = k.entity("from");
        Vec3 target = k.entity("to");
        if (thrower == null || target == null) {
            return;
        }
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        Vec3 centre = target.add(0.0D, k.number("height", 1.8D) * 0.5D, 0.0D);
        double sag = 0.3D - 0.25D * Shells.ease(k.age() / (double) ticks);
        GearMeshes.rope(k, 0, centre, handSideOf(thrower, centre), sag, 0.025D, 0.9D, SkillMaterial.HUNTER_HIDE.packed());
    }

    /** The harpoon reeling in: the same rope held taut while the creature is dragged, with a splash where it is pulled from. */
    static void harpoonReel(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.trident.return", 0.5D, 0.8D);
        }
        if (k.age() < 6) {
            double spread = Shells.ease((k.age() + 1.0D) / 4.0D);
            k.mesh(4, WorldMeshes.disc(FOAM_TEXTURE, k.anchor().add(0.0D, 0.05D, 0.0D), 0.1D, 0.4D * spread).segments(24).tint(FOAM)
                    .alpha(0.6D * Shells.ease((6.0D - k.age()) / 4.0D)));
        }
        Vec3 owner = k.entity("source");
        if (owner == null) {
            return;
        }
        Vec3 centre = k.anchor().add(0.0D, k.number("height", 1.8D) * 0.5D, 0.0D);
        GearMeshes.rope(k, 0, centre, handSideOf(owner, centre), 0.05D, 0.025D, 0.9D, SkillMaterial.HUNTER_HIDE.packed());
    }

    /** Harpoon Trail, on the thrower's client only: a thin blood wisp along the path the marked creature took. */
    static void harpoonTrail(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        UUID key = k.args().entity("target", null);
        if (key == null) {
            return;
        }
        if (k.age() >= ticks - 1) {
            TRAILS.remove(key);
            return;
        }
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 mid = target.add(0.0D, k.number("height", 1.8D) * 0.5D, 0.0D);
        Deque<Vec3> path = TRAILS.computeIfAbsent(key, (UUID ignored) -> new ArrayDeque<>());
        synchronized (path) {
            if (path.isEmpty() || path.peekLast().distanceSquared(mid) > 0.0025D) {
                path.addLast(mid);
            }
            while (path.size() > TRAIL_POINTS) {
                path.removeFirst();
            }
            double alpha = 0.45D * Math.min(1.0D, (ticks - k.age()) / 20.0D);
            if (path.size() >= 2) {
                Vec3 first = path.peekFirst();
                Vec3[] points = new Vec3[path.size()];
                double[] widths = new double[path.size()];
                int index = 0;
                for (Vec3 point : path) {
                    points[index] = point.subtract(first);
                    widths[index] = 0.06D * (index + 1.0D) / path.size();
                    index++;
                }
                k.mesh(0, WorldMeshes.ribbon(LINE, first, points, widths).tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(alpha));
            }
            int born = k.age() / 10 * 10;
            if (born > 0) {
                double since = k.age() - born;
                k.mesh(1 + born / 10 % 2, Shells.sphere(RIPPLE, mid.add(0.0D, -0.05D * since, 0.0D), 0.03D)
                        .tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(alpha * (1.0D - since / 10.0D)));
            }
        }
    }

    /** How many trails are remembered, for tests. */
    static int trails() {
        return TRAILS.size();
    }

    /** Lava Jet: an ember ribbon behind the feet and, near the surface, a crust that cools where the jet left the lava. */
    static void lavaJet(CueKit k) {
        int key = k.entityId();
        if (k.at(0)) {
            k.sound("minecraft:block.lava.pop", 0.6D, 0.9D);
            CRUSTS.remove(key);
            Vec3 crust = k.surface(Id.minecraft("lava"), 3);
            if (crust != null) {
                if (CRUSTS.size() > 64) {
                    CRUSTS.clear();
                }
                CRUSTS.put(key, crust);
                for (int ember = 0; ember < 3; ember++) {
                    k.point(k.brush("adapt:ember", "minecraft:flame"), crust.add(k.gauss(0.3D), 0.6D + k.gauss(0.1D), k.gauss(0.3D)),
                            new Vec3(0.0D, -0.08D, 0.0D));
                }
            }
        }
        Vec3 heading = k.heading();
        SeaFoam.JET.draw(k, 0, k.at(0.0D, 0.2D, 0.0D).subtract(heading.multiply(0.3D)), heading.multiply(-1.0D),
                Math.min(1.0D, k.age() / 10.0D), SkillMaterial.NETHER_EMBER.packed());
        Vec3 crust = CRUSTS.get(key);
        if (crust == null) {
            return;
        }
        if (k.age() >= k.lifetime() - 1) {
            CRUSTS.remove(key);
        }
        double near = k.firstPersonActor() ? k.nearCamera(crust, 1.5D) : 1.0D;
        double fade = k.age() < 12 ? 1.0D : Shells.ease((k.lifetime() - k.age()) / 2.0D);
        k.mesh(1, WorldMeshes.disc(FOAM_TEXTURE, crust, 0.0D, 0.5D).segments(24)
                .tint(lerp(SkillMaterial.NETHER_EMBER.packed(), SkillMaterial.NETHER_CRUST.packed(), k.age() / 12.0D))
                .alpha(0.85D * fade * near));
    }

    /** The crust the last lava jet of entity {@code entityId} laid, for tests. */
    static Vec3 crust(int entityId) {
        return CRUSTS.get(entityId);
    }
}
