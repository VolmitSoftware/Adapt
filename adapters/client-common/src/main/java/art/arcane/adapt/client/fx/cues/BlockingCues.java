package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's coded cues. */
public final class BlockingCues {
    static final Rgb GUARD = new Rgb(127, 178, 229);
    static final Rgb WARD = new Rgb(150, 205, 255);
    static final Rgb STEEL = new Rgb(205, 214, 226);
    static final Rgb FORGE = new Rgb(255, 150, 60);
    static final Rgb ASH = new Rgb(90, 86, 82);
    static final Rgb BLOOD = new Rgb(176, 24, 24);
    static final Rgb RIFT = new Rgb(170, 90, 230);
    static final Rgb SAP = new Rgb(120, 190, 70);
    static final Rgb POLLEN = new Rgb(250, 214, 80);
    static final Rgb CHRONO = new Rgb(232, 200, 120);
    static final Rgb STONE = new Rgb(150, 146, 138);
    static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    static final Id EDGE_RING = Shells.texture("edge_ring");
    static final Id SLATE_BLOCK = Id.minecraft("polished_deepslate");
    static final Id GLASS_BLOCK = Id.minecraft("light_blue_stained_glass");
    /** The parry face's radius, and the rim annulus round it. */
    static final double FACE_RADIUS = 0.42D;
    static final double RIM_INNER = 0.38D;
    static final double RIM_OUTER = 0.44D;
    /** How far the parry's glass ring spreads from the rim. */
    static final double RING_OUTER = 0.66D;
    static final int PARRY_TICKS = 12;
    static final int WARD_GONE = 10;
    private static final Id LINE = Shells.texture("line");

    private BlockingCues() {
    }

    public static void register(CueSet cues) {
        guards(cues);
        tethers(cues);
        shields(cues);
        walls(cues);
        BlockingHitCues.register(cues);
        BlockingPairCues.register(cues);
        BlockingPairCuesB.register(cues);
        BlockingNetherCues.register(cues);
        BlockingGolemancyCues.register(cues);
        BlockingCraftingCues.register(cues);
        BlockingExcavationCues.register(cues);
        BlockingPickaxeCues.register(cues);
        BlockingDiscoveryCues.register(cues);
        BlockingEnchantingCues.register(cues);
        BlockingHunterCues.register(cues);
        BlockingKineticsCues.register(cues);
        BlockingRangedCues.register(cues);
        BlockingSeaborneCues.register(cues);
    }

    private static void guards(CueSet cues) {
        cues.cue("parry", PARRY_TICKS, BlockingCues::parry);
        cues.cue("mirror_guard", 8, BlockingCues::mirrorGuard);
        cues.cue("deflect", 10, (CueKit k) -> {
            if (k.flag("trail")) {
                Vec3 motion = k.motion();
                if (motion.lengthSquared() > 0.01D) {
                    GearMeshes.strand(k, 0, GearMeshes.STRAND, GUARD.packed(), k.anchor().subtract(motion.multiply(0.7D)), k.anchor(), 0.05D,
                            0.7D * GearMeshes.life(k, 1, 3), 0.0D);
                }
                return;
            }
            Vec3 facing = direction(k);
            GearMeshes.targe(k, 0, WARD.packed(), k.anchor().add(facing.multiply(0.5D)), facing, 0.38D, 0, 10);
            if (k.at(0)) {
                k.cone(k.brush("guard_spark").tint(GUARD), k.anchor().add(facing.multiply(0.5D)), facing, 35.0D, 8, 0.15D, 0.35D);
                k.sound("minecraft:item.shield.block", 0.9D, 1.3D);
                k.sound("minecraft:entity.arrow.hit", 0.6D, 1.6D);
            }
        });
        cues.cue("counter", 10, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.at(0)) {
                k.scatter(k.brush("guard_spark").tint(GUARD), k.anchor(), 6, 0.15D, 0.05D);
                k.sound("minecraft:item.shield.block", 0.7D, 1.8D);
            }
            GearMeshes.streak(k, 0, GearMeshes.STRAND, 0xEEF6FF, k.anchor(), to, 0.07D, 1, 8);
            GearMeshes.glint(k, 1, GUARD.packed(), to, 0.5D, 4, 6);
            if (k.at(4)) {
                k.scatter(k.brush("guard_spark").tint(GUARD), to, 6, 0.2D, 0.15D);
                k.sound("minecraft:entity.player.attack.crit", 0.8D, 1.2D);
            }
        });
        cues.cue("bash", 5, (CueKit k) -> {
            if (k.at(0)) {
                Vec3 forward = direction(k);
                Vec3 contact = k.at(0, .82, 0).add(forward.multiply(.73));
                k.cone(k.brush("guard_spark").tint(GUARD), contact, forward, 26, 3, .12, .23);
                k.sound("minecraft:item.shield.block", .8, k.flag("hype") ? .58 : .78);
                k.sound("minecraft:entity.player.attack.knockback", .55, .8);
            }
        });
        cues.cue("bastion", 8, (CueKit k) -> {
            Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xB0AAA0, k.anchor(), 0.25D, 1.0D, 0, 8);
            if (k.at(0)) {
                k.cone(k.brush("rock_chip").tint(STONE), feet, Vec3.UP, 75.0D, 5, 0.06D, 0.12D);
                k.sound("minecraft:block.gravel.step", 0.8D, 0.6D);
                k.sound("minecraft:item.shield.block", 0.4D, 0.6D);
            }
        });
        cues.cue("clang", 6, (CueKit k) -> {
            double share = GearMeshes.window(k, 0, 6);
            GearMeshes.face(k, 0, GearMeshes.STRAND, STEEL.packed(), k.anchor(), Vec3.UP, 0.1D + 0.5D * share, 0.25D + 0.6D * share, 0.0D,
                    GearMeshes.flare(share));
            if (k.at(0)) {
                k.scatter(k.brush("guard_spark").tint(STEEL), k.anchor(), 4, 0.2D, 0.1D);
                k.sound("minecraft:block.anvil.land", 0.5D, 1.6D);
                k.sound("minecraft:block.bell.use", 0.4D, 1.4D);
            }
        });
        cues.cue("slash", 8, (CueKit k) -> {
            Vec3 forward = direction(k);
            Vec3 cutSide = CueKit.side(forward);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL.packed(), k.anchor().add(cutSide.multiply(0.7D)).add(0.0D, 0.5D, 0.0D),
                    k.anchor().add(cutSide.multiply(-0.5D)).add(0.0D, -0.35D, 0.0D), 0.06D, 0, 6);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.4D);
            }
            if (k.at(2)) {
                k.cone(k.brush("blood_drop").tint(BLOOD), k.anchor(), forward, 40.0D, 5, 0.08D, 0.16D);
            }
        });
        cues.cue("nova", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("blood_drop").tint(BLOOD), k.anchor(), 14, 0.3D, 0.3D);
                k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.8D, 0.6D);
                k.sound("minecraft:entity.generic.explode", 0.3D, 1.4D);
            }
            GearMeshes.shock(k, 0, GearMeshes.SHOCK, BLOOD.packed() | 0x202020, k.at(0.0D, -1.0D, 0.0D), 0.3D, 1.8D, 1, 9);
        });
        cues.cue("freeze", 200, (CueKit k) -> {
            double strength = k.envelope(4, 10);
            if (k.every(5) && k.count(1, strength) > 0) {
                Vec3 spoke = CueKit.turn(new Vec3(0.3D, 0.0D, 0.0D), k.age() * 12.0D);
                k.point(k.brush("clock_tick").tint(CHRONO), k.anchor().add(spoke), Vec3.ZERO);
                k.point(k.brush("xp_glint").tint(CHRONO), k.anchor().subtract(spoke), Vec3.ZERO);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.bell.resonate", 0.3D, 1.9D);
            }
        });
        cues.cue("curve", 10, (CueKit k) -> {
            Vec3 motion = k.motion();
            if (motion.lengthSquared() > 0.01D) {
                GearMeshes.strand(k, 0, GearMeshes.STRAND, 0xF0F4FF, k.anchor().subtract(motion.multiply(0.6D)), k.anchor(), 0.04D,
                        0.55D * GearMeshes.life(k, 1, 3), 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.shoot", 0.4D, 0.6D);
            }
        });
        cues.cue("stun", 10, BlockingHitCues::wallSlam);
    }

    static void interpose(CueKit k) {
        Vec3 to = target(k);
        Rgb tint = k.color("tint", WARD);
        Vec3 along = to.subtract(k.anchor());
        // In first person both start on the raised shield; at the eye the plate would hide friend and foe.
        boolean firstPerson = k.firstPersonActor();
        Vec3 from = firstPerson ? lowHand(k) : k.anchor();
        GearMeshes.streak(k, 0, GearMeshes.STRAND, tint.packed(), from, to, 0.08D, 0, 10);
        GearMeshes.targe(k, 1, tint.packed(), from, along, firstPerson ? 0.15D : 0.28D, 0, 6);
        if (k.flag("soften")) {
            GearMeshes.shock(k, 3, GearMeshes.SHOCK, 0xF0F0F0, to.add(0.0D, -0.95D, 0.0D), 0.15D, 0.6D, 5, 5);
        } else {
            GearMeshes.face(k, 3, GearMeshes.WARD, tint.packed(), to, along, 0.0D, 0.35D, 0.0D, GearMeshes.flare(Math.max(0.0D, GearMeshes.window(k, 5, 5))));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.6D, 1.5D);
        }
        if (k.at(5) && k.flag("soften")) {
            k.sound("minecraft:block.wool.fall", 0.6D, 1.0D);
        }
    }

    private static void tethers(CueSet cues) {
        cues.cue("interpose", 10, BlockingCues::interpose);
        cues.cue("stream", 10, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.during(0, 6)) {
                double t = k.age() / 6.0D;
                Vec3 along = to.subtract(k.anchor());
                Vec3 at = k.anchor().add(along.multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.3D, 0.0D);
                k.scatter(k.brush("blood_mote").tint(BLOOD), at, 3, 0.05D, 0.0D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.drink", 0.4D, 0.6D);
            }
            if (k.at(6)) {
                k.scatter(k.brush("blood_mote").tint(BLOOD), to, 4, 0.15D, 0.02D);
            }
        });
        cues.cue("swarm", 30, (CueKit k) -> {
            Vec3 to = target(k);
            if (k.at(0)) {
                k.sound("minecraft:entity.bee.loop_aggressive", 0.6D, 1.2D);
            }
            if (k.every(3)) {
                Vec3 along = to.subtract(k.anchor());
                double t = Math.min(1.0D, k.age() / 18.0D);
                Vec3 at = k.anchor().add(along.multiply(t));
                for (int bee = 0; bee < 3; bee++) {
                    Vec3 wobble = CueKit.turn(new Vec3(0.25D, Math.sin(k.age() + bee) * 0.15D, 0.0D), k.age() * 60.0D + bee * 120.0D);
                    k.point(k.brush("pollen").tint(POLLEN), at.add(wobble), Vec3.ZERO);
                }
            }
        });
        cues.cue("rift_tear", 14, BlockingCues::riftTear);
    }

    private static void shields(CueSet cues) {
        cues.cue("temper", 10, (CueKit k) -> rim(k, "forge_spark", FORGE, "minecraft:block.anvil.use", 0.4D, 1.6D, (CueKit kit,
                Vec3 shield, Vec3 facing) -> {
            if (kit.during(1, 6)) {
                kit.point(kit.brush("ember").tint(FORGE), shield.add(kit.gauss(0.2D), -0.3D, kit.gauss(0.2D)), new Vec3(0.0D, 0.04D, 0.0D));
            }
        }));
        cues.cue("sap", 12, (CueKit k) -> rim(k, "sprout", SAP, "minecraft:block.honey_block.slide", 0.5D, 1.3D,
                (CueKit kit, Vec3 shield, Vec3 facing) -> {
            if (kit.during(1, 8)) {
                Vec3 side = CueKit.side(facing);
                double t = kit.age() / 8.0D;
                kit.point(kit.dust(SAP, 0.8F), shield.add(side.multiply(0.4D - t * 0.8D)).add(0.0D, 0.3D - t * 0.6D, 0.0D), Vec3.ZERO);
                kit.point(kit.dust(SAP, 0.8F), shield.add(side.multiply(-0.4D + t * 0.8D)).add(0.0D, 0.3D - t * 0.6D, 0.0D), Vec3.ZERO);
            }
        }));
        cues.cue("resolve", 8, (CueKit k) -> {
            Vec3 facing = direction(k);
            Vec3 shield = k.anchor().add(facing.multiply(0.5D));
            GearMeshes.targe(k, 0, STEEL.packed(), shield, facing, 0.45D, 0, 8);
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_iron", 0.6D, 1.2D);
            }
            if (k.at(3)) {
                k.sound("minecraft:block.beacon.power_select", 0.3D, 1.8D);
            }
        });
        cues.cue("shield_flow", 8, (CueKit k) -> {
            Vec3 facing = direction(k);
            int stacks = Math.max(1, (int) k.number("stacks", 1.0D));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.3D, k.number("pitch", 1.0D));
            }
            GearMeshes.slash(k, 0, STEEL.packed(), k.anchor(), CueKit.side(facing), facing, 0.5D, 30.0D + stacks * 15.0D, 40.0D, 3, 5);
        });
        cues.cue("multi_armor", 6, (CueKit k) -> {
            Vec3 back = k.at(0.0D, 1.3D, 0.0D).subtract(CueKit.flat(k.look()).multiply(0.3D));
            Vec3 side = CueKit.side(k.look());
            if (!k.firstPersonActor()) {
                double open = Shells.ease((k.age() + 1) / 6.0D);
                for (int wing = -1; wing <= 1; wing += 2) {
                    Vec3 tip = back.add(side.multiply(wing * 1.2D * open)).add(0.0D, 0.2D * open, 0.0D);
                    GearMeshes.strand(k, wing < 0 ? 0 : 1, GearMeshes.STRAND, STEEL.packed(), back, tip, 0.06D, 0.8D, 0.0D);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_elytra", 1.0D, 0.8D);
            }
            if (k.at(5)) {
                k.sound("minecraft:block.conduit.activate", 0.4D, 1.4D);
            }
        });
        cues.cue("multi_armor_fold", 7, (CueKit k) -> {
            Vec3 back = k.at(0.0D, 1.3D, 0.0D).subtract(CueKit.flat(k.look()).multiply(0.3D));
            Vec3 side = CueKit.side(k.look());
            if (!k.firstPersonActor()) {
                double open = 1.0D - Shells.ease((k.age() + 1) / 7.0D);
                for (int wing = -1; wing <= 1; wing += 2) {
                    Vec3 tip = back.add(side.multiply(wing * 1.2D * open)).add(0.0D, 0.2D * open, 0.0D);
                    GearMeshes.strand(k, wing < 0 ? 0 : 1, GearMeshes.STRAND, STEEL.packed(), back, tip, 0.06D, 0.8D * open, 0.0D);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_elytra", 1.0D, 0.7D);
            }
            if (k.at(6)) {
                k.sound("minecraft:item.armor.equip_iron", 0.8D, 0.9D);
            }
        });
    }

    private static void walls(CueSet cues) {
        cues.cue("ward_wall", 20, (CueKit k) -> {
            Vec3 facing = CueKit.flat(k.vector("facing", k.look()));
            Vec3 side = CueKit.side(facing.lengthSquared() > 1.0E-6D ? facing : new Vec3(0.0D, 0.0D, 1.0D));
            int width = Math.max(1, (int) k.number("width", 3));
            if (k.during(0, 8) && k.every(2)) {
                double height = k.age() * 0.3D;
                for (int cell = 0; cell < width; cell++) {
                    double offset = cell - (width - 1) / 2.0D;
                    k.point(k.brush("ward_glyph").tint(WARD), k.anchor().add(side.multiply(offset)).add(0.0D, height - 1.0D, 0.0D), Vec3.ZERO);
                }
            }
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.activate", 0.4D, 1.6D);
            }
            GearMeshes.streak(k, 0, GearMeshes.STRAND, WARD.packed(), k.anchor().add(side.multiply(-width / 2.0D)).add(0.0D, 1.4D, 0.0D),
                    k.anchor().add(side.multiply(width / 2.0D)).add(0.0D, 1.4D, 0.0D), 0.07D, 10, 10);
            if (k.at(10)) {
                k.sound("minecraft:item.shield.block", 0.6D, 1.4D);
            }
        });
        cues.cue("cover", 20, (CueKit k) -> {
            double reach = Math.min(2.5D, FieldLookCues.radius(k));
            double strength = FieldLookCues.rise(k);
            Vec3 ahead = CueKit.flat(k.look());
            double span = k.number("arc", 120.0D);
            GearMeshes.wall(k, 0, GearMeshes.WARD, WARD.packed(), k.anchor(), ahead, reach, span, 0.0D, 2.2D * strength, 0.5D * strength,
                    -k.age() * 0.01D);
            GearMeshes.wall(k, 1, GearMeshes.STRAND, GUARD.packed(), k.at(0.0D, 2.2D * strength - 0.06D, 0.0D), ahead, reach, span, 0.0D, 0.08D,
                    0.85D * strength, 0.0D);
        });
        cues.cue("shieldbearers_pack", 20, (CueKit k) -> {
            if (k.flag("heal")) {
                GearMeshes.shock(k, 0, GearMeshes.STRAND, 0xFFD08A, k.anchor(), 0.25D, 0.75D, 0, 12);
                if (k.at(0)) {
                    k.point(k.brush("paw"), k.at(0.0D, 0.6D, 0.0D), new Vec3(0.0D, 0.03D, 0.0D));
                    k.sound("minecraft:entity.wolf.pant", 0.5D, 1.3D);
                }
                return;
            }
            if (k.flag("blocked")) {
                GearMeshes.targe(k, 0, GearMeshes.WHITE, k.anchor().add(CueKit.flat(k.look()).multiply(0.3D)), CueKit.flat(k.look()), 0.42D, 0, 10);
                if (k.at(0)) {
                    k.cone(k.brush("guard_spark").tint(GUARD), k.anchor(), Vec3.UP, 80.0D, 4, 0.1D, 0.2D);
                    k.sound("minecraft:item.shield.block", 0.8D, 1.4D);
                }
                return;
            }
            double reach = Math.max(1.0D, Math.min(FieldLookCues.radius(k), k.number("halfWidth", 1.5D) + 1.0D));
            Vec3 behind = CueKit.flat(k.look()).multiply(-1.0D);
            double strength = FieldLookCues.rise(k);
            GearMeshes.wall(k, 0, GearMeshes.WARD, WARD.packed(), k.anchor(), behind, reach, 140.0D, 0.0D, 2.0D * strength, 0.45D * strength,
                    -k.age() * 0.01D);
            GearMeshes.wall(k, 1, GearMeshes.STRAND, GUARD.packed(), k.at(0.0D, 2.0D * strength - 0.06D, 0.0D), behind, reach, 140.0D, 0.0D,
                    0.08D, 0.8D * strength, 0.0D);
            GearMeshes.wall(k, 2, GearMeshes.WARD, WARD.packed(), k.anchor(), behind, reach * 0.6D, 140.0D, 0.0D, 1.3D * strength,
                    0.25D * strength, k.age() * 0.008D);
        });
    }

    /**
     * A timed parry. Everyone else sees a blue-glass ward flare on the defender's raised shield inside a thin slate rim;
     * the defender in first person sees only a glint and sparks at the shield's place low on the left of the screen.
     */
    static void parry(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 1.0D, 1.6D);
            k.sound("minecraft:block.bell.use", 0.6D, 1.9D);
        }
        if (k.firstPersonActor()) {
            Vec3 hand = handPoint(k);
            GearMeshes.glint(k, 2, GLASS, hand, 0.25D, 0, 4);
            if (k.at(0)) {
                k.scatter(k.brush("guard_spark").tint(SkillMaterial.BLOCKING_GLASS), hand, 4, 0.08D, 0.03D);
            }
            return;
        }
        Vec3 facing = guardFacing(k);
        Vec3 point = shieldPoint(k, facing);
        GearMeshes.face(k, 0, GearMeshes.WARD, GLASS, point.add(facing.multiply(0.08D)), facing, 0.0D, FACE_RADIUS, 0.0D,
                wardFlare(k.age(), Math.max(1, k.integer("hitstop", 1))));
        double rim = k.age() <= 5 ? 0.9D : Math.max(0.0D, 0.9D * (8 - k.age()) / 3.0D);
        if (rim > 0.0D) {
            k.mesh(1, WorldMeshes.disc(EDGE_RING, point.add(facing.multiply(0.09D)), RIM_INNER, RIM_OUTER).axis(facing).segments(32)
                    .tint(SLATE).alpha(rim));
        }
        double ring = GearMeshes.window(k, 1, 5);
        if (ring >= 0.0D) {
            double outer = RIM_OUTER + ring * (RING_OUTER - RIM_OUTER);
            k.mesh(2, WorldMeshes.disc(EDGE_RING, point.add(facing.multiply(0.1D)), outer - 0.04D, outer).axis(facing).segments(32)
                    .tint(GLASS).alpha(0.8D * (1.0D - ring)));
        }
        if (k.age() >= 5) {
            Vec3 rimFoot = point.add(0.0D, -RIM_INNER, 0.0D);
            Vec3 floor = k.groundAt(rimFoot);
            double floorY = floor == null ? rimFoot.y() - 0.8D : floor.y();
            TradeArt.chipsOut(k, 3, rimFoot, facing, GLASS_BLOCK, TradeArt.Chips.settle(3, 0.04D, 0.04D, floorY).size(0.06D, 0.08D),
                    k.age() - 5, PARRY_TICKS - 5);
        }
        if (k.at(0)) {
            k.scatter(k.brush("guard_spark").tint(SkillMaterial.BLOCKING_SLATE), point, 5, 0.1D, 0.05D);
        }
    }

    /** The parry face's strength: up over ticks 0 and 1, held for {@code hold} ticks, gone by tick 10. */
    static double wardFlare(int age, int hold) {
        if (age < 2) {
            return (age + 1) / 2.0D;
        }
        int held = 1 + hold;
        if (age <= held) {
            return 1.0D;
        }
        return held >= WARD_GONE ? 0.0D : Math.max(0.0D, (WARD_GONE - age) / (double) (WARD_GONE - held));
    }

    /**
     * Mirror Guard's return, on top of the parry flash: a light sweep crosses the shield face like a mirror; a melee
     * return also runs a glass strand to the attacker and breaks glass bits off it on the tick the damage lands.
     */
    static void mirrorGuard(CueKit k) {
        boolean shot = k.flag("shot");
        boolean melee = k.flag("melee");
        boolean firstPerson = k.firstPersonActor();
        Vec3 facing = guardFacing(k);
        Vec3 point = firstPerson ? handPoint(k) : shieldPoint(k, facing);
        double scale = firstPerson ? 0.6D : 1.0D;
        int start = shot ? 0 : 1;
        double share = GearMeshes.window(k, start, 3);
        if (share >= 0.0D) {
            double radius = FACE_RADIUS * scale;
            double offset = (-1.0D + 2.0D * share) * radius * 0.85D;
            double half = Math.sqrt(Math.max(0.0D, radius * radius - offset * offset));
            Vec3 at = point.add(facing.multiply(0.1D)).add(CueKit.side(facing).multiply(offset));
            k.mesh(0, WorldMeshes.card(LINE, at, new double[]{0.03D * scale, 0.03D * scale}, new double[]{half, -half})
                    .across(CueKit.side(facing)).tint(0xFFFFFF).alpha(0.6D));
        }
        if (shot) {
            if (k.at(0)) {
                k.sound("minecraft:block.glass.hit", 0.6D, 1.4D);
            }
            return;
        }
        Vec3 contact = k.vector(CueKit.CONTACT, null);
        if (!melee || contact == null) {
            return;
        }
        Vec3 from = point;
        if (firstPerson && contact.subtract(point).length() > CueKit.NEAR_CAMERA) {
            from = point.add(contact.subtract(point).normalize().multiply(CueKit.NEAR_CAMERA));
        }
        GearMeshes.streak(k, 1, GearMeshes.STRAND, GLASS, from, contact, 0.05D, 1, 2);
        if (k.age() >= 2) {
            Vec3 floor = k.groundAt(contact);
            double floorY = floor == null ? contact.y() - 0.9D : floor.y();
            TradeArt.chipsOut(k, 2, contact, null, GLASS_BLOCK, TradeArt.Chips.settle(3, 0.05D, 0.05D, floorY).size(0.06D, 0.08D),
                    k.age() - 2, 8);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.glass.hit", 0.6D, 1.4D);
        }
        if (k.at(2)) {
            k.sound(Id.minecraft("entity.player.attack.crit"), contact, 0.6D, 1.2D);
        }
    }

    /**
     * Which way a raised shield faces, always level: vector {@code dir}, else toward entity {@code attacker}, else the
     * followed entity's look with its pitch dropped.
     */
    static Vec3 guardFacing(CueKit k) {
        Vec3 dir = k.vector("dir", null);
        if (dir != null && CueKit.flat(dir).lengthSquared() > 1.0E-6D) {
            return CueKit.flat(dir).normalize();
        }
        Vec3 attacker = k.entity("attacker");
        if (attacker != null && CueKit.flat(attacker.subtract(k.anchor())).lengthSquared() > 1.0E-6D) {
            return CueKit.flat(attacker.subtract(k.anchor())).normalize();
        }
        return unitLevel(k.look(), new Vec3(0.0D, 0.0D, 1.0D));
    }

    /**
     * The raised shield's face for a body anchored at its feet and facing {@code facing}: shield height up, ahead, and to
     * the off-hand side from the synced main arm. Pitch never moves it.
     */
    static Vec3 shieldPoint(CueKit k, Vec3 facing) {
        Vec3 looking = unitLevel(k.look(), new Vec3(0.0D, 0.0D, 1.0D));
        double offHand = k.handSide(false).dot(CueKit.side(looking)) >= 0.0D ? 1.0D : -1.0D;
        return k.anchor().add(0.0D, FxAnchors.SHIELD_HEIGHT, 0.0D).add(facing.multiply(FxAnchors.SHIELD_FORWARD))
                .add(CueKit.side(facing).multiply(offHand * FxAnchors.SHIELD_SIDE));
    }

    /** Where the off-hand shield shows on a first-person screen, low and to that side; the shield point without a camera. */
    static Vec3 handPoint(CueKit k) {
        Vec3 view = k.handView(false);
        return view == null ? shieldPoint(k, guardFacing(k)) : view;
    }

    /** The hand point dropped a little, for a part on the shield that stays up for most of a cue. */
    static Vec3 lowHand(CueKit k) {
        return handPoint(k).add(0.0D, -0.15D, 0.0D);
    }

    /** Just past the inner edge of the raised off-hand shield, which the game draws over the world on a first-person screen. */
    static Vec3 innerRim(CueKit k) {
        Vec3 off = k.handView(false);
        Vec3 main = k.handView(true);
        return off == null || main == null ? lowHand(k) : off.add(main.subtract(off).multiply(0.9D));
    }

    /** The hand point for the first-person actor, the shield point for everyone else. */
    static Vec3 guardPoint(CueKit k, Vec3 facing) {
        return k.firstPersonActor() ? handPoint(k) : shieldPoint(k, facing);
    }

    /** The raised shield face of another body standing at {@code feet} and facing {@code facing}, right-handed. */
    static Vec3 shieldOf(Vec3 feet, Vec3 facing) {
        return feet.add(0.0D, FxAnchors.SHIELD_HEIGHT, 0.0D).add(facing.multiply(FxAnchors.SHIELD_FORWARD))
                .add(CueKit.side(facing).multiply(-FxAnchors.SHIELD_SIDE));
    }

    /** Where a pressed patch sits and how large it is this tick. */
    record Press(Vec3 at, double size) {
    }

    /**
     * A patch pressed up into the shield's lower rim below {@code face}: it rises 0.25 blocks into place over three
     * ticks, then shrinks into the rim over the next two. Null once it is gone.
     */
    static Press rimPress(CueKit k, Vec3 face, double scale) {
        int age = k.age();
        if (age > 5) {
            return null;
        }
        Vec3 rim = face.add(0.0D, -RIM_OUTER * scale, 0.0D);
        double rise = Shells.ease(Math.min(1.0D, (age + 1) / 3.0D));
        double size = age <= 3 ? scale : scale * Math.max(0.0D, (5 - age) / 2.0D);
        return new Press(rim.add(0.0D, -0.25D * (1.0D - rise), 0.0D), size);
    }

    /** A seam closing round the shield rim from the top, {@code progress} of the way round. */
    static WorldMeshes.Mesh seam(Vec3 face, Vec3 facing, double scale, double progress) {
        double top = Math.PI / 2.0D;
        return WorldMeshes.disc(EDGE_RING, face, RIM_INNER * scale, RIM_OUTER * scale).axis(facing).segments(32)
                .sweep(top, top + Math.PI * 2.0D * Math.max(0.02D, progress));
    }

    /** {@code vector} laid level and made unit, else {@code fallback}. */
    static Vec3 unitLevel(Vec3 vector, Vec3 fallback) {
        Vec3 level = vector == null ? Vec3.ZERO : CueKit.flat(vector);
        return level.lengthSquared() < 1.0E-6D ? fallback : level.normalize();
    }

    /** A rift tear: opening at the anchor, a trail to vector {@code to}, a burst, or a mouth swallowing an item. */
    static void riftTear(CueKit k) {
        Vec3 to = k.vector("to", null);
        if (k.flag("swallow")) {
            Vec3 mouth = k.at(0.0D, 0.5D, 0.0D);
            if (k.during(0, 9)) {
                GearMeshes.face(k, 0, GearMeshes.VEIL, RIFT.packed(), mouth.add(0.0D, -0.4D, 0.0D), Vec3.UP, 0.0D, 0.35D * (1.0D - k.age() / 10.0D),
                        k.age() * 0.3D, 0.9D);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.ender_chest.open", 0.5D, 1.4D);
            }
            if (k.at(8)) {
                k.sound("minecraft:block.ender_chest.close", 0.5D, 1.4D);
            }
            return;
        }
        if (k.flag("burst")) {
            double share = GearMeshes.window(k, 0, 8);
            GearMeshes.face(k, 0, GearMeshes.VEIL, RIFT.packed(), k.anchor(), k.look(), 0.0D, 0.3D + 0.5D * Math.max(0.0D, share), 0.0D,
                    share < 0.0D ? 0.0D : GearMeshes.flare(share));
            if (k.at(0)) {
                k.scatter(k.brush("pocket_rift").tint(RIFT), k.anchor(), 10, 0.3D, 0.2D);
                k.sound("minecraft:entity.enderman.teleport", 0.8D, 0.8D);
                k.sound("minecraft:block.glass.break", 0.5D, 0.7D);
            }
            return;
        }
        tear(k, k.anchor(), k.flag("arrive"));
        if (to != null) {
            if (k.flag("trail")) {
                GearMeshes.streak(k, 3, GearMeshes.STRAND, RIFT.packed(), k.anchor(), to.add(0.0D, 0.5D, 0.0D), 0.08D, 0, 6);
            }
        }
    }

    /** A flash along a shield rim: sparks round the edge in {@code tint}, then {@code extra}. */
    private static void rim(CueKit k, String particle, Rgb tint, String sound, double volume, double pitch, Rim extra) {
        Vec3 facing = shieldFacing(k);
        Vec3 shield = k.anchor().add(CueKit.flat(facing).multiply(0.45D));
        GearMeshes.face(k, 0, GearMeshes.STRAND, tint.packed(), shield, facing, 0.28D, 0.48D, k.age() * 0.15D,
                GearMeshes.flare(Math.max(0.0D, GearMeshes.window(k, 0, Math.min(8, k.lifetime())))));
        if (k.at(0)) {
            k.scatter(k.brush(particle).tint(tint), shield, 3, 0.35D, 0.03D);
            k.sound(sound, volume, pitch);
        }
        extra.draw(k, shield, facing);
    }

    @FunctionalInterface
    private interface Rim {
        void draw(CueKit kit, Vec3 shield, Vec3 facing);
    }

    /** Where the rift opens: a tear that widens, holds and seals, or for {@code arrive} the far end re-forming. */
    private static void tear(CueKit k, Vec3 at, boolean arrive) {
        double open = k.age() < 3 ? (k.age() + 1) / 3.0D : Math.max(0.1D, (k.lifetime() - k.age()) / (double) (k.lifetime() - 3));
        GearMeshes.face(k, 1, GearMeshes.VEIL, RIFT.packed(), at, Vec3.UP.add(CueKit.flat(k.look())), 0.0D, 0.5D * open, k.age() * 0.25D, Math.min(1.0D, open * 1.5D));
        if (k.at(1)) {
            k.scatter(k.brush("pocket_rift").tint(RIFT), at, 6, 0.3D, arrive ? 0.02D : 0.08D);
            k.sound("minecraft:entity.enderman.teleport", 0.7D, arrive ? 1.0D : 1.3D);
        }
    }

    /** The shield's facing: vector {@code dir}, else the followed entity's level look. */
    private static Vec3 shieldFacing(CueKit k) {
        Vec3 dir = k.vector("dir", null);
        Vec3 facing = dir != null && dir.lengthSquared() > 1.0E-6D ? dir : k.look();
        return facing.normalize();
    }

    /** The end of a tether: entity or vector argument {@code to}, else the anchor. */
    private static Vec3 target(CueKit k) {
        return k.anchor().add(UnarmedCues.offset(k));
    }

    /** A level heading from vector {@code dir}, else the cue's heading. */
    private static Vec3 direction(CueKit k) {
        return UnarmedCues.direction(k);
    }
}
