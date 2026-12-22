package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Axes's coded cues. */
public final class AxesCues {
    private static final Rgb BLOOD = new Rgb(150, 15, 25);
    private static final Rgb DRIFTWOOD = new Rgb(160, 155, 145);
    private static final Rgb VOID = new Rgb(90, 30, 150);
    private static final Rgb STONE = new Rgb(130, 130, 130);
    /** One half of a split shield: a plank plate about half a shield wide. */
    private static final Vec3 SHIELD_HALF = new Vec3(0.28D, 0.62D, 0.06D);
    /** A swing band's height over the feet. */
    static final double WAIST = 0.9D;
    /** Ticks a swing band draws: 0 to 6, or 0 to 3 for the swinger in first person so it is gone by tick 4. */
    static final int SWING_WINDOW = 7;
    static final int FIRST_PERSON_WINDOW = 4;
    private static final double FIRST_PERSON_INNER = 1.2D;

    private AxesCues() {
    }

    public static void register(CueSet cues) {
        felling(cues);
        swings(cues);
        throwing(cues);
        bark(cues);
        ground(cues);
        bodies(cues);
        AxesHitCues.register(cues);
        AxesPairCues.register(cues);
        AxesPairCuesB.register(cues);
        AxesPairCuesC.register(cues);
        AxesPairCuesD.register(cues);
        AxesPairCuesE.register(cues);
        AxesCraftingCues.register(cues);
        AxesDiscoveryPairCues.register(cues);
        AxesPairCuesF.register(cues);
        AxesNetherPairCues.register(cues);
        AxesKineticsPairCues.register(cues);
        AxesHerbalismPairCues.register(cues);
        AxesHunterPairCues.register(cues);
        AxesGolemancyPairCues.register(cues);
        AxesExcavationCues.register(cues);
    }

    /** Trees coming apart. */
    private static void felling(CueSet cues) {
        cues.cue("iris_pop", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.wood.break", 0.7D, 0.8D);
            }
        });
        cues.cue("chop", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.7D, 0.9D);
            }
        });
        cues.cue("leaf_fall", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.azalea_leaves.break", 0.6D, 1.0D);
            }
        });
        cues.cue("timberfall", 36, (CueKit k) -> {
            Vec3 away = CueKit.flat(k.vector("away", k.look()));
            Vec3 dir = away.lengthSquared() > 1.0E-6D ? away.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
            int blocks = Math.max(1, k.integer("blocks", 8));
            int land = Math.max(1, Math.min(20, k.integer("land", 20)));
            double length = Math.min(12.0D, 3.0D + blocks * 0.25D);
            Vec3 landing = k.anchor().add(dir.multiply(length * 0.7D));
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xD8CDB8, landing, 0.5D, 2.2D, land, 12);
            if (k.at(land)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), landing, Vec3.UP, 60.0D, 10, 0.15D, 0.35D);
            }
        });
    }

    /** Swings and their arcs. */
    private static void swings(CueSet cues) {
        cues.cue("cleave", 17, AxesCues::cleave);
        cues.cue("sundering_arc", 7, AxesCues::sunderingArc);
        cues.cue("blood_arc", 7, (CueKit k) -> {
            Vec3 facing = k.vector("direction", k.look());
            GearMeshes.slash(k, 0, BLOOD.packed() | 0x301010, k.at(0.0D, 1.0D, 0.0D), GearMeshes.lean(facing, -25.0D), facing, 2.4D, 80.0D, 120.0D, 0, 7);
        });
        cues.cue("red_arc", 7, (CueKit k) -> {
            Vec3 facing = k.vector("direction", k.look());
            GearMeshes.slash(k, 0, 0xE03838, k.at(0.0D, 1.0D, 0.0D), GearMeshes.lean(facing, 25.0D), facing, 2.6D, 80.0D, 120.0D, 0, 7);
        });
        cues.cue("jet_cleave", 11, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            GearMeshes.crown(k, 0, GearMeshes.SPLASH, GearMeshes.WHITE, k.at(0.0D, 0.2D, 0.0D), 0.4D, radius, 1.1D, 0, 10);
            GearMeshes.shock(k, 1, GearMeshes.RIPPLE, 0xCFE9FF, k.anchor(), 0.3D, radius * 1.1D, 1, 10);
            if (k.at(2)) {
                k.sound("minecraft:entity.player.splash", 0.6D, 1.2D);
            }
        });
    }

    /** Thrown axes, their trails and their returns. */
    private static void throwing(CueSet cues) {
        cues.cue("axe_throw", 1, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-0.3D);
            k.point(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), back.add(k.gauss(0.02D), 0.0D, k.gauss(0.02D)));
        });
        cues.cue("hatchet_rope", 1, (CueKit k) -> {
            Vec3 hand = k.at(0.0D, 1.2D, 0.0D);
            Vec3 axe = k.vector("axe", hand);
            double sag = Math.min(1.0D, hand.subtract(axe).lengthSquared() / 64.0D) * 0.6D;
            GearMeshes.rope(k, 0, hand, axe, sag, 0.09D, 1.0D);
        });
        cues.cue("homing_tear", 12, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double open = Math.sin(Math.PI * k.progress());
            GearMeshes.face(k, 0, GearMeshes.VEIL, VOID.packed() | 0x202020, k.anchor(), to.subtract(k.anchor()), 0.0D, 0.2D + 0.4D * open, k.age() * 0.2D, open);
            if (k.during(2, 9)) {
                double t = (k.age() - 2) / 7.0D;
                k.point(k.brush("adapt:pocket_rift", "minecraft:portal"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
                k.point(k.dust(VOID, 0.8F), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.4D);
            }
        });
        cues.cue("void_trail", 12, (CueKit k) -> {
            Vec3 back = k.motion().multiply(-1.0D);
            GearMeshes.strand(k, 0, GearMeshes.STRAND, VOID.packed() | 0x303030, k.anchor().add(0.0D, 0.5D, 0.0D).add(back.multiply(1.5D)),
                    k.anchor().add(0.0D, 0.5D, 0.0D), 0.07D, 0.7D * GearMeshes.life(k, 2, 4), k.age() * 0.1D);
        });
        cues.cue("tear", 12, (CueKit k) -> {
            Vec3 exit = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
            Vec3 normal = exit.subtract(k.anchor()).lengthSquared() > 1.0E-4D ? exit.subtract(k.anchor()) : k.look();
            double open = Math.sin(Math.PI * k.progress());
            GearMeshes.face(k, 0, GearMeshes.VEIL, VOID.packed() | 0x202020, k.anchor(), normal, 0.0D, 0.15D + 0.45D * open, k.age() * 0.2D, open);
            if (exit.subtract(k.anchor()).lengthSquared() > 1.0E-4D) {
                GearMeshes.face(k, 1, GearMeshes.VEIL, VOID.packed() | 0x202020, exit, normal, 0.0D, 0.15D + 0.45D * open, -k.age() * 0.2D, open);
            }
            if (k.at(3)) {
                Id block = k.id("block", null);
                if (block != null) {
                    k.scatter(k.block(block), k.anchor(), 6, 0.3D, 0.05D);
                }
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.6D);
            }
        });
        cues.cue("worldsplitter", 14, (CueKit k) -> {
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xC8C0B0, k.anchor(), 0.5D, 3.5D, 0, 14);
            if (k.at(0)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), Vec3.UP, 50.0D, 10, 0.2D, 0.4D);
                k.cone(k.block(Id.minecraft("stone")), k.anchor(), Vec3.UP, 40.0D, 8, 0.15D, 0.3D);
                k.sound("minecraft:entity.generic.explode", 0.5D, 1.4D);
            }
        });
        cues.cue("splinter_burst", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), new Vec3(0.025D, 0.04D, 0.013D));
                StealthCues.smoke(k, k.anchor(), 1);
                k.sound("minecraft:block.wood.hit", 0.2D, 1.4D);
            }
        });
    }

    /** Bark plates and flakes. */
    private static void bark(CueSet cues) {
        cues.cue("bark_flake", 10, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double t = k.progress();
            Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.0D, 0.0D);
            k.point(k.brush("adapt:bark", "minecraft:crit"), at, Vec3.ZERO);
            if (k.at(9)) {
                k.sound("minecraft:block.wood.place", 0.4D, 1.4D);
            }
        });
        cues.cue("bark_shed", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("adapt:bark", "minecraft:crit"), k.at(0.0D, 1.1D, 0.0D), 6, 0.35D, 0.08D);
                k.sound("minecraft:block.wood.break", 0.5D, 1.2D);
            }
        });
        cues.cue("bone_bark", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:bark", "minecraft:crit"), k.anchor(), Vec3.UP, 70.0D, 5, 0.1D, 0.25D);
                k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash"), k.anchor(), Vec3.UP, 70.0D, 5, 0.1D, 0.25D);
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.1D);
            }
        });
        cues.cue("driftwood", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.dust(DRIFTWOOD, 1.0F), k.at(0.0D, 1.0D, 0.0D), 6, 0.4D, 0.03D);
                k.sound("minecraft:block.wood.hit", 0.5D, 0.9D);
            }
        });
        cues.cue("heal_motes", 12, (CueKit k) -> {
            Vec3 to = k.at(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 0.0D));
            double t = k.progress();
            k.point(k.brush("adapt:blood_mote", "minecraft:damage_indicator"), k.anchor().add(to.subtract(k.anchor()).multiply(t)), Vec3.ZERO);
            k.point(k.dust(BLOOD, 0.6F), k.anchor().add(to.subtract(k.anchor()).multiply(Math.max(0.0D, t - 0.1D))), Vec3.ZERO);
        });
    }

    /** Ground smashes and the ripples they throw. */
    private static void ground(CueSet cues) {
        cues.cue("ground_smash", 10, (CueKit k) -> {
            double radius = k.number("radius", 3.0D);
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xE8E0D0, k.anchor(), 0.3D, radius, 0, 10);
            if (k.at(0)) {
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), k.anchor(), Vec3.UP, 70.0D, 8, 0.15D, 0.35D);
                k.cone(k.brush("adapt:rock_chip", "minecraft:crit"), CueMotifs.ahead(k, 1.8D, 0.1D), Vec3.UP, 35.0D, 6, 0.2D, 0.35D);
                k.sound("minecraft:entity.generic.explode", 0.5D, 1.6D);
            }
        });
        cues.cue("dive_land", 8, (CueKit k) -> {
            GearMeshes.streak(k, 0, GearMeshes.STRAND, 0xF0F4FF, k.at(0.0D, 3.0D, 0.0D), k.at(0.0D, 0.3D, 0.0D), 0.1D, 0, 4);
            GearMeshes.shock(k, 1, GearMeshes.SHOCK, 0xE8E0D0, k.anchor(), 0.4D, 3.2D, 0, 8);
        });
        cues.timed("clock_ring", 40, (CueKit k) -> {
            double strength = GearMeshes.life(k, 5, 8);
            Vec3 halo = k.at(0.0D, 1.0D, 0.0D);
            GearMeshes.clock(k, 0, SkillMaterial.CHRONOS_SAND.packed(), halo, Vec3.UP, 0.62D + 0.18D * Shells.ease((k.age() + 1.0D) / 6.0D),
                    -Math.toRadians(k.age() * 9.0D), strength);
            if (k.every(4)) {
                k.scatter(k.brush("adapt:sawdust", "minecraft:composter"), halo, 1, 0.3D, 0.01D);
            }
            if (k.at(0) && k.flag("lead")) {
                k.sound("minecraft:block.bell.resonate", 0.5D, 1.6D);
            } else if (k.flag("lead") && k.every(10)) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.8D);
            }
        });
        cues.cue("slowing_clock", 40, (CueKit k) -> {
            int stacks = Math.max(1, k.integer("stacks", 1));
            boolean rooted = k.number("rooted", 0.0D) > 0.0D;
            double strength = GearMeshes.life(k, 5, 10);
            double hand = -Math.toRadians(Math.min(k.age(), rooted ? 4 : k.age()) * 6.0D);
            GearMeshes.clock(k, 0, rooted ? 0xB8D8FF : GearMeshes.WHITE, k.at(0.0D, 0.06D, 0.0D), Vec3.UP, 0.5D + stacks * 0.12D, hand,
                    strength);
        });
    }

    /** Effects on players and creatures for the P3 rows. */
    private static void bodies(CueSet cues) {
        cues.cue("shield_split", 20, (CueKit k) -> {
            Vec3 face = k.vector("direction", k.look()).multiply(-1.0D);
            Vec3 shield = k.anchor().add(face.multiply(0.4D));
            Vec3 right = CueKit.side(face);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, 0xF0F0F0, shield.add(0.0D, 0.45D, 0.0D), shield.add(right.multiply(0.18D)).add(0.0D, -0.45D, 0.0D),
                    0.04D, 0, 6);
            AxesArt.pieces(k, 1, shield.add(right.multiply(0.15D)), right, 1, FxPiece.PLATE, SHIELD_HALF, AxesArt.BARK, 0.12D,
                    0.08D, 10.0D, 1, 14, 20, 1.0D);
            AxesArt.pieces(k, 2, shield.subtract(right.multiply(0.15D)), right.multiply(-1.0D), 1, FxPiece.PLATE, SHIELD_HALF,
                    AxesArt.BARK, 0.12D, 0.08D, 10.0D, 1, 14, 20, 1.0D);
            if (k.at(0)) {
                k.cone(k.brush("adapt:woodchip", "minecraft:crit"), shield, face, 45.0D, 6, 0.15D, 0.3D);
                k.sound("minecraft:block.wood.break", 0.9D, 0.75D);
            }
        });
        cues.cue("stone_plate", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.dust(STONE, 1.2F), k.at(0.0D, 1.1D, 0.0D), 6, 0.45D, 0.03D);
                k.sound("minecraft:block.stone.place", 0.6D, 1.2D);
            }
        });
    }

    /**
     * Cleave: a steel swing band with a bark inner edge across exactly the cone the axe hit, at waist height out to the
     * farthest mob struck, then a few bark splinters dropping from its far edge.
     */
    static void cleave(CueKit k) {
        double reach = Math.max(2.0D, Math.min(6.0D, k.number("reach", 3.0D)));
        double span = Math.max(30.0D, Math.min(160.0D, k.number("span", 90.0D)));
        double yaw = k.number("yaw", 0.0D);
        boolean left = k.flag("left");
        int hits = Math.max(1, k.integer("hits", 1));
        boolean firstPerson = k.firstPersonActor();
        Vec3 center = k.at(0.0D, WAIST, 0.0D);
        Vec3 look = AxesArt.yawLook(yaw);
        double inner = Math.max(firstPerson ? FIRST_PERSON_INNER : 1.0D, 0.45D * reach);
        int window = firstPerson ? FIRST_PERSON_WINDOW : SWING_WINDOW;
        double fade = firstPerson ? k.nearCamera(center.add(look.multiply(inner))) : 1.0D;
        AxesArt.swingBand(k, 0, AxesArt.STEEL, fade, center, yaw, left, inner, reach, span, 0.0D, 1.0D, 0, window);
        AxesArt.swingBand(k, 1, AxesArt.BARK, 0.8D * fade, center, yaw, left, inner, inner + 0.08D * reach, span, 0.0D, 1.0D,
                0, window);
        Vec3 headDir = AxesArt.acrossCone(look, AxesArt.mainSide(look, left), span, span);
        AxesArt.splinters(k, 2, center.add(headDir.multiply(reach)), headDir.add(0.0D, 0.3D, 0.0D), Math.min(4, 1 + hits),
                AxesArt.BARK, 0.2D, 3, 10, 16);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.8D);
        }
    }

    /** Sundering Cleave: a wider steel swing band with an amber trailing edge, with a sweep and a steel scrape. */
    static void sunderingArc(CueKit k) {
        double reach = Math.max(2.0D, Math.min(6.0D, k.number("reach", 3.0D)));
        double span = Math.max(30.0D, Math.min(160.0D, k.number("span", 90.0D)));
        double yaw = k.number("yaw", 0.0D);
        boolean left = k.flag("left");
        boolean firstPerson = k.firstPersonActor();
        Vec3 center = k.at(0.0D, WAIST, 0.0D);
        Vec3 look = AxesArt.yawLook(yaw);
        double inner = Math.max(firstPerson ? FIRST_PERSON_INNER : 1.0D, 0.35D * reach);
        double outer = reach + 0.3D;
        int window = firstPerson ? FIRST_PERSON_WINDOW : SWING_WINDOW;
        double fade = firstPerson ? k.nearCamera(center.add(look.multiply(inner))) : 1.0D;
        AxesArt.swingBand(k, 0, AxesArt.STEEL, fade, center, yaw, left, inner, outer, span, 0.0D, 1.0D, 0, window);
        AxesArt.swingBand(k, 1, AxesArt.AMBER, 0.85D * fade, center, yaw, left, inner, outer, span, 0.0D, 0.3D, 0, window);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.8D);
            k.sound("minecraft:item.axe.scrape", 0.4D, 0.9D);
        }
    }
}
