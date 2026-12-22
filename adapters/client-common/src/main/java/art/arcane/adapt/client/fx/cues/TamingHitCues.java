package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Taming's smaller coded cues: hits, procs, pickups and the pair abilities' secondary beats. */
final class TamingHitCues {
    private static final Rgb BARDING = new Rgb(143, 163, 176);
    private static final Rgb AMBER = new Rgb(242, 193, 78);
    private static final Rgb LEATHER = new Rgb(150, 98, 58);
    private static final Rgb GOLD = new Rgb(250, 214, 92);
    private static final Rgb CRIMSON = new Rgb(190, 40, 60);

    static final int OATH_TICKS = 12;
    static final int RELAY_TICKS = 14;

    private TamingHitCues() {
    }

    /** Oathbound: a gold collar that closes in on the pet's neck as its Resistance takes hold, with one glint. */
    static void oathGuard(CueKit k) {
        Vec3 neck = k.at(0.0D, k.number("lift", 0.6D), 0.0D);
        double radius = k.number("radius", 0.35D);
        double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
        NatureLooks.collar(k, 0, neck, radius * (1.4D - 0.4D * cinch), Looks.strength(k, 1.0D, 5.0D), SkillMaterial.TAMING_GOLD.packed());
        if (k.at(3)) {
            k.point(k.brush("adapt:ore_glint", "minecraft:wax_on").tint(SkillMaterial.TAMING_GOLD), neck.add(0.0D, 0.05D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.tripwire.attach", 0.45D, 1.2D);
        }
    }

    /**
     * Pack Strength: a lead runs from the pet that holds the leader aura to the pet it passes to, then a gold collar
     * closes on the pet that took it.
     */
    static void packRelay(CueKit k) {
        double lift = k.number("lift", 0.6D);
        Vec3 neck = k.at(0.0D, lift, 0.0D);
        Vec3 from = k.vector("from", neck);
        double strength = Looks.strength(k, 1.0D, 5.0D);
        double reach = Shells.ease((k.age() + 1.0D) / 4.0D);
        NatureLooks.leash(k, 0, from, from.add(neck.subtract(from).multiply(reach)), strength, SkillMaterial.TAMING_HIDE.packed());
        if (k.age() >= 4) {
            double cinch = Shells.ease((k.age() - 3.0D) / 4.0D);
            NatureLooks.collar(k, 4, neck, k.number("radius", 0.35D) * (1.4D - 0.4D * cinch), strength, SkillMaterial.TAMING_GOLD.packed());
        }
        if (k.at(4)) {
            k.sound("minecraft:block.tripwire.attach", 0.4D, 1.4D);
        }
    }

    static void register(CueSet cues) {
        adaptations(cues);
        guards(cues);
        bites(cues);
        care(cues);
    }

    private static void adaptations(CueSet cues) {
        cues.cue("oath_guard", OATH_TICKS, TamingHitCues::oathGuard);
        cues.cue("pack_relay", RELAY_TICKS, TamingHitCues::packRelay);
        cues.cue("battle_bond", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:crit"), k.at(0, 0.27, 0), new Vec3(0, 0.055, 0));
            }
        });
        cues.cue("fetch_pickup", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.item.pickup", 0.32, 1.35);
            }
        });
        cues.cue("strider_ember", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:small_flame"), k.at(0, 0.04, 0), new Vec3(0, 0.025, 0));
            }
        });
        cues.cue("mounted_strike", 6, (CueKit k) -> {
            Vec3 drive = k.heading();
            Vec3 across = CueKit.side(drive);
            double power = Math.max(4.0D, k.number("power", 5.0D));
            Vec3 high = k.anchor().add(across.multiply(0.5D)).add(0.0D, 0.7D, 0.0D);
            Vec3 low = k.anchor().add(across.multiply(-0.5D)).add(0.0D, -0.3D, 0.0D);
            double reach = Shells.ease((k.age() + 1.0D) / 2.0D);
            Looks.tether(k, 0, high, high.add(low.subtract(high).multiply(reach)), 0.03D, Looks.strength(k, 1.0D, 3.0D),
                    TamingCues.STEEL.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.breathe", 0.4D, 0.9D);
                k.sound("minecraft:item.trident.return", 0.35D, 1.3D);
            }
            if (k.at(2)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.BOND), k.anchor(), drive, 35.0D, (int) Math.min(8.0D, power), 0.15D, 0.3D);
            }
        });
        cues.cue("mount_guard", 6, (CueKit k) -> {
            Vec3 front = k.heading();
            NatureLooks.crescentWall(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.45D, 0.0D, 0.4D, NatureLooks.angle(front) - Math.PI / 4.0D,
                    Looks.strength(k, 1.0D, 3.0D), BARDING.packed());
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.3D, 1.4D);
            }
        });
        cues.cue("pain_split", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("blood_mote").tint(AMBER), k.anchor(), 4, 0.1D, 0.03D);
                k.sound("minecraft:block.amethyst_cluster.hit", 0.55D, 0.8D);
            }
            if (k.age() >= 2) {
                double reach = Shells.ease((k.age() - 1.0D) / 3.0D);
                double strength = Looks.strength(k, 3.0D, 3.0D);
                for (int spoke = 0; spoke < 3; spoke++) {
                    Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), spoke * 120.0D + 20.0D);
                    Vec3 end = k.anchor().add(out.multiply(0.8D * reach)).add(0.0D, -0.3D * reach, 0.0D);
                    Looks.tether(k, spoke, k.anchor(), end, 0.02D, strength, AMBER.packed());
                }
            }
        });
        cues.cue("empathy", 12, (CueKit k) -> {
            if (k.age() < 10) {
                NatureLooks.paws(k, 2, k.at(0.0D, 0.02D, 0.0D), 0.7D, Math.min(Shells.ease((k.age() + 1.0D) / 2.0D),
                        Shells.ease((10.0D - k.age()) / 4.0D)), TamingCues.GROWTH.packed());
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.pant", 0.7D, 1.2D);
            }
            if (k.age() >= 3) {
                double strength = Math.min(Shells.ease((k.age() - 2.0D) / 2.0D), Shells.ease((12.0D - k.age()) / 4.0D));
                Looks.swirl(k, 0, k.at(0.0D, 0.3D, 0.0D), 0.5D, 0.8D, k.age() * 0.06D, strength, TamingCues.WARM.packed());
            }
            if (k.at(4)) {
                k.sound("minecraft:block.note_block.bell", 0.5D, 1.6D);
            }
        });
        cues.cue("alpha_boost", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:wax_on"), k.at(0, 0.32, 0), new Vec3(0.016, 0.03, 0));
            }
        });
    }

    private static void guards(CueSet cues) {
        cues.cue("armor_glance", 8, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(TamingCues.STEEL), k.anchor(), Vec3.ZERO);
                k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
            }
            if (k.at(1)) {
                Vec3 off = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), k.random().nextDouble() * 360.0D);
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), k.anchor().add(off.multiply(0.3D)), off.add(0.0D, 0.6D, 0.0D), 30.0D, 6, 0.15D, 0.28D);
            }
        });
        cues.cue("pack_bounce", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.slime_block.fall", 0.6D, 1.1D);
            }
        });
        cues.cue("pack_smash", 8, (CueKit k) -> {
            Looks.wave(k, 0, k.at(0.0D, 0.02D, 0.0D), 0.2D, 1.2D, TamingCues.STONE.packed());
            if (k.at(0)) {
                k.point(k.brush("impact_ring").tint(TamingCues.BOND), k.at(0.0D, 0.05D, 0.0D), Vec3.ZERO);
                k.cone(k.brush("rock_chip").tint(TamingCues.STONE), k.at(0.0D, 0.1D, 0.0D), Vec3.UP, 70.0D, 8, 0.15D, 0.25D);
                k.sound("minecraft:item.mace.smash_ground", 0.6D, 1.1D);
            }
        });
        cues.cue("disarm_snap", 8, (CueKit k) -> {
            Vec3 face = k.heading();
            Vec3 hand = k.anchor().add(CueKit.side(face).multiply(0.35D)).add(face.multiply(0.2D));
            if (k.at(0)) {
                k.point(k.brush("knuckle_spark").tint(TamingCues.BOND), hand, Vec3.ZERO);
                k.sound("minecraft:entity.player.attack.knockback", 0.5D, 1.4D);
            }
            if (k.at(1)) {
                k.cone(k.brush("steel_spark").tint(TamingCues.STEEL), hand, face.add(0.0D, 0.8D, 0.0D), 35.0D, 5, 0.12D, 0.22D);
            }
        });
        cues.cue("catapult_burst", 6, (CueKit k) -> {
            Looks.wave(k, 0, k.at(0.0D, -0.4D, 0.0D), 0.3D, 1.4D, 0xF0F4FF);
            if (k.at(0)) {
                k.sound("minecraft:entity.breeze.wind_burst", 0.6D, 1.2D);
            }
        });
    }

    private static void bites(CueSet cues) {
        cues.cue("cutpurse", 12, (CueKit k) -> {
            Vec3 to = k.vector("to", k.anchor());
            if (k.at(0)) {
                k.cone(k.brush("xp_glint").tint(GOLD), k.anchor(), Vec3.UP, 40.0D, 3, 0.06D, 0.1D);
                k.sound("minecraft:entity.fox.bite", 0.5D, 1.3D);
            }
            if (k.during(1, 7)) {
                double t = k.age() / 7.0D;
                Vec3 at = k.anchor().add(to.subtract(k.anchor()).multiply(t)).add(0.0D, Math.sin(t * Math.PI) * 0.7D, 0.0D);
                k.point(k.brush("xp_glint").tint(GOLD), at, Vec3.ZERO);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.item.pickup", 0.5D, 1.6D);
            }
        });
        cues.cue("flank_mark", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.growl", 0.16D, 1.22D);
            }
        });
        cues.cue("carrion_feast", 12, (CueKit k) -> {
            double radius = Math.max(0.6D, k.number("radius", 2.0D) * 0.5D);
            double close = Shells.ease((k.age() + 1.0D) / 10.0D);
            NatureLooks.creep(k, 0, k.at(0.0D, -0.45D, 0.0D), radius * (1.0D - 0.6D * close), Looks.strength(k, 1.0D, 4.0D),
                    TamingCues.BLOOD.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.generic.eat", 0.6D, 0.8D);
            }
        });
        cues.cue("hoglin_refuse", 12, (CueKit k) -> {
            Vec3 snout = k.anchor().add(k.look().multiply(0.7D)).add(0.0D, -0.3D, 0.0D);
            Vec3 across = CueKit.side(k.look());
            if (k.at(0) || k.at(4)) {
                k.cone(k.brush("minecraft:smoke"), snout.add(across.multiply(0.12D)), k.look().add(0.0D, -0.3D, 0.0D), 15.0D, 2, 0.08D, 0.12D);
                k.cone(k.brush("minecraft:smoke"), snout.add(across.multiply(-0.12D)), k.look().add(0.0D, -0.3D, 0.0D), 15.0D, 2, 0.08D, 0.12D);
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.hoglin.angry", 0.5D, 1.0D);
            }
            if (k.at(6)) {
                k.cone(k.brush("dirt_clod"), k.at(0.0D, -0.95D, 0.0D), k.look().multiply(-1.0D), 40.0D, 3, 0.08D, 0.12D);
            }
        });
        cues.cue("hoglin_bond", 12, (CueKit k) -> {
            double cinch = Shells.ease((k.age() + 1.0D) / 4.0D);
            NatureLooks.collar(k, 0, k.at(0.0D, 0.1D, 0.0D), 0.85D - 0.2D * cinch, Looks.strength(k, 1.0D, 4.0D), CRIMSON.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.hoglin.ambient", 0.5D, 1.3D);
            }
            if (k.at(8)) {
                k.sound("minecraft:entity.wolf.ambient", 0.3D, 0.7D);
            }
        });
        cues.cue("quarry_trophy", 2, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("xp_glint").tint(GOLD), k.at(0.0D, 0.2D, 0.0D), 5, 0.2D, 0.05D);
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.6D);
            }
        });
        cues.cue("lava_fetch", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.lava.pop", 0.6D, 1.0D);
            }
        });
    }

    private static void care(CueSet cues) {
        cues.cue("mule_stow", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("xp_glint").tint(GOLD), k.at(0.0D, 0.5D, 0.0D), new Vec3(0.0D, -1.0D, 0.0D), 10.0D, 2, 0.08D, 0.1D);
            }
            if (k.age() >= 3) {
                double cinch = Shells.ease((k.age() - 2.0D) / 3.0D);
                NatureLooks.collar(k, 0, k.at(0.0D, 0.15D, 0.0D), 0.7D - 0.15D * cinch, Looks.strength(k, 4.0D, 3.0D), LEATHER.packed());
            }
            if (k.at(3)) {
                k.sound("minecraft:entity.donkey.chest", 0.5D, 1.2D);
            }
        });
        cues.cue("volley_ready", 14, (CueKit k) -> {
            int arrows = Math.max(1, Math.min(8, k.integer("arrows", 3)));
            if (k.at(0)) {
                k.sound("minecraft:item.crossbow.loading_middle", 0.4D, 1.3D);
            }
            if (k.during(0, 8) && k.every(2)) {
                for (int arrow = 0; arrow < arrows; arrow++) {
                    Vec3 spoke = CueKit.turn(new Vec3(0.55D, 0.0D, 0.0D), k.age() * 25.0D + arrow * 360.0D / arrows);
                    k.point(k.brush("fletch"), k.anchor().add(spoke), Vec3.ZERO);
                }
            }
            if (k.at(10)) {
                k.sound("minecraft:item.crossbow.loading_end", 0.4D, 1.4D);
            }
        });
        cues.cue("pedigree", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.8D);
            }
        });
        cues.cue("saddlebag_strap", 12, (CueKit k) -> {
            Vec3 across = CueKit.side(k.look());
            double cinch = Shells.ease((k.age() + 1.0D) / 5.0D);
            NatureLooks.collar(k, 0, k.at(0.0D, -0.3D, 0.0D), 0.75D - 0.2D * cinch, Looks.strength(k, 1.0D, 4.0D), LEATHER.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.saddle", 0.5D, 1.2D);
            }
            if (k.at(5)) {
                k.point(k.brush("xp_glint").tint(GOLD), k.anchor().add(across.multiply(0.4D)).add(0.0D, -0.3D, 0.0D), Vec3.ZERO);
                k.point(k.brush("xp_glint").tint(GOLD), k.anchor().add(across.multiply(-0.4D)).add(0.0D, -0.3D, 0.0D), Vec3.ZERO);
            }
        });
        cues.cue("stillness", 1, (CueKit k) -> {
        });
        cues.cue("tide_refuse", 10, (CueKit k) -> {
            if (k.at(0)) {
                k.scatter(k.brush("bubble_stream"), k.anchor(), 5, 0.2D, 0.08D);
                k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 1.0D);
            }
            if (k.at(4)) {
                k.scatter(k.brush("minecraft:bubble_pop"), k.anchor(), 4, 0.35D, 0.0D);
            }
        });
        cues.cue("tide_bond", 10, (CueKit k) -> {
            Looks.gather(k, 0, k.at(0.0D, -0.2D, 0.0D), 0.55D, 0.8D, 0x5CBEE6);
            if (k.at(0)) {
                k.sound("minecraft:entity.dolphin.play", 0.5D, 1.2D);
            }
        });
    }
}
