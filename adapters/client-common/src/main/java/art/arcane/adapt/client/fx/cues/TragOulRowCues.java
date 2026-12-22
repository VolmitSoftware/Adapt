package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/** Trag'Oul's thorns, bone, nova, lance and pair cues drawn as geometry. */
final class TragOulRowCues {
    static final Id BONE_TEXTURE = TradeArt.blockTexture(TragOulArt.BONE_BLOCK);
    static final Id STONE_TEXTURE = TradeArt.blockTexture(Id.minecraft("stone"));
    static final int THORN_TICKS = 8;
    static final double LANCE_LENGTH = 0.8D;
    static final double LANCE_TIP = 0.15D;
    private static final Vec3 SHARD = new Vec3(0.03D, 0.03D, 0.10D);
    private static final Vec3 CHIP = new Vec3(0.06D, 0.06D, 0.06D);
    private static final Id WOLF = Id.minecraft("wolf");
    private static final Id WITHER_SKULL = Id.minecraft("wither_skeleton_skull");
    private static final Map<String, String> GROUND_STEPS = Map.ofEntries(
            Map.entry("grass_block", "block.grass.step"), Map.entry("mycelium", "block.grass.step"),
            Map.entry("dirt_path", "block.grass.step"), Map.entry("dirt", "block.gravel.step"),
            Map.entry("coarse_dirt", "block.gravel.step"), Map.entry("podzol", "block.gravel.step"),
            Map.entry("farmland", "block.gravel.step"), Map.entry("gravel", "block.gravel.step"),
            Map.entry("clay", "block.gravel.step"), Map.entry("rooted_dirt", "block.rooted_dirt.step"),
            Map.entry("sand", "block.sand.step"), Map.entry("red_sand", "block.sand.step"),
            Map.entry("mud", "block.mud.step"), Map.entry("muddy_mangrove_roots", "block.muddy_mangrove_roots.step"),
            Map.entry("soul_sand", "block.soul_sand.step"), Map.entry("soul_soil", "block.soul_soil.step"),
            Map.entry("snow", "block.snow.step"), Map.entry("snow_block", "block.snow.step"));

    private TragOulRowCues() {
    }

    static void register(CueSet cues) {
        cues.cue("thorns", THORN_TICKS, TragOulRowCues::thorns);
        cues.cue("stone_thorns", 9, TragOulRowCues::stoneThorns);
        cues.cue("marrow_crack", 10, TragOulRowCues::marrowCrack);
        cues.cue("nova", 14, TragOulRowCues::nova);
        cues.cue("hit_flash", 8, TragOulRowCues::novaHit);
        cues.cue("nova_plague_jump", 16, TragOulRowCues::novaPlagueJump);
        cues.cue("lance_body", 1, TragOulRowCues::lanceBody);
        cues.cue("lance_launch", 7, TragOulRowCues::lanceLaunch);
        cues.cue("lance_hit", 7, TragOulRowCues::lanceHit);
        cues.cue("fist_lance", 1, TragOulRowCues::fistLance);
        cues.timed("blood_trail", 40, TragOulRowCues::bloodTrail);
        cues.cue("trail_step", 20, TragOulRowCues::trailStep);
        cues.cue("bleed_drips", 22, TragOulRowCues::bleedDrips);
        cues.cue("curse_glyphs", 12, TragOulRowCues::curseGlyphs);
        cues.cue("soul_soil", 10, TragOulRowCues::soulSoil);
        cues.cue("fish_scales", 12, TragOulRowCues::fishScales);
        cues.cue("dark_slash", 7, TragOulRowCues::darkSlash);
        cues.cue("siphon_link", 10, TragOulRowCues::siphonLink);
        cues.cue("pet_link", 10, TragOulRowCues::petLink);
        cues.cue("skull_crown", 10, TragOulRowCues::skullCrown);
        cues.cue("rift_tie", 12, TragOulRowCues::riftTie);
    }

    /** Where the cue's dx, dy and dz offset points from the anchor, or {@code fallback} without one. */
    static Vec3 offset(CueKit k, Vec3 fallback) {
        if (!k.args().has("dx")) {
            return fallback;
        }
        return k.anchor().add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
    }

    /** The level side a hit came from: hx and hz, else the look. */
    static Vec3 hitSide(CueKit k) {
        if (k.args().has("hx")) {
            return TragOulArt.unit(new Vec3(k.number("hx", 0.0D), 0.0D, k.number("hz", 0.0D)), CueKit.flat(k.look()));
        }
        return TragOulArt.unit(CueKit.flat(k.look()), new Vec3(0.0D, 0.0D, 1.0D));
    }

    private static double floor(CueKit k, Vec3 at) {
        Vec3 ground = k.groundAt(at);
        return ground == null ? k.ground().y() : ground.y();
    }

    private static double window(int age, int from, int to) {
        return TragOulArt.clamp((age - from + 1.0D) / Math.max(1, to - from + 1));
    }

    // Thorns: three long bone cones cross from the defender's chest into the attacker and slide back.
    static void thorns(CueKit k) {
        double h = k.number("h", 1.8D);
        Vec3 body = k.anchor().add(0.0D, 0.55D * h, 0.0D);
        Vec3 chest = k.vector("from", offset(k, body.add(k.heading().multiply(-1.5D))));
        Vec3 root = TragOulArt.thornRoot(chest, body);
        Vec3[] tips = TragOulArt.thornTips(chest, body);
        double reach = k.age() < 2 ? Shells.ease((k.age() + 1.0D) / 3.0D) : k.age() <= 4 ? 1.0D : 1.0D - (k.age() - 4) / 3.0D;
        double alpha = k.envelope(0, 3);
        boolean self = k.firstPersonSelf("defender");
        if (reach > 0.0D) {
            for (int i = 0; i < tips.length; i++) {
                spike(k, i, root, tips[i], reach, alpha, self);
            }
        }
        double ground = k.ground().y();
        boolean lethal = k.flag("lethal");
        for (int i = 0; i < tips.length; i++) {
            TragOulArt.drop(k, 3 + i, tips[i], ground, 2, THORN_TICKS, TragOulArt.POOL, TragOulArt.BLOOD);
        }
        if (lethal) {
            TragOulArt.drop(k, 6, tips[0].add(0.0D, -0.1D, 0.0D), ground, 2, THORN_TICKS, TragOulArt.POOL, TragOulArt.BLOOD);
            TragOulArt.drop(k, 7, tips[2].add(0.0D, -0.1D, 0.0D), ground, 2, THORN_TICKS, 0.14D, TragOulArt.BLOOD);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.4D, 1.4D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.bone_block.break", 0.7D, lethal ? 0.8D : 1.3D);
        }
    }

    /** One thorn cone from {@code root} toward {@code tip}; for the defender in first person it starts 1.5 out from the camera. */
    private static void spike(CueKit k, int slot, Vec3 root, Vec3 tip, double reach, double alpha, boolean self) {
        Vec3 dir = tip.subtract(root);
        double full = dir.length();
        if (full < 1.0E-4D) {
            return;
        }
        Vec3 u = dir.multiply(1.0D / full);
        double length = full * reach;
        double start = 0.0D;
        if (self) {
            while (start < length && k.nearCamera(root.add(u.multiply(start))) < 1.0D) {
                start += 0.05D;
            }
        }
        double shown = length - start;
        if (shown < 0.05D) {
            return;
        }
        double base = 0.055D * (1.0D - start / Math.max(full, 1.0E-4D));
        k.mesh(slot, WorldMeshes.lathe(BONE_TEXTURE, root.add(u.multiply(start)), new double[]{base, 0.0D}, new double[]{0.0D, shown})
                .axis(u).segments(8).tint(TragOulArt.IVORY).alpha(alpha));
    }

    // Stone Thorns: stone caps on the bone thorn tips, crumbling into chips at the attacker's feet.
    static void stoneThorns(CueKit k) {
        double h = k.number("h", 1.8D);
        Vec3 body = k.anchor().add(0.0D, 0.55D * h, 0.0D);
        Vec3 chest = k.vector("from", offset(k, body.add(k.heading().multiply(-1.5D))));
        Vec3 root = TragOulArt.thornRoot(chest, body);
        Vec3[] tips = TragOulArt.thornTips(chest, body);
        if (k.during(2, 3)) {
            for (int i = 0; i < tips.length; i++) {
                Vec3 u = TragOulArt.unit(tips[i].subtract(root), Vec3.UP);
                k.mesh(i, WorldMeshes.lathe(STONE_TEXTURE, tips[i].subtract(u.multiply(0.22D)), new double[]{0.045D, 0.045D, 0.0D},
                        new double[]{0.0D, 0.16D, 0.22D}).axis(u).segments(6).tint(SkillMaterial.PICKAXE_STONE.packed()));
            }
        }
        Vec3 middle = tips[1];
        TragOulArt.pieces(k, 3, middle, null, 6, FxPiece.FRAGMENT, CHIP, SkillMaterial.PICKAXE_STONE.packed(), 0.05D, 0.02D, 180.0D,
                3, 6, 9, 1.0D);
        double ground = k.ground().y();
        TragOulArt.drop(k, 10, tips[0], ground, 3, 9, TragOulArt.POOL, TragOulArt.BLOOD);
        TragOulArt.drop(k, 11, tips[2], ground, 3, 9, TragOulArt.POOL, TragOulArt.BLOOD);
        if (k.at(3)) {
            k.sound("minecraft:block.stone.break", 0.8D, 0.8D);
        }
    }

    // Marrow Armor: bone shards break off the torso on the side facing the attacker and fall to the ground.
    static void marrowCrack(CueKit k) {
        Vec3 look = TragOulArt.unit(CueKit.flat(k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = k.args().has("dx")
                ? TragOulArt.unit(new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 0.0D)), look) : look;
        Vec3 at = k.anchor().add(0.0D, 1.1D, 0.0D).add(side.multiply(0.35D));
        double strength = k.age() < 3 ? k.firstPersonFade(at) : 1.0D;
        TragOulArt.pieces(k, 0, at, side.add(0.0D, 0.4D, 0.0D), 5, FxPiece.SHARD, SHARD, TragOulArt.IVORY, 0.2D, 0.1D, 35.0D, 0, 6,
                10, strength);
        if (k.at(0)) {
            if (k.firstPersonFade(at) > 0.5D) {
                k.scatter(k.block(TragOulArt.BONE_BLOCK), at, 4, 0.1D, 0.05D);
            }
            k.sound("minecraft:block.bone_block.break", 0.6D, 1.3D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.bone_block.fall", 0.5D, 1.1D);
        }
    }

    /** The splash patches round a nova of {@code radius}: centre, then rings at half and 0.85 of the radius. */
    static Vec3[] novaPatches(Vec3 center, double radius) {
        int count = 1 + (radius > 2.0D ? 6 : 0) + (radius > 6.0D ? 10 : 0);
        Vec3[] patches = new Vec3[count];
        patches[0] = center;
        for (int i = 1; i < count; i++) {
            boolean outer = i > 6;
            int index = outer ? i - 7 : i - 1;
            int ring = outer ? 10 : 6;
            double angle = Math.PI * 2.0D * (index + (outer ? 0.5D : 0.0D)) / ring;
            double reach = radius * (outer ? 0.85D : 0.5D);
            patches[i] = center.add(Math.cos(angle) * reach, 0.0D, Math.sin(angle) * reach);
        }
        return patches;
    }

    /** The size of patch {@code index}: the outer ring keeps inside the radius. */
    static double patchRadius(int index, double radius) {
        if (index == 0) {
            return Math.min(0.45D * radius, 2.0D);
        }
        return Math.min((index > 6 ? 0.15D : 0.35D) * radius, 2.0D);
    }

    // Corpse Explosion: a blood splash laid in patches over the ground to the real radius, six shards skidding out.
    static void nova(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.break", 0.55D, 0.65D);
            k.sound("minecraft:block.respawn_anchor.deplete", 0.3D, 0.85D);
        }
        double radius = k.number("radius", 4.0D);
        int tint = k.color("tint", SkillMaterial.TRAGOUL_BLOOD).packed();
        TragOulCues.splinters(k, 0, radius, tint, TragOulArt.IVORY);
        boolean plagued = k.flag("plagued");
        int vein = k.flag("withered") ? TragOulArt.WITHER : TragOulArt.POISON;
        double alpha = k.age() <= 4 ? 0.45D : 0.45D * Math.max(0.0D, (14.0D - k.age()) / 10.0D);
        Vec3[] patches = novaPatches(k.anchor(), radius);
        for (int i = 0; i < patches.length; i++) {
            Vec3 floor = k.groundAt(patches[i]);
            if (floor == null) {
                continue;
            }
            double delay = i == 0 ? 0.0D : i <= 6 ? 1.5D : 2.5D;
            double grow = Shells.ease(TragOulArt.clamp((k.age() + 1.0D - delay) / (5.0D - delay)));
            double size = patchRadius(i, radius) * grow;
            if (size < 0.01D) {
                continue;
            }
            double yaw = TragOulArt.hash(i * 31L + 7L) * Math.PI * 2.0D;
            k.mesh(2 + i, WorldMeshes.disc(TragOulArt.SPLAT, floor, 0.0D, size).turn(yaw).tint(tint).alpha(alpha));
            if (i == 0) {
                k.mesh(20, WorldMeshes.disc(TragOulArt.SPLAT, floor.add(0.0D, 0.005D, 0.0D), 0.0D, size * 0.6D).turn(-yaw)
                        .tint(TragOulArt.DARK_BLOOD).alpha(Math.min(alpha, 0.3D)));
            }
            if (plagued) {
                k.mesh(30 + i, TragOulArt.floorCard(TragOulArt.ROOTS, floor.add(0.0D, 0.01D, 0.0D), yaw + 0.7D, size * 1.4D,
                        size * 0.7D).tint(vein).alpha(alpha / 0.45D * 0.4D));
            }
        }
        double reach = Math.min(3.0D, 0.6D * radius);
        TragOulArt.pieces(k, 50, k.anchor().add(0.0D, 0.3D, 0.0D), null, 6, FxPiece.SHARD, new Vec3(0.03D, 0.03D, 0.12D),
                TragOulArt.IVORY, reach / 7.0D, 0.08D, 360.0D, 0, 10, 14, 1.0D);
    }

    // A splinter already lodged in the damaged mob, a short fading tail back toward the corpse, blood dripping.
    static void novaHit(CueKit k) {
        Vec3 body = k.anchor();
        Vec3 from = k.vector("from", body.subtract(k.heading()));
        Vec3 u = TragOulArt.unit(body.subtract(from), k.heading());
        Vec3 tip = body.subtract(u.multiply(0.15D));
        Vec3 butt = tip.subtract(u.multiply(0.45D));
        double hold = k.age() <= 5 ? 1.0D : Math.max(0.0D, (8.0D - k.age()) / 3.0D);
        TragOulArt.link(k, 0, butt, tip, 1.0D, 0.0D, 0.0D, 0.06D, TragOulArt.IVORY, hold);
        if (k.age() <= 2) {
            TragOulArt.link(k, 1, butt.subtract(u.multiply(0.9D)), butt, 1.0D, 0.0D, 0.0D, 0.03D,
                    k.color("tint", SkillMaterial.TRAGOUL_BLOOD).packed(), 0.7D * (1.0D - k.age() / 3.0D));
        }
        double ground = floor(k, body);
        for (int i = 0; i < 3; i++) {
            TragOulArt.drop(k, 2 + i, tip.add(0.04D * (i - 1), 0.0D, 0.0D), ground, i == 2 ? 1 : 0, 8, TragOulArt.POOL,
                    TragOulArt.BLOOD);
        }
    }

    // Plague Nova's spread: clots of the affliction's colour lobbed out of the splash to each new host.
    static void novaPlagueJump(CueKit k) {
        int tint = k.flag("withered") ? TragOulArt.WITHER : TragOulArt.POISON;
        double radius = k.number("radius", 4.0D);
        double splash = k.number("novaRadius", radius);
        Vec3 corpse = k.ground();
        int count = Math.min(8, k.integer("count", 0));
        for (int i = 0; i < count; i++) {
            Vec3 host = k.vector("h" + i, null);
            if (host == null) {
                continue;
            }
            Vec3 feet = host.add(0.0D, -1.0D, 0.0D);
            Vec3 landing = k.groundAt(feet);
            Vec3 end = landing == null ? feet : landing;
            Vec3 flat = CueKit.flat(end.subtract(corpse));
            double distance = flat.length();
            Vec3 start = corpse.add(TragOulArt.unit(flat, new Vec3(1.0D, 0.0D, 0.0D))
                    .multiply(Math.max(0.5D, Math.min(splash, Math.min(splash, distance - 1.0D)))));
            int from = 2 + i;
            int to = 8 + i;
            if (k.age() >= from && k.age() <= to) {
                double t = (k.age() - from) / (double) (to - from);
                Vec3 clot = start.add(end.subtract(start).multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 1.4D, 0.0D);
                k.mesh(10 + 2 * i, WorldMeshes.sphere(TragOulArt.SOLID, clot, 0.07D, 5, 0.0D, 1.0D).segments(8).tint(tint).alpha(0.7D));
                k.mesh(11 + 2 * i, WorldMeshes.sphere(TragOulArt.SOLID, clot, 0.04D, 4, 0.0D, 1.0D).segments(6).tint(TragOulArt.BLOOD));
            }
            if (k.age() > to) {
                double fade = Math.max(0.0D, (16.0D - k.age()) / Math.max(1.0D, 16.0D - to));
                k.mesh(30 + i, WorldMeshes.disc(TragOulArt.SOLID, end.add(0.0D, 0.01D, 0.0D), 0.0D, 0.25D).tint(tint).alpha(0.6D * fade));
            }
        }
        int generation = Math.max(1, Math.min(4, k.integer("generation", 1)));
        Looks.wave(k, 0, k.at(0.0D, -0.7D, 0.0D), 0.2D, 0.4D + generation * 0.3D, 1, 6, 6, tint);
        if (k.at(1)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 0.6D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.slime.squish_small", 0.6D, 0.6D);
        }
    }

    /** The direction a flying lance points: along its motion, else where it looks. */
    static Vec3 lanceHeading(CueKit k) {
        Vec3 motion = k.motion();
        return motion.length() >= 0.05D ? motion.normalize() : k.look();
    }

    // Corpse Lances: a tapered ivory bone with a blood-red tip, nose first along its flight.
    static void lanceBody(CueKit k) {
        Vec3 dir = lanceHeading(k);
        lanceShaft(k, 0, dir, LANCE_TIP, LANCE_LENGTH, TragOulArt.IVORY);
        lanceShaft(k, 1, dir, 0.0D, LANCE_TIP + 0.02D, TragOulArt.BLOOD);
        if (k.every(3)) {
            Vec3 tip = k.anchor();
            k.flourish(6, (int age) -> WorldMeshes.sphere(TragOulArt.SOLID, tip.add(0.0D, -0.1D * age, 0.0D), 0.03D, 4, 0.0D, 1.0D)
                    .segments(6).tint(TragOulArt.BLOOD).alpha(1.0D - age / 6.0D));
        }
    }

    /** A tapered stretch of the lance from {@code from} to {@code to} blocks behind its tip, thickest at 40 percent. */
    static void lanceShaft(CueKit k, int slot, Vec3 dir, double from, double to, int tint) {
        int knots = 6;
        Vec3[] points = new Vec3[knots];
        double[] widths = new double[knots];
        for (int i = 0; i < knots; i++) {
            double back = from + (to - from) * i / (knots - 1.0D);
            double share = back / LANCE_LENGTH;
            points[i] = dir.multiply(-back);
            double swell = share <= 0.4D ? share / 0.4D : (1.0D - share) / 0.6D;
            widths[i] = 0.015D + (0.07D - 0.015D) * TragOulArt.clamp(swell);
        }
        k.mesh(slot, WorldMeshes.ribbon(TragOulArt.SOLID, k.anchor(), points, widths).tint(tint));
    }

    // The lance's launch: blood rises from the corpse's ground into the lance root, then three bone chips.
    static void lanceLaunch(CueKit k) {
        Vec3 root = k.anchor();
        Vec3 ground = k.ground();
        for (int i = 0; i < 3; i++) {
            double t = (k.age() + 1.0D - i * 0.5D) / 4.0D;
            if (t > 0.0D && t <= 1.0D) {
                Vec3 base = ground.add(Math.cos(i * 2.1D) * 0.25D, 0.0D, Math.sin(i * 2.1D) * 0.25D);
                k.mesh(i, WorldMeshes.sphere(TragOulArt.SOLID, base.add(root.subtract(base).multiply(Shells.ease(t))), 0.04D, 4, 0.0D, 1.0D)
                        .segments(6).tint(TragOulArt.BLOOD));
            }
        }
        TragOulArt.pieces(k, 4, root, Vec3.UP, 3, FxPiece.SHARD, SHARD, TragOulArt.IVORY, 0.12D, 0.1D, 30.0D, 3, 6, 7, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.5D, 1.3D);
            k.sound("minecraft:entity.wither.shoot", 0.25D, 1.8D);
        }
    }

    static void lanceHit(CueKit k) {
        Vec3 body = k.anchor().add(0.0D, 0.6D, 0.0D);
        boolean fist = k.flag("fist");
        if (k.at(0)) {
            k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), body, k.heading().multiply(-1.0D), 45.0D, 8, 0.15D, 0.3D);
            k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), body, Vec3.UP, 60.0D, 4, 0.08D, 0.2D);
            if (fist) {
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 1.0D);
            } else {
                k.sound("minecraft:item.trident.hit", 0.7D, k.number("pitch", 1.0D));
            }
            k.sound("adapt:tragoul.thorns", 0.4D, 1.4D);
        }
        if (fist && k.age() <= 4) {
            double t = (k.age() + 1.0D) / 5.0D;
            double outer = 0.15D + 0.2D * Shells.ease(t);
            k.mesh(0, WorldMeshes.disc(TragOulArt.SOLID, body, outer * 0.7D, outer).axis(k.heading()).segments(16)
                    .tint(SkillMaterial.UNARMED_LINEN.packed()).alpha(0.8D * (1.0D - t)));
            k.mesh(1, WorldMeshes.disc(TragOulArt.SOLID, body, outer * 0.85D, outer * 0.95D).axis(k.heading()).segments(16)
                    .tint(SkillMaterial.UNARMED_WARM_WHITE.packed()).alpha(0.9D * (1.0D - t)));
        }
    }

    static int wraps(int stacks) {
        return 1 + Math.min(4, Math.max(0, stacks));
    }

    // Fist Lances: linen wraps round the rear of the bone lance, one more per combo stack, and a loose end behind.
    static void fistLance(CueKit k) {
        Vec3 dir = lanceHeading(k);
        int bands = wraps(k.integer("stacks", 1));
        for (int i = 0; i < bands; i++) {
            Vec3 center = k.anchor().subtract(dir.multiply(0.45D + i * 0.075D));
            k.mesh(i, WorldMeshes.band(TragOulArt.SOLID, center, 0.028D, -0.018D, 0.018D).axis(dir).segments(8)
                    .tint(SkillMaterial.UNARMED_LINEN.packed()));
        }
        Vec3 side = CueKit.side(dir);
        Vec3[] points = new Vec3[4];
        double[] widths = {0.03D, 0.025D, 0.02D, 0.012D};
        for (int i = 0; i < points.length; i++) {
            double back = LANCE_LENGTH + 0.25D * i / 3.0D;
            double flutter = Math.sin(k.age() * 1.3D + i) * 0.04D * i;
            points[i] = dir.multiply(-back).add(side.multiply(flutter)).add(0.0D, -0.02D * i, 0.0D);
        }
        k.mesh(8, WorldMeshes.ribbon(TragOulArt.SOLID, k.anchor(), points, widths).tint(SkillMaterial.UNARMED_LINEN.packed()));
    }

    // Bleeding Path: a blood smear laid on the block for the trail's life, fading over its last 40 percent.
    static void bloodTrail(CueKit k) {
        Vec3 ground = k.ground();
        long block = (long) Math.floor(ground.x()) * 73856093L ^ (long) Math.floor(ground.z()) * 19349663L;
        double yaw = TragOulArt.hash(block) * Math.PI * 2.0D;
        double tail = 0.4D * k.lifetime();
        double alpha = 0.55D * TragOulArt.clamp((k.lifetime() - 1.0D - k.age()) / Math.max(1.0D, tail));
        k.mesh(0, WorldMeshes.disc(TragOulArt.SPLAT, ground, 0.0D, 0.225D).turn(yaw).tint(TragOulArt.BLOOD).alpha(alpha));
    }

    static void trailStep(CueKit k) {
        Vec3 along = TragOulArt.yawLook(k.number("yaw", 0.0D));
        TragOulArt.scuff(k, 0, k.anchor(), along, 0.3D, 0.1D, 0.35D * TragOulArt.fade(k.age(), 8, 20));
    }

    static void bleedDrips(CueKit k) {
        Vec3 from = k.anchor().add(0.0D, k.number("h", 1.0D), 0.0D);
        double ground = k.ground().y();
        int fall = TragOulArt.dropLands(from.y() - ground);
        int[] starts = {0, 7, 14};
        for (int i = 0; i < starts.length; i++) {
            TragOulArt.drop(k, i, from.add(0.05D * (i - 1), 0.0D, 0.0D), ground, starts[i], starts[i] + fall + 6, 0.12D,
                    TragOulArt.BLOOD);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.3D, 1.0D);
            k.sound("minecraft:block.honey_block.step", 0.15D, 0.8D);
        }
    }

    /** One glyph per curse weight, at least one and at most six. */
    static int glyphCount(int curses) {
        return Math.max(1, Math.min(6, curses));
    }

    /** Where glyph {@code index} of {@code count} lands round the feet. */
    static Vec3 glyphLanding(Vec3 feet, int index, int count) {
        double angle = Math.PI * 2.0D * index / Math.max(1, count);
        return feet.add(Math.cos(angle) * 0.25D, 0.0D, Math.sin(angle) * 0.25D);
    }

    // Cursed Communion: violet ink runes lift off the attacker and run down to the player's feet, sinking in.
    static void curseGlyphs(CueKit k) {
        int count = glyphCount(k.integer("curses", 0));
        int red = Math.min(count, 2 * Math.max(0, k.integer("cursed", 0)));
        Vec3 feet = offset(k, k.anchor().add(0.0D, -1.0D, 0.0D));
        Vec3 ground = k.groundAt(feet);
        Vec3 floor = ground == null ? feet : ground;
        for (int i = 0; i < count; i++) {
            int tint = i < red ? TragOulArt.BLOOD : SkillMaterial.ENCHANTING_INK.packed();
            int leave = i;
            int land = i + 5;
            Vec3 end = glyphLanding(floor, i, count);
            if (k.age() >= leave && k.age() < land) {
                double t = (k.age() - leave + 1.0D) / 5.0D;
                Vec3 at = k.anchor().add(end.add(0.0D, 0.1D, 0.0D).subtract(k.anchor()).multiply(t)).add(0.0D, -0.15D * Math.sin(Math.PI * t), 0.0D);
                k.mesh(i, WorldMeshes.sprite(TragOulArt.GLYPH, at, 0.18D, 0.18D).upright().tint(tint));
            } else if (k.age() >= land && k.age() < land + 4) {
                double fade = 1.0D - (k.age() - land) / 4.0D;
                k.mesh(i, TragOulArt.floorCard(TragOulArt.GLYPH, end.add(0.0D, 0.01D, 0.0D), i * 1.1D, 0.18D, 0.09D).tint(tint).alpha(fade));
                if (k.age() < land + 3) {
                    k.mesh(10 + i, WorldMeshes.sprite(TragOulArt.STAR, end.add(0.0D, 0.06D, 0.0D), 0.08D, 0.08D)
                            .tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()));
                }
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.6D);
        }
    }

    /** The step sound of {@code ground}, or the gravel step for a block without one here. */
    static String groundStep(Id ground) {
        return "minecraft:" + GROUND_STEPS.getOrDefault(ground == null ? "" : ground.path(), "block.gravel.step");
    }

    static boolean soulGround(Id ground) {
        return ground != null && ("soul_sand".equals(ground.path()) || "soul_soil".equals(ground.path()));
    }

    // Soul Soil Siphon: a blood seep closes in under the feet while clods of the real ground lift toward the shins.
    static void soulSoil(CueKit k) {
        Id ground = k.id("ground", Id.minecraft("dirt"));
        Vec3 floor = k.ground();
        double close = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 7.0D));
        double outer = 0.6D - 0.45D * close;
        double alpha = k.age() <= 6 ? 0.15D + 0.3D * close : 0.45D * Math.max(0.0D, (10.0D - k.age()) / 4.0D);
        k.mesh(0, WorldMeshes.disc(TragOulArt.SPLAT, floor, outer * 0.35D, outer).tint(TragOulArt.BLOOD).alpha(alpha));
        Id texture = TradeArt.blockTexture(ground);
        for (int i = 0; i < 3; i++) {
            Vec3 out = new Vec3(Math.cos(i * 2.094D + 0.4D), 0.0D, Math.sin(i * 2.094D + 0.4D));
            Vec3 at;
            double fade = 1.0D;
            if (k.age() <= 5) {
                double t = (k.age() + 1.0D) / 6.0D;
                double reach = 0.55D + (0.15D - 0.55D) * t;
                at = floor.add(out.multiply(reach)).add(0.0D, 0.06D + 0.35D * Math.sin(Math.PI * Math.min(1.0D, t * 0.8D)), 0.0D);
            } else {
                double t = Math.min(1.0D, (k.age() - 5.0D) / 2.0D);
                double height = 0.35D * Math.sin(Math.PI * 0.8D) * (1.0D - t);
                at = floor.add(out.multiply(0.15D)).add(0.0D, 0.06D + height, 0.0D);
                fade = Math.max(0.0D, (10.0D - k.age()) / 4.0D);
            }
            k.mesh(1 + i, WorldMeshes.lathe(texture, at, new double[]{0.085D, 0.085D}, new double[]{0.06D, -0.06D}).segments(4)
                    .turn(i * 0.7D).alpha(fade));
        }
        if (soulGround(ground) && k.age() <= 6) {
            double rise = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 3.0D));
            ElementLooks.flames(k, 5, floor, 0.3D, 0.3D * rise, rise * TragOulArt.fade(k.age(), 3, 6), true);
        }
        if (k.at(0)) {
            k.sound(groundStep(ground), 0.5D, 0.8D);
        }
    }

    /** The scale colour of a fish: salmon, else cod. */
    static int scaleColour(Id fish) {
        return fish != null && fish.path().contains("salmon") ? 0xC8573C : 0xB89A72;
    }

    // Fish Bones: silver fish scales and foam drops shed from the struck side of the torso, after the bone cracks.
    static void fishScales(CueKit k) {
        int age = k.age() - 2;
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.5D, 1.2D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.bone_block.hit", 0.6D, 1.4D);
        }
        if (age < 0) {
            return;
        }
        Vec3 side = hitSide(k);
        Vec3 at = k.anchor().add(0.0D, 1.2D, 0.0D).add(side.multiply(0.35D));
        double ground = k.ground().y();
        double near = age < 3 ? k.firstPersonFade(at) : 1.0D;
        int colour = scaleColour(k.id("fish", null));
        for (int i = 0; i < 5; i++) {
            double spin = age * 0.8D + i * 1.3D;
            double y = Math.max(ground + 0.01D, at.y() - 0.12D * age - 0.03D * i);
            Vec3 drift = side.multiply(0.04D * age).add(CueKit.side(side).multiply(0.08D * (i - 2) + 0.03D * Math.sin(spin)));
            Vec3 scale = at.withY(y).add(drift);
            double fade = Math.max(0.0D, (10.0D - age) / 4.0D);
            Vec3 normal = y <= ground + 0.01D ? Vec3.UP : new Vec3(Math.cos(spin), 0.8D, Math.sin(spin));
            k.mesh(i, TragOulArt.laid(TragOulArt.SOLID, scale, normal, side, 0.06D, 0.03D).tint(colour)
                    .alpha(Math.min(1.0D, fade) * near));
        }
        for (int i = 0; i < 4; i++) {
            TragOulArt.drop(k, 6 + i, at.add(CueKit.side(side).multiply(0.06D * (i - 1.5D))), ground, 2 + i, 12, TragOulArt.POOL,
                    SkillMaterial.SEABORNE_FOAM.packed());
        }
    }

    // Quiet Servants: ivory slashes on the victim, a low smoke curl at its feet and one blood fleck at the cut.
    static void darkSlash(CueKit k) {
        Vec3 body = k.at(0.0D, 1.1D, 0.0D);
        Vec3 heading = CueKit.flat(k.heading());
        Vec3 side = CueKit.side(heading);
        double fade = Looks.strength(k, 1.0D, 4.0D);
        double swing = Shells.ease((k.age() + 1.0D) / 3.0D);
        ElementLooks.slash(k, 0, body, Vec3.UP.add(side.multiply(0.6D)), heading, 0.9D, 0.35D, Math.toRadians(-50.0D + 100.0D * swing), fade,
                TragOulArt.IVORY);
        if (k.age() >= 1) {
            double back = Shells.ease(k.age() / 3.0D);
            ElementLooks.slash(k, 1, body, Vec3.UP.subtract(side.multiply(0.6D)), heading, 0.9D, 0.35D, Math.toRadians(50.0D - 100.0D * back),
                    fade, TragOulArt.IVORY);
        }
        if (k.during(1, 6)) {
            double smoke = 0.4D * Math.min(1.0D, k.age() / 1.0D) * TragOulArt.fade(k.age(), 3, 6);
            Vec3 floor = k.ground();
            for (int i = 0; i < 2; i++) {
                Vec3 base = floor.add(side.multiply(i == 0 ? 0.2D : -0.2D));
                double curl = (i == 0 ? 1.0D : -1.0D) * 0.08D * k.age();
                Vec3[] points = {Vec3.ZERO, side.multiply(curl * 0.5D).add(0.0D, 0.15D, 0.0D), side.multiply(curl).add(0.0D, 0.3D, 0.0D)};
                k.mesh(2 + i, WorldMeshes.ribbon(TragOulArt.SOLID, base, points, new double[]{0.08D, 0.06D, 0.01D})
                        .tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(smoke));
            }
        }
        if (k.during(2, 6)) {
            k.mesh(4, WorldMeshes.sprite(TragOulArt.SOLID, body.subtract(heading.multiply(0.3D)), 0.08D, 0.08D).tint(TragOulArt.BLOOD));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.player.attack.crit", 0.4D, 0.8D);
        }
    }

    /** A pet's own contented sound: the wolf's pant, else the species' ambient sound. */
    static Id petSound(Id species, SpeciesSounds.Voice voice, String wolf) {
        if (species == null || WOLF.equals(species)) {
            return Id.parse(wolf);
        }
        return SpeciesSounds.of(species, voice).orElse(Id.parse(wolf));
    }

    // Shared Siphon: a thin blood thread runs from the player's chest into the pet and lifts fur tufts.
    static void siphonLink(CueKit k) {
        Vec3 pet = offset(k, k.anchor().add(k.heading()));
        Vec3 start = k.anchor().add(TragOulArt.unit(pet.subtract(k.anchor()), k.heading()).multiply(0.6D));
        double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 5.0D));
        double tail = Shells.ease(TragOulArt.clamp((k.age() - 4.0D) / 5.0D));
        TragOulArt.link(k, 0, start, pet, head, tail, 0.06D, 0.04D, TragOulArt.BLOOD, k.firstPersonFade(start));
        if (k.age() >= 5) {
            double t = (k.age() - 4.0D) / 5.0D;
            for (int i = 0; i < 3; i++) {
                Vec3 tuft = pet.add(0.1D * (i - 1), 0.2D * Math.sin(Math.PI * t), 0.06D * (i - 1));
                k.mesh(1 + i, WorldMeshes.sprite(TragOulArt.SOLID, tuft, 0.07D, 0.07D).tint(SkillMaterial.TAMING_HIDE.packed())
                        .alpha(1.0D - t));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.sculk.spread", 0.4D, 1.4D);
        }
        if (k.at(6)) {
            k.sound(petSound(k.id("species", null), SpeciesSounds.Voice.AMBIENT, "minecraft:entity.wolf.pant"), k.anchor(), 0.4D, 1.3D);
        }
    }

    // Pain Shared Out: a blood thread from the struck mob to the biting pet and on to its victim, a tooth-mark flash.
    static void petLink(CueKit k) {
        Vec3 mob = offset(k, k.anchor().add(k.heading()));
        Vec3 pet = k.args().has("px")
                ? k.anchor().add(k.number("px", 0.0D), k.number("py", 0.0D), k.number("pz", 0.0D)) : null;
        double tail = Shells.ease(TragOulArt.clamp((k.age() - 6.0D) / 3.0D));
        if (pet != null) {
            double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 4.0D));
            TragOulArt.link(k, 0, k.anchor(), pet, head, tail, 0.08D, 0.035D, TragOulArt.BLOOD, 1.0D);
        }
        Vec3 from = pet == null ? k.anchor() : pet;
        double reach = Shells.ease(TragOulArt.clamp((k.age() - 1.0D) / 5.0D));
        TragOulArt.link(k, 1, from, mob, reach, tail, 0.06D, 0.05D, TragOulArt.BLOOD, 1.0D);
        if (k.age() >= 6) {
            double fade = Math.max(0.0D, 1.0D - (k.age() - 6.0D) / 4.0D);
            Vec3 toward = TragOulArt.unit(CueKit.flat(from.subtract(mob)), k.heading());
            k.mesh(2, WorldMeshes.card(TragOulArt.TEETH, mob.add(toward.multiply(0.3D)), new double[]{0.125D, 0.125D},
                    new double[]{0.125D, -0.125D}).across(CueKit.side(toward)).tint(TragOulArt.IVORY).alpha(fade));
        }
        double ground = floor(k, mob);
        for (int i = 0; i < 3; i++) {
            TragOulArt.drop(k, 3 + i, mob.add(0.05D * (i - 1), 0.0D, 0.0D), ground, 6, 10, TragOulArt.POOL, TragOulArt.BLOOD);
        }
        if (k.at(6)) {
            k.sound(petSound(k.id("species", null), SpeciesSounds.Voice.ANGRY, "minecraft:entity.wolf.growl"), mob, 0.35D, 1.4D);
        }
    }

    static String skullSound(Id head) {
        return WITHER_SKULL.equals(head) ? "minecraft:entity.wither_skeleton.hurt" : "minecraft:entity.skeleton.ambient";
    }

    static void skullCrown(CueKit k) {
        if (k.at(0)) {
            k.sound(skullSound(k.id("head", null)), 0.7D, 0.7D);
        }
    }

    // Rift Drained: for the owner only, a small violet fold opens and closes at the marked mob's chest.
    static void riftTie(CueKit k) {
        Vec3 mob = k.entity("mob");
        if (mob == null) {
            return;
        }
        Vec3 point = mob.add(0.0D, 0.6D * k.number("h", 1.8D), 0.0D);
        if (k.at(0)) {
            RiftFolds.GATHER.play(k, point, 0.3D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound(Id.minecraft("entity.endermite.step"), point, 0.3D, 0.8D);
        }
        TragOulArt.drop(k, 0, point, floor(k, mob), 4, 12, TragOulArt.POOL, TragOulArt.BLOOD);
    }
}
