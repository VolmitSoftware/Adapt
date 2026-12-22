package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

import static art.arcane.adapt.client.fx.cues.SeaborneBodyCues.FOAM;
import static art.arcane.adapt.client.fx.cues.SeaborneBodyCues.FOAM_TEXTURE;
import static art.arcane.adapt.client.fx.cues.SeaborneBodyCues.RIPPLE;
import static art.arcane.adapt.client.fx.cues.SeaborneBodyCues.WATER;

/** Seaborne cues laid in the world: ponds, catches, chests, holes, the struck and the slain. */
final class SeaborneWorldCues {
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id LINE = Shells.texture("line");
    private static final int SHADE = 0x42ADAA;
    private static final Id WATER_FLUID = Id.minecraft("water");

    private SeaborneWorldCues() {
    }

    static void register(CueSet cues) {
        cues.cue("echo_trident", 11, SeaborneWorldCues::echoTrident);
        cues.cue("echo_strike", 8, SeaborneWorldCues::echoStrike);
        cues.timed("frozen_bolt", 40, SeaborneWorldCues::frozenBolt);
        cues.cue("gutting_cut", 8, SeaborneWorldCues::guttingCut);
        cues.cue("salvage_mend", 10, SeaborneWorldCues::salvageMend);
        cues.cue("drowned_siphon", 12, SeaborneWorldCues::drownedSiphon);
        cues.cue("spade_spray", 12, SeaborneWorldCues::spadeSpray);
        cues.cue("chum_sink", 16, SeaborneWorldCues::chumSink);
        cues.cue("air_rise", 12, SeaborneWorldCues::airRise);
        cues.cue("gust_trident", 10, SeaborneWorldCues::gustTrident);
        cues.cue("thunder_pyre", 14, SeaborneWorldCues::thunderPyre);
    }

    /** A thin upright strip from {@code from} to {@code to}, {@code tall} high, standing off a face along {@code normal}. */
    private static WorldMeshes.Mesh strip(Vec3 from, Vec3 to, Vec3 normal, double tall) {
        Vec3 along = to.subtract(from);
        double length = Math.max(0.01D, along.length());
        Vec3 x = along.multiply(1.0D / length);
        Vec3 z = normal.lengthSquared() < 1.0E-6D ? CueKit.side(x) : normal.normalize();
        Vec3 y = z.cross(x).normalize();
        Quat pose = DisplayRig.basis(x, y, x.cross(y).normalize());
        return WorldMeshes.box(from.add(along.multiply(0.5D)), new Transform(Vec3.ZERO, pose, new Vec3(length, tall, 0.01D), Quat.IDENTITY));
    }

    private static WorldMeshes.Mesh block(Vec3 at, Quat pose, double x, double y, double z) {
        return WorldMeshes.box(at, new Transform(Vec3.ZERO, pose, new Vec3(x, y, z), Quat.IDENTITY));
    }

    /** Where Echo Trident's afterimage is at {@code age}: back along the throw, easing in to the body by tick {@code pre}. */
    static Vec3 echoPosition(Vec3 centre, Vec3 direction, int pre, int age) {
        double share = pre <= 0 ? 1.0D : Shells.ease(Math.min(1.0D, age / (double) pre));
        return centre.subtract(direction.multiply(2.5D * (1.0D - share)));
    }

    /** Echo Trident's approach: a shade of the trident flying back in along its throw and sinking into the body. */
    static void echoTrident(CueKit k) {
        int pre = Math.max(0, k.integer("pre", 5));
        Vec3 direction = k.vector("dir", null);
        direction = direction == null || direction.lengthSquared() < 1.0E-6D ? CueKit.flat(k.look()) : direction.normalize();
        if (direction.lengthSquared() < 1.0E-6D) {
            direction = new Vec3(0.0D, 0.0D, 1.0D);
        }
        double alpha = 0.4D * (k.age() <= pre + 2 ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - pre - 2) / 4.0D));
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 centre = k.anchor().add(0.0D, k.number("height", 1.8D) * 0.5D, 0.0D);
        Vec3 tip = echoPosition(centre, direction, pre, k.age());
        Vec3 side = CueKit.side(direction);
        Vec3 depth = side.cross(direction).normalize();
        Quat pose = DisplayRig.basis(side, direction, depth);
        k.mesh(0, block(tip.subtract(direction.multiply(0.55D)), pose, 0.05D, 1.1D, 0.05D).tint(SHADE).alpha(alpha));
        k.mesh(1, block(tip, pose, 0.3D, 0.05D, 0.05D).tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(alpha));
        for (int tine = 0; tine < 3; tine++) {
            Vec3 at = tip.add(side.multiply(-0.125D + 0.125D * tine)).add(direction.multiply(0.125D));
            k.mesh(2 + tine, block(at, pose, 0.05D, 0.25D, 0.05D).tint(SHADE).alpha(alpha));
        }
    }

    /** The echo landing: water bursts off the body and sand sifts down where the shade struck. */
    static void echoStrike(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.trident.hit", 0.6D, 1.4D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.sand.fall", 0.3D, 1.2D);
        }
        double life = (k.age() + 1.0D) / k.lifetime();
        ElementLooks.splash(k, 0, k.anchor(), 0.3D + 0.3D * life, 0.6D * Math.sin(Math.PI * Math.min(1.0D, life * 1.2D)),
                Shells.ease((k.lifetime() - k.age()) / 4.0D));
        if (k.at(1)) {
            ChronosArt.sandFall(k, k.at(0.0D, 0.3D, 0.0D), 6, 0.2D);
        }
    }

    /** The tick Frozen Bolt's stasis starts letting go: twelve ticks before the end, never before the lock is done. */
    static int releaseAt(int ticks) {
        return Math.max(12, ticks - 12);
    }

    /** Frozen Bolt: the Stasis lock round the held mob, three stopped sparks of lightning hanging inside it. */
    static void frozenBolt(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double radius = Math.max(0.3D, k.number("radius", 1.0D));
        int release = releaseAt(ticks);
        if (k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.4D, 1.4D);
        }
        if (k.at(release)) {
            k.sound("minecraft:block.sand.fall", 0.4D, 1.0D);
        }
        ChronosFieldCues.stasis(k, k.anchor(), radius, k.age(), 0.8D);
        double fade = k.age() < release ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - release) / 12.0D);
        Random shape = new Random(k.seed());
        for (int index = 0; index < 3; index++) {
            double yaw = shape.nextDouble() * Math.PI * 2.0D;
            double pitch = (shape.nextDouble() - 0.5D) * 1.2D;
            Vec3 out = new Vec3(Math.cos(yaw) * Math.cos(pitch), Math.sin(pitch), Math.sin(yaw) * Math.cos(pitch));
            double length = 0.3D + shape.nextDouble() * 0.2D;
            Vec3 from = k.anchor().add(out.multiply(radius * 0.85D));
            Vec3 to = from.subtract(out.multiply(length)).add(CueKit.side(out).multiply(0.1D));
            ElementLooks.bolt(k, ChronosFieldCues.STASIS_SLOTS + index * ElementLooks.BOLT_SLOTS, from, to, 0.03D, 0.6D * fade,
                    ElementLooks.STORM);
        }
    }

    /** Gutting Table: one steel stroke opens the catch, a warm edge on the blade, sparks falling off it. */
    static void guttingCut(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:ui.stonecutter.take_result", 0.5D, 1.2D);
        }
        double fade = Shells.ease((k.lifetime() - k.age()) / 5.0D);
        Vec3 at = k.at(0.0D, 0.15D, 0.0D);
        double sweep = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        double from = Math.toRadians(-80.0D + 160.0D * sweep);
        double span = Math.toRadians(80.0D);
        k.mesh(0, WorldMeshes.arcBand(LINE, at, 0.25D, -0.015D, 0.015D, from - span, from).tint(SkillMaterial.CRAFTING_COLD_IRON.packed())
                .alpha(0.9D * fade));
        k.mesh(1, WorldMeshes.arcBand(LINE, at, 0.255D, 0.008D, 0.015D, from - span, from).tint(SkillMaterial.CRAFTING_WARM_IRON.packed())
                .alpha(0.9D * fade));
        if (k.at(1)) {
            for (int spark = 0; spark < 3; spark++) {
                Vec3 side = CueKit.turn(new Vec3(0.05D, 0.0D, 0.0D), spark * 120.0D + k.gauss(20.0D));
                k.point(k.brush("adapt:forge_spark", "minecraft:electric_spark"), at, new Vec3(side.x(), -0.02D, side.z()));
            }
        }
    }

    /** The level unit normal of a face looking along Minecraft {@code yaw} degrees. */
    static Vec3 faceNormal(double yaw) {
        double radians = Math.toRadians(yaw);
        return new Vec3(-Math.sin(radians), 0.0D, Math.cos(radians));
    }

    /** Salvager's Kit on the closed chest: air bubbles squeeze out of the lid seam and a warm glint runs along it. */
    static void salvageMend(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.3D, 1.2D);
        }
        Vec3 normal = faceNormal(k.number("yaw", 0.0D));
        Vec3 side = CueKit.side(normal);
        Vec3 seam = k.anchor().add(0.0D, 0.1D, 0.0D).add(normal.multiply(0.01D));
        Random place = new Random(k.seed());
        for (int bubble = 0; bubble < 4; bubble++) {
            int born = place.nextInt(4);
            double along = (place.nextDouble() - 0.5D) * 0.8D;
            double size = 0.03D + place.nextDouble() * 0.02D;
            int since = k.age() - born;
            if (since < 0 || since > 7 - born / 2) {
                continue;
            }
            Vec3 at = seam.add(side.multiply(along + Math.sin(since * 0.9D + bubble) * 0.02D)).add(normal.multiply(0.04D))
                    .add(0.0D, 0.06D * since, 0.0D);
            k.mesh(bubble, Shells.sphere(RIPPLE, at, size).tint(FOAM).alpha(0.5D));
        }
        if (k.age() >= 1) {
            double run = Shells.ease(Math.min(1.0D, k.age() / 4.0D));
            double alpha = 0.8D * Math.min(1.0D, Math.max(0.0D, (k.lifetime() - k.age()) / 6.0D));
            Vec3 left = seam.subtract(side.multiply(0.3D));
            int tint = SeaborneBodyCues.lerp(SkillMaterial.CRAFTING_WARM_IRON.packed(), SkillMaterial.CRAFTING_SPARK.packed(), run);
            k.mesh(4, strip(left, left.add(side.multiply(0.6D * run)), normal, 0.03D).tint(tint).alpha(alpha));
        }
        if (k.at(1)) {
            for (int spark = 0; spark < 2; spark++) {
                k.point(k.brush("adapt:forge_spark", "minecraft:electric_spark"), seam.add(side.multiply(-0.2D + 0.4D * spark)),
                        new Vec3(normal.x() * 0.03D, -0.05D, normal.z() * 0.03D));
            }
        }
    }

    /** Drowned Siphon: ink runes leave the drowned's hand and settle into the trident it dropped, which sheds water. */
    static void drownedSiphon(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.trident.return", 0.4D, 0.8D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
        }
        Vec3 trident = k.at(0.0D, 0.15D, 0.0D);
        Vec3 from = k.vector("from", trident.add(0.0D, 1.0D, 0.0D));
        Vec3 reach = from.subtract(trident);
        if (reach.length() > 1.6D) {
            from = trident.add(reach.normalize().multiply(1.6D));
        }
        if (k.age() <= 8) {
            double t = Shells.ease(k.age() / 8.0D);
            for (int rune = 0; rune < 3; rune++) {
                Vec3 offset = CueKit.turn(new Vec3(0.15D, 0.0D, 0.0D), rune * 120.0D + k.age() * 15.0D).multiply(1.0D - t);
                Vec3 at = from.add(trident.subtract(from).multiply(t)).add(offset).add(0.0D, Math.sin(Math.PI * t) * 0.25D, 0.0D);
                double half = 0.07D * (1.0D - 0.7D * t);
                k.mesh(rune, WorldMeshes.sprite(GLYPH, at, half, half).turn(t * 2.0D + rune).tint(SkillMaterial.ENCHANTING_INK.packed())
                        .alpha(0.8D));
            }
        }
        GearMeshes.glint(k, 3, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), trident, 0.1D, 8, 4);
        boolean water = k.flag("water");
        double floor = k.ground().y();
        for (int index = 0; index < 3; index++) {
            Vec3 start = trident.add(CueKit.turn(new Vec3(0.12D, 0.0D, 0.0D), index * 120.0D));
            if (water) {
                if (k.age() < 10 - index) {
                    k.mesh(4 + index, Shells.sphere(RIPPLE, start.add(0.0D, 0.05D * k.age(), 0.0D), 0.04D).tint(FOAM).alpha(0.5D));
                }
            } else {
                SeaborneBodyCues.drop(k, 4 + index * 2, start, floor, index * 2, 0.03D, WATER, 0.7D, 0.06D, 4);
            }
        }
    }

    /** Trident Spade: clods thrown up out of the hole's mouth, resting round it or falling back in. */
    static void spadeSpray(CueKit k) {
        Id block = k.id("block", Id.minecraft("dirt"));
        int depth = Math.max(1, k.integer("depth", 1));
        double floor = k.anchor().y();
        TradeArt.chipsOut(k, 0, k.anchor(), Vec3.UP, block, spadeClods(floor, depth), k.age(), k.lifetime());
    }

    static TradeArt.Chips spadeClods(double floor, int depth) {
        return TradeArt.Chips.clods(6, 0.25D, 25.0D, 0.08D, 0.14D, floor, floor - depth);
    }

    /** The crumb colour of a Chummed Water bait. */
    static int baitTint(Id bait) {
        String path = bait == null ? "" : bait.path();
        return switch (path) {
            case "bread", "wheat" -> 0xC08A50;
            case "carrot" -> 0xE07A2A;
            case "potato" -> 0xC9A860;
            case "beetroot" -> 0x8A2A3A;
            default -> 0xC8B070;
        };
    }

    /** Chummed Water: bait crumbs land on the water in a little foam and sink away swaying; a wider ring when a fish rises. */
    static void chumSink(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.fishing_bobber.splash", 0.4D, 0.9D);
        }
        int tint = baitTint(k.id("bait", null));
        if (k.age() < 6) {
            double spread = Shells.ease((k.age() + 1.0D) / 3.0D);
            k.mesh(0, WorldMeshes.disc(FOAM_TEXTURE, k.anchor(), 0.0D, 0.2D + 0.2D * spread).segments(24).tint(FOAM)
                    .alpha(0.5D * Shells.ease((6.0D - k.age()) / 6.0D)));
        }
        if (k.flag("bonus") && k.age() >= 4 && k.age() < 12) {
            double spread = Shells.ease((k.age() - 3.0D) / 6.0D);
            k.mesh(1, WorldMeshes.disc(FOAM_TEXTURE, k.anchor(), 0.4D + 0.4D * spread, 0.5D + 0.5D * spread).segments(32).tint(FOAM)
                    .alpha(0.5D * Shells.ease((12.0D - k.age()) / 4.0D)));
        }
        Random place = new Random(k.seed());
        double alpha = k.age() < 10 ? 1.0D : Math.max(0.0D, (k.lifetime() - k.age()) / 6.0D);
        for (int crumb = 0; crumb < 6; crumb++) {
            double x = (place.nextDouble() - 0.5D) * 0.6D;
            double z = (place.nextDouble() - 0.5D) * 0.6D;
            double size = 0.04D + place.nextDouble() * 0.02D;
            double phase = place.nextDouble() * Math.PI * 2.0D;
            double sunk = k.age() < 2 ? 0.0D : 0.03D * (k.age() - 2);
            Vec3 at = k.anchor().add(x + Math.sin(k.age() * 0.5D + phase) * 0.03D, -sunk, z);
            Quat tumble = Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) (phase + k.age() * 0.2D));
            k.mesh(2 + crumb, block(at, tumble, size, size * 0.7D, size).tint(tint).alpha(alpha));
        }
    }

    /**
     * One Air Pockets bubble at {@code age}: rising off the stem with a 0.03 wobble and leaning toward the player, never
     * more than 0.15 off the stem across.
     */
    static Vec3 airBubble(Vec3 base, Vec3 target, int index, int age) {
        Random place = new Random(31L * index + 7L);
        double speed = 0.08D + place.nextDouble() * 0.04D;
        double phase = place.nextDouble() * Math.PI * 2.0D;
        Vec3 lean = Vec3.ZERO;
        if (target != null) {
            Vec3 toward = CueKit.flat(target.subtract(base));
            if (toward.lengthSquared() > 1.0E-6D) {
                lean = toward.normalize().multiply(0.12D * Math.min(1.0D, age / 10.0D));
            }
        }
        double swing = age * 0.8D + phase;
        return base.add(lean).add(Math.sin(swing) * 0.03D * 0.7D, speed * age, Math.cos(swing) * 0.03D * 0.7D);
    }

    /** Air Pockets: air bubbles rise off the cut stem and lean toward the diver, two leaves drifting down from the cut. */
    static void airRise(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.6D, 1.2D);
        }
        int count = 2 + Math.max(0, Math.min(8, k.integer("count", 1)));
        Vec3 base = k.at(0.0D, -0.4D, 0.0D);
        Vec3 target = k.entity("target");
        for (int index = 0; index < count && k.age() < 10; index++) {
            Vec3 at = airBubble(base, target, index, k.age());
            Id fluid = k.fluid(at);
            if (fluid != null && !fluid.equals(WATER_FLUID)) {
                continue;
            }
            double size = (0.04D + 0.04D * ((index * 37) % 10) / 10.0D) * (1.0D - 0.4D * k.age() / 10.0D);
            double near = k.nearCamera(at, 1.5D);
            if (near > 0.0D) {
                k.mesh(index, Shells.sphere(RIPPLE, at, size).tint(FOAM).alpha(0.5D * near));
            }
        }
        for (int leaf = 0; leaf < 2; leaf++) {
            double t = k.age();
            Vec3 at = k.anchor().add(Math.sin(t * 0.4D + leaf * 2.0D) * 0.15D, -0.03D * t, leaf == 0 ? 0.08D : -0.08D);
            double alpha = 0.9D * Math.max(0.0D, 1.0D - t / 12.0D) * k.nearCamera(at, 1.5D);
            if (alpha > 0.0D) {
                Quat turn = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) (t * 0.3D + leaf * 1.5D));
                k.mesh(10 + leaf, block(at, turn, 0.12D, 0.01D, 0.04D)
                        .tint(leaf == 0 ? 0x3A6A3A : SkillMaterial.HERBALISM_LEAF.packed()).alpha(alpha));
            }
        }
    }

    /** Where Gust Trident's ring lies: on the ground under a standing target, else level at the plane the server sent. */
    static Vec3 gustCentre(CueKit k) {
        if (k.flag("grounded")) {
            return k.ground();
        }
        return new Vec3(k.anchor().x(), k.number("plane", k.anchor().y() + 0.9D), k.anchor().z());
    }

    /** Gust Trident: water bursts off the struck creature and a ring of wind runs out from it. */
    static void gustTrident(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.phantom.flap", 0.8D, 0.8D);
            for (int puff = 0; puff < 2; puff++) {
                k.point(k.brush("minecraft:gust", "minecraft:cloud"), k.at(k.gauss(0.3D), 0.8D, k.gauss(0.3D)), Vec3.ZERO);
            }
        }
        double radius = Math.max(0.6D, k.number("radius", 3.0D));
        if (k.age() < 6) {
            double life = (k.age() + 1.0D) / 6.0D;
            ElementLooks.splash(k, 0, k.anchor(), 0.3D, 0.6D * Math.sin(Math.PI * Math.min(1.0D, life * 1.3D)),
                    Shells.ease((6.0D - k.age()) / 6.0D));
        }
        Vec3 centre = gustCentre(k);
        MotionArt.gust(k, 2, centre.add(0.0D, 0.08D, 0.0D), Vec3.UP, 0.4D, radius, 0, 10, SkillMaterial.KINETICS_AIR.packed());
        MotionArt.gust(k, 3, centre.add(0.0D, 0.09D, 0.0D), Vec3.UP, 0.3D, radius * 0.35D, 0, 3, SkillMaterial.KINETICS_IMPACT.packed());
    }

    /** Where a Thunder Pyre bone shard is at {@code age}: flung out and up, falling to the ground and lying there. */
    static Vec3 shard(Vec3 origin, double floor, double heading, int age) {
        double t = Math.min(age, 12);
        Vec3 out = new Vec3(Math.cos(heading), 0.0D, Math.sin(heading)).multiply(0.25D * t * 0.7D);
        double y = origin.y() + 0.2D * t - 0.04D * 0.5D * t * t * 2.0D;
        return new Vec3(origin.x() + out.x(), Math.max(floor, y), origin.z() + out.z());
    }

    /** Thunder Pyre: the slain bursts into blood splats, bone shards and a ring of spray with a crack of sparks. */
    static void thunderPyre(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.7D, 1.3D);
            k.scatter(k.brush("adapt:shock_arc", "minecraft:electric_spark"), k.at(0.0D, 1.0D, 0.0D), 3, 0.3D, 0.05D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.sculk.spread", 0.4D, 1.0D);
        }
        double radius = Math.max(0.8D, k.number("radius", 3.0D));
        Vec3 ground = k.ground();
        if (k.age() < 10) {
            double spread = Shells.ease((k.age() + 1.0D) / 8.0D);
            k.mesh(0, WorldMeshes.band(RIPPLE, ground, Math.max(0.2D, radius * spread), 0.0D, 0.3D).tint(FOAM)
                    .alpha(0.5D * Shells.ease((10.0D - k.age()) / 3.0D)));
        }
        Random place = new Random(k.seed());
        int splats = 4 + place.nextInt(3);
        for (int index = 0; index < splats; index++) {
            double angle = place.nextDouble() * Math.PI * 2.0D;
            double distance = Math.sqrt(place.nextDouble()) * radius * 0.6D;
            Vec3 point = k.anchor().add(Math.cos(angle) * distance, 0.0D, Math.sin(angle) * distance);
            Vec3 floor = k.groundAt(point);
            Vec3 at = floor == null ? new Vec3(point.x(), ground.y(), point.z()) : floor;
            int start = index * 3 / splats;
            GearMeshes.splat(k, 1 + index, SkillMaterial.TRAGOUL_BLOOD.packed(), at, 0.25D + place.nextDouble() * 0.25D,
                    GearMeshes.lay(at), start, k.lifetime() - start);
        }
        double fade = k.age() < 8 ? 1.0D : Math.max(0.0D, (k.lifetime() - k.age()) / 6.0D);
        for (int index = 0; index < 5; index++) {
            double heading = Math.PI * 2.0D * (index + place.nextDouble() * 0.5D) / 5.0D;
            Vec3 at = shard(k.at(0.0D, 0.5D, 0.0D), ground.y(), heading, k.age());
            Quat tumble = Quat.axisAngle(0.6F, 0.8F, 0.0F, (float) (heading + Math.min(k.age(), 8) * 0.6D));
            k.mesh(10 + index, WorldMeshes.piece(at, FxPiece.SHARD, new Transform(Vec3.ZERO, tumble, new Vec3(0.12D, 0.12D, 0.12D),
                    Quat.IDENTITY)).tint(SkillMaterial.TRAGOUL_IVORY.packed()).alpha(fade));
        }
    }
}
