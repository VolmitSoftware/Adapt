package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing's smaller cues: brew finishes, coatings, splash hits, cloud pulses and launches. */
final class BrewingHitCues {
    private static final Rgb ACID = Rgb.of(0x8BE03A);
    private static final Rgb COAT = Rgb.of(0x6FA84B);
    private static final Rgb WITCH = Rgb.of(0x8A4FA0);
    private static final Rgb BLOOD = Rgb.of(0x8A0F1C);
    private static final Rgb SLIME = Rgb.of(0x7ACB5A);
    private static final Rgb MIST = Rgb.of(0xDDEBF5);

    private BrewingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("blindness_brew", 1, BrewingHitCues::blindnessBrew);
        cues.cue("decay_brew", 1, BrewingHitCues::decayBrew);
        cues.cue("distill_extend", 1, BrewingHitCues::distillExtend);
        cues.cue("acid_pit", 14, BrewingHitCues::acidPit);
        cues.cue("coat_pass", 6, BrewingHitCues::coatPass);
        cues.cue("coat_apply", 8, BrewingHitCues::coatApply);
        cues.cue("cut_mark_hit", 4, BrewingHitCues::cutMarkHit);
        cues.cue("cloud_dose", 12, BrewingHitCues::cloudDose);
        cues.cue("mist_bounce", 9, BrewingHitCues::mistBounce);
        cues.cue("updraft_launch", 9, BrewingHitCues::updraftLaunch);
        cues.cue("oil_sheen", 8, BrewingHitCues::oilSheen);
    }

    /** A finished blindness brew: heard, not drawn, since brew completions stack on one stand. */
    private static void blindnessBrew(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.7D, 0.6D);
            k.sound("minecraft:entity.elder_guardian.curse", 0.2D, 1.8D);
        }
    }

    /** A finished decay brew, heard only. */
    private static void decayBrew(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.wither.shoot", 0.3D, 1.4D);
            k.sound("minecraft:block.brewing_stand.brew", 0.6D, 0.5D);
        }
    }

    /** Master Distiller lengthened the brew, heard only. */
    private static void distillExtend(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.2D);
        }
    }

    /** Acid eats the stone: it hisses, pits in chips, and green drips run down the faces before it gives. */
    private static void acidPit(CueKit k) {
        CueKit.Brush stone = k.block(k.id("block", Id.minecraft("stone")));
        if (k.during(0, 10) && k.every(2)) {
            for (int face = 0; face < 4; face++) {
                Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 90.0D * face + 20.0D * k.age());
                Vec3 along = CueKit.side(out).multiply(k.gauss(0.25D));
                k.point(k.brush("adapt:brewing/drip", "minecraft:item_slime").tint(ACID),
                        k.anchor().add(out.multiply(0.52D)).add(along).add(0.0D, 0.45D - 0.08D * k.age(), 0.0D), new Vec3(0.0D, -0.03D, 0.0D));
            }
        }
        if (k.at(3) || k.at(7)) {
            k.scatter(stone, k.anchor(), k.count(5), 0.5D, 0.05D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.3D, 1.6D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.5D, 1.4D);
        }
    }

    /** The coat flicks off the shield in a short arc and splashes over the attacker. */
    private static void coatPass(CueKit k) {
        Vec3 to = k.anchor();
        Vec3 from = k.vector("from", to.add(1.0D, 0.0D, 0.0D));
        Vec3 path = to.subtract(from);
        CueKit.Brush drop = k.brush("adapt:brewing/drip", "minecraft:witch").tint(COAT);
        if (k.during(0, 4)) {
            double t = (k.age() + 1) / 4.0D;
            k.point(drop, from.add(path.multiply(t)).add(0.0D, Math.sin(Math.PI * t) * 0.5D, 0.0D), Vec3.ZERO);
        }
        if (k.at(4)) {
            k.cone(drop, to, Vec3.UP, 80.0D, k.count(8), 0.05D, 0.12D);
            k.sound("minecraft:entity.generic.splash", 0.3D, 1.6D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.4D, 1.4D);
        }
    }

    /** The coat goes on the shield held in front of the eyes, so it is heard rather than drawn. */
    private static void coatApply(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.6D, 1.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.honey_block.slide", 0.4D, 1.2D);
        }
    }

    /** The marked wound opens: blood thrown out the far side of the hit. */
    private static void cutMarkHit(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:blood_drop", "minecraft:damage_indicator").tint(BLOOD), k.anchor(), k.heading().add(0.0D, 0.3D, 0.0D), 30.0D,
                    k.count(4 + 2 * k.integer("left", 0)), 0.12D, 0.25D);
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.4D, 1.4D);
        }
    }

    /** One dose: a ground ring at the cloud's edge, denser the more doses are left. */
    private static void cloudDose(CueKit k) {
        double radius = k.number("radius", 3.0D);
        double weight = Math.min(1.0D, 0.4D + 0.1D * k.integer("left", 3));
        GearMeshes.shock(k, 0, GearMeshes.RIPPLE, WITCH.packed(), k.anchor(), radius * 0.8D, radius, 0, 12);
        GearMeshes.crown(k, 1, GearMeshes.SPLASH, WITCH.packed() | 0x303030, k.anchor(), radius * 0.95D, radius, 0.3D + 0.4D * weight, 0, 10);
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.4D, 1.2D);
        }
    }

    /** The cloud's top dimples under the feet, then springs back and throws slime-green drops up with the bounce. */
    private static void mistBounce(CueKit k) {
        double lift = Math.max(0.3D, k.number("lift", 0.8D));
        GearMeshes.shock(k, 0, GearMeshes.RIPPLE, SLIME.packed(), k.at(0, 0.02D, 0), 0.8D, 0.25D, 0, 4);
        GearMeshes.crown(k, 1, GearMeshes.SPLASH, SLIME.packed() | 0x303030, k.anchor(), 0.25D, 0.7D, 0.4D * lift, 3, 6);
        if (k.at(3)) {
            k.cone(k.brush("adapt:brewing/drip", "minecraft:item_slime").tint(SLIME), k.at(0, 0.05D, 0), Vec3.UP, 40.0D, k.count(5), 0.15D, 0.25D * lift);
            k.sound("minecraft:entity.slime.jump", 0.5D, 1.4D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.slime_block.fall", 0.5D, 1.2D);
        }
    }

    /** An updraft ring kicks off the ground under the jump, wider the higher the launch. */
    private static void updraftLaunch(CueKit k) {
        double lift = Math.max(0.5D, k.number("lift", 1.0D));
        double share = GearMeshes.window(k, 0, 9);
        if (share >= 0.0D) {
            GearMeshes.swirl(k, 0, GearMeshes.SWIRL, MIST.packed(), k.at(0, 0.05D + 0.6D * share, 0), Vec3.UP, 0.4D + 0.6D * lift * share, 0.4D,
                    share * 3.0D, GearMeshes.flare(share));
            GearMeshes.shock(k, 1, GearMeshes.SHOCK, MIST.packed(), k.anchor(), 0.3D, 0.6D + 0.5D * lift, 0, 9);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.upwards_inside", 0.5D, 1.6D);
        }
    }

    /** The oil runs down the held blade, right under the camera, so it is heard rather than drawn. */
    private static void oilSheen(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.honey_bottle.drink", 0.4D, 1.6D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.grindstone.use", 0.3D, 1.8D);
        }
    }
}
