package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Golemancy's pair abilities: strands between two things, golem dodges, catches, mends, reaping, meals and drops. */
final class GolemancyPairCues {
    private static final Rgb GOLD = Rgb.of(0xFFD86A);
    private static final int TETHER_RUN = 9;
    private static final int MOSS = 0x7CC850;
    private static final double RESTING = 1.0E-4D;
    /** The smoke a golem frame vents, as the server tints its field. */
    private static final int FRAME_SMOKE = 0x5C5854;
    private static final Id RIFT_THREAD = Shells.texture("rift_thread");
    private static final Id FOAM = Shells.texture("foam");

    private GolemancyPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tower_shield", 10, GolemancyPairCues::towerShield);
        cues.cue("moss_mend", 12, GolemancyPairCues::mossMend);
        cues.cue("spark_trail", 20, GolemancyPairCues::sparkTrail);
        cues.cue("tether", TETHER_RUN + 6, GolemancyPairCues::tether);
        cues.cue("trophy_glint", 12, GolemancyPairCues::trophyGlint);
        cues.timed("bastion_brace", 20, GolemancyPairCues::bastionBrace);
        cues.cue("bastion_plant", 8, GolemancyPairCues::bastionPlant);
        cues.cue("bastion_bash", 12, GolemancyPairCues::bastionBash);
        cues.cue("magnet_pull", 14, GolemancyPairCues::magnetPull);
        cues.cue("wade_pull", 20, GolemancyPairCues::wadePull);
        cues.cue("frame_vent", 16, GolemancyPairCues::frameVent);
        cues.cue("reaping_frames", 12, GolemancyPairCues::reapingFrames);
        cues.cue("larder_link", 1, GolemancyPairCues::larderLink);
    }

    /**
     * A rallied golem's brace, held for the whole stance: a low blue-glass arc with a slate rim at its feet on the side
     * facing its threat, steady once it has faded in, turning over 6 ticks when the threat moves; while the golem heals,
     * turquoise light creeps up its frame. The server sends its own tick count {@code at} with every change, so a viewer
     * who arrived after a change sees it settled.
     */
    static void bastionBrace(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 facing = level(k.vector("facing", k.heading()), k.heading());
        Vec3 from = level(k.vector("from", facing), facing);
        boolean settled = age < k.integer("at", 0);
        double turn = settled ? 1.0D : Shells.ease((age - k.integer("turned", 0) + 1.0D) / 6.0D);
        double start = GolemArt.sweepAngle(from);
        double angle = start + wrap(GolemArt.sweepAngle(facing) - start) * turn;
        double in = Shells.ease((age + 1.0D) / 4.0D);
        Vec3 base = k.ground().add(0.0D, 0.03D, 0.0D);
        double radius = 0.45D + 0.15D * height;
        double half = Math.toRadians(50.0D);
        k.mesh(0, WorldMeshes.arcBand(GolemArt.EDGE, base, radius, 0.0D, 0.5D, angle - half, angle + half).segments(12)
                .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.3D * in));
        k.mesh(1, WorldMeshes.arcBand(GolemArt.EDGE, base, radius + 0.005D, 0.46D, 0.5D, angle - half, angle + half).segments(12)
                .tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.5D * in));
        double heal;
        if (k.flag("healing")) {
            heal = settled ? 1.0D : Shells.ease((age - k.integer("healFrom", 0) + 1.0D) / 6.0D);
        } else {
            int ended = k.integer("healTo", -1);
            heal = ended < 0 || settled ? 0.0D : 1.0D - Shells.ease((age - ended) / 10.0D);
        }
        if (heal > 0.0D) {
            k.mesh(2, WorldMeshes.band(GolemArt.LIGHT, k.anchor(), Math.min(0.6D, 0.2D + 0.15D * height), 0.0D, 0.15D + 0.8D * height)
                    .segments(20).repeat(3.0D).scroll(0.0D, -age * 0.03D).tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(0.35D * heal * in));
        }
    }

    /** A golem joins the rally and digs its feet in: ground dust kicks back from both feet, away from its threat. */
    static void bastionPlant(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Vec3 facing = level(k.vector("facing", k.heading()), k.heading());
        Id ground = k.id("ground", null);
        CueKit.Brush dust = ground == null ? k.brush("minecraft:poof") : k.block(ground);
        Vec3 across = CueKit.side(facing).multiply(0.35D);
        Vec3 floor = k.ground();
        for (int foot = -1; foot <= 1; foot += 2) {
            k.cone(dust, floor.add(across.multiply(foot)), facing.multiply(-1.0D).add(0.0D, 0.3D, 0.0D), 30.0D, 3, 0.05D, 0.1D);
        }
        k.sound("minecraft:item.shield.block", 0.4D, 0.8D);
        k.sound("minecraft:entity.iron_golem.step", 0.6D, 0.8D);
    }

    /**
     * A Gatherer pulls drops in: a turquoise rune ring turns round its chest, a small violet fold with a black lip opens
     * at its front toward the drops and draws back, and a thin violet thread reaches from each drop to the chest with a
     * pinprick of light at the drop.
     */
    static void magnetPull(CueKit k) {
        int age = k.age();
        Vec3 chest = k.anchor();
        Vec3 toward = k.heading();
        k.mesh(0, GolemArt.runeRing(chest, Vec3.UP, 0.35D, 0.12D, age * 0.08D, SkillMaterial.GOLEMANCY_RUNE.packed(),
                0.6D * GolemArt.envelope(age, k.lifetime(), 3.0D, 5.0D)));
        if (k.at(0)) {
            RiftFolds.GATHER.play(k, chest.add(toward.multiply(0.35D)), 0.42D, SkillMaterial.RIFT_VOID.packed());
            RiftFolds.GATHER.play(k, chest.add(toward.multiply(0.37D)), 0.34D, SkillMaterial.RIFT_VIOLET.packed());
            if (k.flag("fresh")) {
                k.sound("minecraft:block.end_portal_frame.fill", 0.25D, 1.6D);
            }
        }
        double thread = 0.8D * Math.max(0.0D, Math.min(1.0D, (12.0D - age) / 8.0D));
        for (int index = 0; index < 4; index++) {
            Vec3 offset = k.args().vector("i" + index, null);
            if (offset == null) {
                continue;
            }
            Vec3 item = chest.add(offset);
            if (thread > 0.0D) {
                GolemArt.rope(k::mesh, RIFT_THREAD, 1 + index * 6, 6, item, chest, 0.15D, Shells.ease((age + 1.0D) / 5.0D), 0.02D,
                        age * 0.25D, SkillMaterial.RIFT_VIOLET.packed(), thread);
            }
            if (age < 3) {
                k.mesh(25 + index, GolemArt.mark(GolemArt.STAR, item, 0.05D, 0.0D, SkillMaterial.RIFT_PINPRICK.packed(), 1.0D - age / 3.0D));
            }
        }
    }

    /**
     * A Gatherer draws drops in through water. Wading with its head clear, a turquoise ripple and a foam wake spread on
     * the surface round it; walking the bottom, the ripple shows on the bed and bubbles rise from it to break into foam
     * at the surface. Each drawn drop leaves a foam ring if floating, or two bubbles if sunk.
     */
    static void wadePull(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double surface = k.number("surface", k.anchor().y() + 1.0D);
        int rune = SkillMaterial.GOLEMANCY_RUNE.packed();
        int foam = SkillMaterial.SEABORNE_FOAM.packed();
        double ripple = Shells.ease((age + 1.0D) / 10.0D);
        double rippleLeft = 1.0D - Shells.ease((age - 8.0D) / 6.0D);
        if (!k.flag("submerged")) {
            Vec3 top = new Vec3(k.anchor().x(), surface + 0.02D, k.anchor().z());
            k.mesh(0, GolemArt.edgeDisc(top, Vec3.UP, 0.5D + 0.6D * ripple, 0.15D, rune, 0.5D * rippleLeft));
            Vec3 motion = CueKit.flat(k.vector("motion", Vec3.ZERO));
            if (motion.lengthSquared() > 1.0E-6D) {
                double wake = Shells.ease((age + 1.0D) / 8.0D);
                Vec3 behind = top.subtract(motion.normalize().multiply(0.6D));
                k.mesh(1, WorldMeshes.disc(FOAM, behind, 0.0D, 0.5D + 0.4D * wake).segments(20).tint(foam)
                        .alpha(0.6D * (1.0D - Shells.ease((age - 12.0D) / 6.0D))));
            }
        } else {
            k.mesh(0, GolemArt.edgeDisc(k.ground(), Vec3.UP, 0.5D + 0.6D * ripple, 0.15D, rune, 0.5D * rippleLeft));
            double rise = surface - (k.anchor().y() + height);
            for (int bubble = 0; bubble < 3; bubble++) {
                int since = age - bubble * 2;
                if (since < 0) {
                    continue;
                }
                double y = k.anchor().y() + height + 0.2D * since;
                Vec3 at = new Vec3(k.anchor().x() + 0.12D * (bubble - 1), y, k.anchor().z() + 0.08D * (bubble % 2));
                if (rise > 3.2D) {
                    double left = 1.0D - Shells.ease((age - 16.0D) / 3.0D);
                    k.mesh(2 + bubble, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D + 0.01D * bubble).tint(SkillMaterial.SEABORNE_WATER.packed())
                            .alpha(0.5D * left));
                } else if (y < surface) {
                    k.mesh(2 + bubble, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D + 0.01D * bubble).tint(SkillMaterial.SEABORNE_WATER.packed())
                            .alpha(0.5D));
                } else {
                    int broke = since - (int) Math.ceil(Math.max(0.0D, rise) / 0.2D);
                    if (broke <= 6) {
                        double spread = Shells.ease((broke + 1.0D) / 6.0D);
                        k.mesh(2 + bubble, WorldMeshes.disc(FOAM, new Vec3(at.x(), surface + 0.02D, at.z()), 0.0D, 0.1D + 0.2D * spread)
                                .segments(16).tint(foam).alpha(0.5D * (1.0D - spread)));
                    }
                }
            }
        }
        int sunk = k.integer("sunk", 0);
        for (int index = 0; index < 4; index++) {
            Vec3 offset = k.args().vector("i" + index, null);
            if (offset == null) {
                continue;
            }
            Vec3 item = k.anchor().add(offset);
            if ((sunk & (1 << index)) == 0) {
                double spread = Shells.ease((age + 1.0D) / 8.0D);
                k.mesh(5 + index, WorldMeshes.disc(FOAM, new Vec3(item.x(), surface + 0.02D, item.z()), 0.12D, 0.15D + 0.2D * spread)
                        .segments(16).tint(foam).alpha(0.6D * (1.0D - Shells.ease((age - 4.0D) / 6.0D))));
            } else if (age < 8) {
                for (int bubble = 0; bubble < 2; bubble++) {
                    Vec3 at = item.add(0.06D * bubble, 0.3D * age / 8.0D + 0.05D * bubble, 0.0D);
                    k.mesh(9 + index * 2 + bubble, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D).tint(SkillMaterial.SEABORNE_WATER.packed())
                            .alpha(0.5D * (1.0D - age / 8.0D)));
                }
            }
        }
        if (k.at(0) && k.flag("fresh")) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.35D, 0.9D + k.random().nextDouble() * 0.2D);
        }
    }

    /**
     * The golem's frame vents on a heavy hit: on iron and copper golems two chest plates lift off the body and settle
     * as the seams open, and four smoke tongues jet out toward the attacker, then curl up and widen into the cloud that
     * the smoke field holds. Bone golems vent between the ribs, frost golems from under the head.
     */
    static void frameVent(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        String body = k.args().text("body", "IRON");
        Vec3 facing = CueKit.flat(k.heading());
        Vec3 side = CueKit.side(facing);
        Vec3 from = level(k.vector("from", facing), facing);
        Vec3 chest = k.at(0.0D, height * 0.55D, 0.0D).add(facing.multiply(0.2D + 0.15D * height));
        int plate = switch (body) {
            case "IRON" -> SkillMaterial.GOLEMANCY_IRON.packed();
            case "COPPER" -> SkillMaterial.GOLEMANCY_COPPER.packed();
            default -> -1;
        };
        if (plate >= 0 && age <= 6) {
            double lift = 0.06D * Math.sin(Math.PI * Math.min(1.0D, age / 6.0D));
            float yaw = (float) Math.atan2(facing.x(), facing.z());
            for (int index = -1; index <= 1; index += 2) {
                Vec3 at = chest.add(side.multiply(0.075D * height * index)).add(facing.multiply(lift));
                k.mesh(index < 0 ? 0 : 1, WorldMeshes.piece(at, FxPiece.PLATE, new Transform(Vec3.ZERO,
                        Quat.axisAngle(0.0F, 1.0F, 0.0F, yaw), new Vec3(0.13D * height, 0.15D * height, 0.04D), Quat.IDENTITY)).tint(plate));
            }
        }
        double t = Math.min(1.0D, (age + 1.0D) / 14.0D);
        double out = Shells.ease((age + 1.0D) / 5.0D);
        double alpha = 0.55D * (1.0D - Shells.ease((age - 8.0D) / 6.0D));
        for (int tongue = 0; tongue < 4; tongue++) {
            Vec3 root;
            Vec3 away;
            switch (body) {
                case "BONE" -> {
                    root = k.at(0.0D, height * (0.4D + 0.1D * tongue), 0.0D).add(facing.multiply(0.1D));
                    away = CueKit.turn(facing, -60.0D + 40.0D * tongue);
                }
                case "FROST" -> {
                    root = k.at(0.0D, height * 0.8D, 0.0D);
                    away = CueKit.turn(facing, 90.0D * tongue);
                }
                default -> {
                    double sign = tongue % 2 == 0 ? -1.0D : 1.0D;
                    root = k.at(0.0D, height * (tongue < 2 ? 0.75D : 0.4D), 0.0D).add(side.multiply(sign * height * (tongue < 2 ? 0.35D : 0.25D)));
                    away = side.multiply(sign);
                }
            }
            Vec3 jet = away.add(from.multiply(0.7D)).normalize();
            Vec3[] points = new Vec3[6];
            double[] widths = new double[6];
            for (int knot = 0; knot < points.length; knot++) {
                double s = knot / (points.length - 1.0D);
                points[knot] = jet.multiply(0.9D * out * s).add(0.0D, 0.5D * t * s * s, 0.0D);
                widths[knot] = (0.08D + 0.35D * t * s) * Math.sin(Math.PI * Math.max(0.1D, s * 0.9D + 0.05D));
            }
            k.mesh(2 + tongue, WorldMeshes.ribbon(MeshArt.BAND, root, points, widths).tint(FRAME_SMOKE).alpha(alpha * k.nearCamera(root)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.6D, 0.7D);
            k.sound("minecraft:block.wool.place", 0.4D, 0.8D);
        }
    }

    /** The frames finish a sweep of the field: a leaf-green wave runs out over it and growth puffs up behind, one per crop. */
    static void reapingFrames(CueKit k) {
        double reach = Math.max(1.0D, k.number("reach", 2.0D));
        Looks.wave(k, 0, k.ground(), 0.4D, reach, SkillMaterial.HERBALISM_LEAF.packed());
        if (k.at(0)) {
            CueKit.Brush puff = k.brush("minecraft:happy_villager");
            int puffs = k.count(Math.max(1, Math.min(16, k.integer("crops", 4))));
            for (int index = 0; index < puffs; index++) {
                k.point(puff, k.at(k.gauss(reach * 0.4D), 0.3D, k.gauss(reach * 0.4D)), Vec3.ZERO);
            }
            k.sound("minecraft:block.crop.break", 0.5D, 0.9D);
        }
    }

    /** The larder feeds its owner: crumbs of the {@code food} at the mouth, kept out of the eater's own view. */
    static void larderLink(CueKit k) {
        int crumbs = (int) Math.round(6.0D * k.firstPersonFade(k.anchor()));
        k.scatter(k.item(k.id("food", Id.minecraft("bread"))), k.anchor(), crumbs, 0.15D, 0.05D);
        k.sound("minecraft:entity.generic.eat", 0.5D, 1.0D);
    }

    /** {@code vector} level and of unit length, else {@code fallback}. */
    private static Vec3 level(Vec3 vector, Vec3 fallback) {
        Vec3 flat = CueKit.flat(vector);
        return flat.lengthSquared() < 1.0E-6D ? fallback : flat.normalize();
    }

    /** {@code radians} folded into -pi to pi. */
    private static double wrap(double radians) {
        double turned = radians % (Math.PI * 2.0D);
        if (turned > Math.PI) {
            turned -= Math.PI * 2.0D;
        } else if (turned < -Math.PI) {
            turned += Math.PI * 2.0D;
        }
        return turned;
    }

    /**
     * The golem's shield takes a hit: a blue-glass arc flashes across its front over 3 ticks and fades over 7, with iron
     * sparks off the face it met. A Perfect Guard adds a bright slate ring that snaps open and a star of glints.
     */
    private static void towerShield(CueKit k) {
        Vec3 toward = level(k.vector("direction", k.heading()), k.heading());
        boolean perfect = k.flag("perfect");
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 7.0D);
        double half = Math.toRadians(60.0D);
        double angle = GolemArt.sweepAngle(toward);
        k.mesh(0, WorldMeshes.arcBand(GolemArt.EDGE, k.ground().add(0.0D, 0.05D, 0.0D), 1.1D, 0.0D, 1.6D, angle - half, angle + half)
                .segments(12).tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.45D * fade));
        if (!k.at(0)) {
            return;
        }
        Vec3 point = k.anchor().add(toward.multiply(0.9D));
        k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), point, toward, 55.0D, perfect ? 10 : 5, 0.1D, 0.24D);
        if (perfect) {
            k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack").tint(SkillMaterial.BLOCKING_SLATE), point, Vec3.ZERO);
            CueMotifs.star(k, k.brush("adapt:ore_glint", "minecraft:wax_off").tint(SkillMaterial.BLOCKING_GLASS), point, toward, 6, 0.6D, 3);
            k.sound("minecraft:item.shield.block", 1.0D, 1.0D);
            k.sound("minecraft:block.anvil.land", 0.25D, 1.5D);
        } else {
            k.sound("minecraft:item.shield.block", 0.9D, 1.0D);
        }
    }

    /**
     * The ring bashes outward when the stance drops: a low shockwave of dust runs out from the golem's feet in the
     * direction away from its owner, over 8 ticks, and every golem's shield rings once.
     */
    private static void bastionBash(CueKit k) {
        Vec3 out = level(k.vector("direction", k.heading()), k.heading());
        double run = Shells.ease((k.age() + 1.0D) / 8.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 6.0D);
        double half = Math.toRadians(70.0D);
        double angle = GolemArt.sweepAngle(out);
        double radius = 0.6D + 2.4D * run;
        k.mesh(0, WorldMeshes.arcBand(GolemArt.EDGE, k.ground().add(0.0D, 0.04D, 0.0D), radius, 0.0D, 0.4D, angle - half, angle + half)
                .segments(14).tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.5D * fade));
        if (k.at(0)) {
            k.cone(k.brush("minecraft:poof"), k.ground(), out.add(0.0D, 0.15D, 0.0D), 70.0D, 8, 0.05D, 0.2D);
            k.sound("minecraft:item.shield.block", 0.7D, 0.9D);
        }
    }

    /** Moss light climbs the frame from the ground it stands on, and a few leaves shake loose near the top. */
    private static void mossMend(CueKit k) {
        double height = k.number("height", 1.0D);
        double climb = Shells.ease((k.age() + 1.0D) / 9.0D);
        k.mesh(0, WorldMeshes.band(GolemArt.LIGHT, k.anchor(), 0.45D, 0.0D, 0.15D + height * 0.75D * climb).segments(20).repeat(3.0D)
                .scroll(-k.age() * 0.015D, 0.0D).tint(MOSS).alpha(0.8D * GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 4.0D)));
        if (k.at(0)) {
            k.sound("minecraft:block.moss.place", 0.5D, 1.3D);
        }
        if (k.at(9)) {
            k.cone(k.brush("adapt:leaf_fall", "minecraft:composter"), k.at(0, height * 0.8D, 0), Vec3.UP, 60.0D, 3, 0.03D, 0.08D);
        }
    }

    /** The fireball the guardian struck back sheds forge sparks behind it, with an ember now and then. */
    private static void sparkTrail(CueKit k) {
        if (k.motion().lengthSquared() < RESTING) {
            return;
        }
        Vec3 back = k.motion().multiply(-0.25D);
        int sparks = k.count(2, k.envelope(4, 0));
        for (int i = 0; i < sparks; i++) {
            k.point(k.brush("adapt:forge_spark", "minecraft:crit"), k.anchor().add(k.gauss(0.12D), k.gauss(0.12D), k.gauss(0.12D)),
                    back.add(k.gauss(0.03D), 0.02D + k.gauss(0.02D), k.gauss(0.03D)));
        }
        if (k.every(3)) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), k.anchor(), back.multiply(0.5D));
        }
    }

    /** A hanging rope runs from the anchor to the far thing, where the pair's tint lights as it arrives. */
    private static void tether(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.at(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        int tint = tint(k.id("particle", null));
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 4.0D);
        double sag = -Math.min(0.4D, 0.06D * to.subtract(from).length());
        GolemArt.rope(k::mesh, 0, 8, from, to, sag, Shells.ease((k.age() + 1.0D) / TETHER_RUN), 0.03D, k.age() * 0.25D, tint, fade);
        double flash = Shells.ease((k.age() - TETHER_RUN + 1.0D) / 2.0D);
        k.mesh(8, GolemArt.mark(GolemArt.STAR, to, 0.2D + 0.3D * flash, k.age() * 0.1D, tint, flash * fade));
    }

    /** The colour a pair's tether takes from the mote it used to carry. */
    private static int tint(Id mote) {
        if (mote == null) {
            return GolemArt.ANIMUS;
        }
        return switch (mote.path()) {
            case "woodchip" -> 0xC89A5A;
            case "glyph" -> 0xB89CFF;
            case "clock_tick" -> 0xFFD86A;
            case "impact_ring" -> 0xFF9FB8;
            case "blood_mote" -> 0xC8202A;
            default -> GolemArt.ANIMUS;
        };
    }

    /** A gold star winks over the kill, widens once and thins out as the trophy drops. */
    private static void trophyGlint(CueKit k) {
        double open = Math.sin(Math.PI * Math.min(1.0D, (k.age() + 1.0D) / k.lifetime()));
        k.mesh(0, GolemArt.mark(GolemArt.STAR, k.at(0, 0.35D + 0.03D * k.age(), 0), 0.2D + 0.45D * open, k.age() * 0.08D, GOLD.packed(),
                open));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
        }
    }
}
