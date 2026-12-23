package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;

/** Enchanting's marks in a fight: the warding pane, the siphon notches and book, thorns, the nova, inked knuckles and the fireproof band. */
final class EnchantingCombatCues {
    static final int NOTCH_LIFE = 12;
    static final int SIPHON_BOOK_LIFE = 9;
    static final int THORN_LIFE = 17;
    static final int KNUCKLE_LIFE = 7;
    static final int INK_LIFE = 7;
    static final int INK_HIT_LIFE = 9;
    static final int WRAP_TICKS = 200;
    static final int WRAP_OUT = 40;
    static final int BOND_EMBER_TICKS = 600;
    static final int BOND_SINK_TICKS = 6;
    static final int NOVA_LIFE = 12;
    static final int MAX_NOVA_HITS = 8;
    static final double NOVA_RADIUS = 1.6D;
    static final int MAX_NOTCHES = 5;
    static final int MAX_THORNS = 5;
    static final double WEARER_CHEST = 1.1D;
    static final double WRIST_HEIGHT = 0.8D;
    static final double WRIST_SIDE = 0.375D;
    private static final int VIOLET = SkillMaterial.ENCHANTING_INK.packed();
    private static final int PAPER = 0xEFE6D2;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id LAVA = Id.minecraft("lava");
    private static final Id FLOWING_LAVA = Id.minecraft("flowing_lava");
    private static final Map<Integer, Integer> SUNK = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Integer> eldest) {
            return size() > 64;
        }
    };

    private EnchantingCombatCues() {
    }

    static void register(CueSet cues) {
        cues.cue("siphon_notch", NOTCH_LIFE, EnchantingCombatCues::notch);
        cues.cue("siphon_book", SIPHON_BOOK_LIFE, EnchantingCombatCues::siphonBook);
        cues.cue("thorn_binding", THORN_LIFE, EnchantingCombatCues::thornBinding);
        cues.cue("thorny_knuckles", KNUCKLE_LIFE, EnchantingCombatCues::thornyKnuckles);
        cues.cue("knuckle_ink", INK_LIFE, EnchantingCombatCues::knuckleInk);
        cues.timed("knuckle_ink_held", WRAP_TICKS, EnchantingCombatCues::knuckleWrap);
        cues.cue("knuckle_ink_hit", INK_HIT_LIFE, EnchantingCombatCues::knuckleHit);
        cues.cue("fireproof_bond", 1, EnchantingCombatCues::fireproofBond);
        cues.cue("runic_nova", NOVA_LIFE, EnchantingCombatCues::runicNova);
    }

    /** The attacker's own tally of the focus: a short blood nick per stack at the hit, the newest inked violet. */
    static void notch(CueKit k) {
        Vec3 victim = k.entity("victim");
        if (victim == null) {
            return;
        }
        int stacks = Math.max(1, k.integer("stacks", 1));
        Vec3 offset = k.vector("hit", new Vec3(0.0D, 1.0D, 0.0D));
        Vec3 hit = victim.add(offset);
        Vec3 out = EnchantingPairCues.level(offset, EnchantingPairCues.level(k.anchor().subtract(victim), new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 along = CueKit.side(out);
        int count = Math.min(stacks, MAX_NOTCHES);
        double alpha = EnchantingPairCues.hold(k.age(), 6, NOTCH_LIFE);
        if (alpha > 0.0D) {
            for (int nick = 0; nick < count; nick++) {
                Vec3 at = hit.add(out.multiply(0.02D)).add(0.0D, (nick - (count - 1) * 0.5D) * 0.05D, 0.0D);
                k.mesh(nick, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.015D, 0.015D}, new double[]{0.11D, -0.11D}).axis(along)
                        .across(Vec3.UP).tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha(alpha));
                if (nick == count - 1) {
                    k.mesh(MAX_NOTCHES, WorldMeshes.card(MeshArt.BAND, at.add(out.multiply(0.004D)), new double[]{0.004D, 0.004D},
                            new double[]{0.1D, -0.1D}).axis(along).across(Vec3.UP).tint(VIOLET).alpha(alpha));
                }
            }
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("block.bone_block.step"), hit, 0.25D, 1.0D + 0.06D * stacks);
        }
    }

    /** A page lifts off the corpse and flips once on a violet thread as a few bone shards drop away. */
    static void siphonBook(CueKit k) {
        double rise = Shells.ease((k.age() + 1.0D) / 8.0D);
        Vec3 page = k.at(0.0D, 0.4D * rise, 0.0D);
        double alpha = EnchantingPairCues.hold(k.age(), 6, SIPHON_BOOK_LIFE);
        if (alpha > 0.0D) {
            Vec3 axis = CueKit.side(k.heading());
            Quat flip = Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) (Math.PI * rise));
            k.mesh(0, WorldMeshes.box(page, new Transform(Vec3.ZERO, flip, new Vec3(0.2D, 0.006D, 0.14D), Quat.IDENTITY))
                    .tint(PAPER).alpha(alpha));
            MeshArt.taper(k, 1, VIOLET, 0.05D, alpha, new Vec3(0.0D, 0.4D * rise - 0.02D, 0.0D),
                    new Vec3(0.03D, 0.26D * rise, 0.02D), new Vec3(-0.02D, 0.12D * rise, -0.01D), new Vec3(0.0D, 0.0D, 0.0D));
        }
        if (k.at(1)) {
            k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash").tint(SkillMaterial.TRAGOUL_IVORY), k.anchor(),
                    new Vec3(0.0D, -1.0D, 0.0D), 50.0D, 3, 0.05D, 0.12D);
            k.sound("minecraft:block.bone_block.break", 0.4D, 1.3D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.7D, 0.9D);
        }
    }

    /** Thorns stab out of the wearer's armour into the attacker, hold, and pull back, leaving a little blood. */
    static void thornBinding(CueKit k) {
        Vec3 wearer = k.entity("wearer");
        Vec3 fromWearer = wearer == null ? null : k.anchor().subtract(wearer.add(0.0D, WEARER_CHEST, 0.0D));
        Vec3 dir = GearMeshes.unit(k.vector("dir", fromWearer), k.heading());
        int count = Math.max(1, Math.min(MAX_THORNS, k.integer("thorns", 1)));
        double stab = Shells.ease((k.age() + 1.0D) / 2.0D);
        double pull = k.age() < 4 ? 0.0D : Shells.ease((k.age() - 3.0D) / 4.0D);
        double alpha = (1.0D - pull) * k.nearCamera(k.anchor());
        Vec3 side = CueKit.side(dir);
        Vec3 up = side.cross(dir).normalize();
        Quat pose = EnchantingPairCues.pointing(dir);
        if (alpha > 0.0D) {
            for (int thorn = 0; thorn < count; thorn++) {
                double angle = thorn * 2.4D;
                double spread = thorn == 0 ? 0.0D : 0.07D;
                Vec3 base = k.anchor().add(side.multiply(Math.cos(angle) * spread)).add(up.multiply(Math.sin(angle) * spread));
                double depth = 0.07D - 0.125D - 0.2D * (1.0D - stab) - 0.2D * pull;
                Vec3 centre = base.add(dir.multiply(depth));
                k.mesh(thorn * 2, WorldMeshes.piece(centre, FxPiece.SHARD,
                        new Transform(Vec3.ZERO, pose, new Vec3(0.04D, 0.25D, 0.04D), Quat.IDENTITY)).tint(VIOLET).alpha(alpha));
                k.mesh(thorn * 2 + 1, WorldMeshes.box(centre.subtract(dir.multiply(0.11D)),
                        new Transform(Vec3.ZERO, pose, new Vec3(0.05D, 0.02D, 0.05D), Quat.IDENTITY))
                        .tint(SkillMaterial.TRAGOUL_IVORY.packed()).alpha(alpha));
            }
        }
        double bleed = GearMeshes.window(k, 1, 6);
        if (bleed >= 0.0D) {
            for (int drop = 0; drop < 3; drop++) {
                Vec3 at = k.anchor().add(side.multiply((drop - 1) * 0.05D)).add(0.0D, -0.03D * drop - 0.35D * bleed * bleed, 0.0D);
                k.mesh(MAX_THORNS * 2 + drop, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D, 6, 0.0D, 1.0D).segments(8)
                        .tint(SkillMaterial.TRAGOUL_BLOOD.packed()).alpha(1.0D - bleed));
            }
        }
        double pool = GearMeshes.window(k, 6, 11);
        if (pool >= 0.0D) {
            Vec3 at = pool(k);
            k.mesh(MAX_THORNS * 2 + 3, WorldMeshes.disc(MeshArt.BAND, at, 0.0D, 0.15D).segments(20)
                    .tint(0x4A0E0E).alpha(0.8D * (1.0D - pool)));
        }
        if (k.at(0)) {
            k.sound("minecraft:enchant.thorns.hit", 0.8D, 1.0D);
        }
        if (k.at(6)) {
            k.sound(Id.minecraft("block.pointed_dripstone.drip_lava"), pool(k), 0.4D, 1.0D);
        }
    }

    private static Vec3 pool(CueKit k) {
        Vec3 ground = k.groundAt(k.anchor());
        return ground == null ? k.at(0.0D, -1.0D, 0.0D) : ground;
    }

    /**
     * A blooded blade's enchantments burst from the kill: a blood line and a circle of glyphs in the strongest
     * enchantment's colour run out over the floor, and a glyph marks each creature they strike, with embers under a
     * burning blade.
     */
    static void runicNova(CueKit k) {
        double out = Shells.ease((k.age() + 1.0D) / 6.0D);
        double strength = GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 6.0D);
        Vec3 floor = k.ground();
        double shown = strength * k.nearCamera(floor);
        int rune = k.color("rune", SkillMaterial.ENCHANTING_INK).packed();
        k.mesh(0, GolemArt.edgeDisc(floor.add(0.0D, 0.01D, 0.0D), Vec3.UP, NOVA_RADIUS * out, 0.12D,
                SkillMaterial.TRAGOUL_BLOOD.packed(), 0.7D * shown));
        TradeArt.glyphRing(k, 1, floor, NOVA_RADIUS * 0.8D * out, k.age() * 0.06D, 0.85D * shown, rune);
        CueKit.Brush spark = k.flag("burning") ? k.brush("adapt:ember", "minecraft:flame") : k.brush("minecraft:crit");
        int hits = Math.min(MAX_NOVA_HITS, k.integer("hits", 0));
        for (int index = 0; index < hits; index++) {
            Vec3 offset = k.args().vector("hit" + index, null);
            if (offset == null) {
                continue;
            }
            Vec3 hit = k.anchor().add(offset);
            k.mesh(2 + index, WorldMeshes.sprite(GLYPH, hit, 0.2D, 0.2D).tint(rune).alpha(0.9D * strength * k.nearCamera(hit)));
            if (k.at(0)) {
                k.scatter(spark, hit, 3, 0.15D, 0.05D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.6D);
        }
    }

    /** A linen ring opens off the punch and a few violet barbs prick in and out. */
    static void thornyKnuckles(CueKit k) {
        Vec3 punch = GearMeshes.unit(k.vector("punch", null), k.heading());
        double open = Shells.ease((k.age() + 1.0D) / 4.0D);
        if (k.age() < 4) {
            k.mesh(0, GolemArt.edgeDisc(k.anchor(), punch, 0.12D + 0.18D * open, 0.04D, SkillMaterial.UNARMED_LINEN.packed(),
                    0.7D * (1.0D - open)));
        }
        double alpha = EnchantingPairCues.hold(k.age(), 3, 6);
        int barbs = Math.max(1, Math.min(3, k.integer("thorns", 1)));
        Vec3 side = CueKit.side(punch);
        Quat pose = EnchantingPairCues.pointing(punch);
        if (alpha > 0.0D) {
            for (int barb = 0; barb < barbs; barb++) {
                Vec3 at = k.anchor().add(side.multiply((barb - (barbs - 1) * 0.5D) * 0.06D)).subtract(punch.multiply(0.035D));
                k.mesh(1 + barb, WorldMeshes.box(at, new Transform(Vec3.ZERO, pose, new Vec3(0.03D, 0.13D, 0.03D), Quat.IDENTITY))
                        .tint(VIOLET).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:enchant.thorns.hit", 0.6D, 1.3D);
        }
    }

    /** Ink splashes over the knuckles as the script is written. */
    static void knuckleInk(CueKit k) {
        double alpha = EnchantingPairCues.hold(k.age(), 3, INK_LIFE) * k.nearCamera(k.anchor());
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.sprite(GearMeshes.SPLAT, k.anchor(), 0.2D, 0.2D).turn(GearMeshes.lay(k.anchor())).tint(VIOLET)
                    .alpha(0.9D * alpha));
        }
        if (k.at(1)) {
            k.scatter(k.brush("minecraft:squid_ink"), k.anchor(), 2, 0.04D, 0.0D);
            k.sound("minecraft:item.ink_sac.use", 0.6D, 1.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.8D, 0.8D);
        }
    }

    /** An inked wrap round the main-hand wrist while that hand is bare. */
    static void knuckleWrap(CueKit k) {
        if (!k.flag("bare") || k.firstPersonActor()) {
            return;
        }
        int ticks = Math.max(1, k.integer("ticks", WRAP_TICKS));
        double alpha = Math.min(Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((ticks - k.age()) / (double) WRAP_OUT));
        if (alpha <= 0.0D) {
            return;
        }
        Vec3 wrist = wrist(k);
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_EXPERIENCE);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, wrist, 0.07D, -0.035D, 0.035D).segments(16).tint(VIOLET).alpha(0.9D * alpha));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, wrist, 0.072D, 0.03D, 0.04D).segments(16).tint(rune.packed()).alpha(alpha));
    }

    /** Where the main-hand wrist rests: over the feet, to that hand's side of the body. */
    static Vec3 wrist(CueKit k) {
        Vec3 side = CueKit.side(EnchantingPairCues.heading(k.bodyYaw()));
        if (side.dot(k.handSide(true)) < 0.0D) {
            side = side.multiply(-1.0D);
        }
        return k.anchor().add(0.0D, WRIST_HEIGHT, 0.0D).add(side.multiply(WRIST_SIDE));
    }

    /** An inked knuckle leaves a smudge and a drop on the target, with an ember when the script carries fire. */
    static void knuckleHit(CueKit k) {
        Rgb rune = k.color("rune", SkillMaterial.ENCHANTING_INK);
        double alpha = EnchantingPairCues.hold(k.age(), 4, INK_HIT_LIFE);
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.sprite(GearMeshes.SPLAT, k.anchor(), 0.25D, 0.12D).turn(GearMeshes.lay(k.anchor()))
                    .tint(rune.packed()).alpha(0.85D * alpha));
        }
        if (k.at(0)) {
            k.point(k.brush("minecraft:squid_ink"), k.anchor(), new Vec3(0.0D, -0.05D, 0.0D));
            if (k.flag("fire")) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), k.anchor(), new Vec3(0.0D, 0.04D, 0.0D));
            }
            k.sound("minecraft:block.wool.hit", 0.35D, 1.2D);
        }
    }

    /** An ink band closes round the fireproofed drop and settles faint; in lava it sheds an ember now and then. */
    static void fireproofBond(CueKit k) {
        Vec3 item = k.anchor();
        double sink = 1.0D;
        if (!k.flag("floats") && lava(k.fluid(item.add(0.0D, 0.25D, 0.0D)))) {
            sink = sunk(k);
            if (sink <= 0.0D) {
                return;
            }
        } else {
            synchronized (SUNK) {
                SUNK.remove(k.entityId());
            }
        }
        Vec3 centre = item.add(0.0D, 0.12D, 0.0D);
        double close = Shells.ease((k.age() + 1.0D) / 9.0D);
        double gap = Math.PI * 0.5D * (1.0D - close);
        double settle = k.age() < 8 ? 0.0D : Shells.ease((k.age() - 7.0D) / 6.0D);
        double strength = (0.7D - 0.4D * settle) * sink;
        Rgb tint = k.color("tint", SkillMaterial.ENCHANTING_INK);
        WorldMeshes.Mesh band = WorldMeshes.band(MeshArt.BAND, centre, 0.22D, -0.03D, 0.03D).segments(24).tint(tint.packed())
                .alpha(strength);
        k.mesh(0, gap > 1.0E-3D ? band.sweep(gap * 0.5D, Math.PI * 2.0D - gap * 0.5D) : band);
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, centre, 0.224D, 0.025D, 0.035D).segments(24)
                .tint(SkillMaterial.NETHER_SOUL.packed()).alpha(0.35D * sink));
        if (lava(k.fluid(item))) {
            if (k.age() < BOND_EMBER_TICKS && k.every(10)) {
                k.point(k.brush("adapt:ember", "minecraft:flame"), centre, new Vec3(0.0D, 0.03D, 0.0D));
            }
            if (!lava(k.fluid(item.subtract(k.motion())))) {
                k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
            }
        }
    }

    private static double sunk(CueKit k) {
        int since;
        synchronized (SUNK) {
            since = SUNK.computeIfAbsent(k.entityId(), (Integer ignored) -> k.age());
        }
        return 1.0D - (k.age() - since) / (double) BOND_SINK_TICKS;
    }

    static boolean lava(Id fluid) {
        return LAVA.equals(fluid) || FLOWING_LAVA.equals(fluid);
    }
}
