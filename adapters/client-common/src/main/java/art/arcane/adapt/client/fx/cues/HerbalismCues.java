package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Herbalism's coded cues: growth that springs up, leaves that tumble, seeps and spores that creep. Per-crop, per-block
 * and per-step procs that fire in bulk while farming draw nothing; the changed blocks and fly-in items say it already.
 */
public final class HerbalismCues {
    private static final Rgb BLOOD = Rgb.of(0x7A0E14);
    private static final Rgb DARK_BLOOD = Rgb.of(0x5C0A10);
    private static final Rgb MOON = Rgb.of(0xDDE6FF);
    private static final Rgb CRUST = Rgb.of(0xC08A4A);
    private static final Rgb LEAF = Rgb.of(0x78DC5A);
    private static final Rgb MOSS = Rgb.of(0x5A7A2A);

    private HerbalismCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("compost_fill", 10, HerbalismCues::compostFill);
        cues.cue("bale", 10, HerbalismCues::bale);
        cues.cue("swarm_veil", 10, HerbalismCues::swarmVeil);
        cues.cue("sting", 2, HerbalismCues::sting);
        cues.cue("nylium_bloom", 14, HerbalismCues::nyliumBloom);
        cues.cue("spore_wall", 10, HerbalismCues::sporeWall);
        cues.cue("blood_absorb", 10, HerbalismCues::bloodAbsorb);
        cues.cue("pumpkin_wake", 12, HerbalismCues::pumpkinWake);
        cues.cue("forager_rush", 10, HerbalismCues::foragerRush);
        cues.cue("rain_shield", 4, HerbalismCues::rainShield);
        cues.cue("night_snack", 10, HerbalismCues::nightSnack);
        cues.cue("moss_bloom", 14, HerbalismCues::mossBloom);
        cues.cue("moss_creep", 1, (CueKit k) -> {
        });
        cues.cue("flower_lure", 10, HerbalismCues::flowerLure);
        cues.cue("scarecrow", 14, HerbalismCues::scarecrow);
        cues.cue("blood_seep", 28, HerbalismCues::bloodSeep);
        cues.cue("cascade_wave", 1, (CueKit k) -> {
        });
        cues.cue("echo_swing", 10, HerbalismCues::echoSwing);
        cues.cue("fungus_build", 18, HerbalismCues::fungusBuild);
        cues.cue("glint", 1, HerbalismCues::glint);
        cues.cue("grow", 4, HerbalismCues::grow);
        cues.cue("harvest_sweep", 14, HerbalismCues::harvestSweep);
        cues.cue("hippo_meal", 8, HerbalismCues::hippoMeal);
        cues.cue("leaf_trail", 1, (CueKit k) -> {
        });
        cues.cue("leaf_tuft", 1, (CueKit k) -> {
        });
        cues.cue("oven_puff", 12, HerbalismCues::ovenPuff);
        cues.cue("pollen_trail", 1, (CueKit k) -> {
        });
        cues.cue("replant", 6, HerbalismCues::replant);
        cues.cue("rift_harvest", 14, HerbalismCues::riftHarvest);
        cues.cue("rooted_landing", 4, HerbalismCues::rootedLanding);
        cues.cue("roots", 4, HerbalismCues::roots);
        cues.cue("shepherds_field", 1, HerbalismCues::shepherdsField);
        cues.cue("spore_cloud", 1, (CueKit k) -> {
        });
        cues.cue("spore_creep", 1, (CueKit k) -> {
        });
        cues.cue("sprout_puff", 1, (CueKit k) -> {
        });
        cues.cue("xp_fold", 1, HerbalismCues::xpFold);
        HerbalismHitCues.register(cues);
    }

    /** A crop the aura finished pops a small sprout ring and a chime; the per-tick growth itself draws nothing. */
    private static void grow(CueKit k) {
        if (!k.flag("mature")) {
            return;
        }
        if (k.during(0, 1)) {
            k.ring(k.brush("adapt:sprout"), k.anchor(), 0.2D + 0.2D * k.age(), 6, 0.03D, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.crop.plant", 0.35D, 1.2D);
            k.sound("minecraft:block.note_block.chime", 0.3D, 1.6D);
        }
    }

    /** A replant harvest lets off a few leaves in the crop's colour. */
    private static void replant(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.brush("adapt:leaf_fall").tint(cropTint(k.id("crop", null))), k.anchor(), 4, 0.25D, 0.03D);
        }
    }

    private static Rgb cropTint(Id crop) {
        if (crop == null) {
            return LEAF;
        }
        return switch (crop.path()) {
            case "wheat" -> Rgb.of(0xD8B64A);
            case "carrots" -> Rgb.of(0xE58A2A);
            case "potatoes" -> Rgb.of(0xC9A66B);
            case "beetroots" -> Rgb.of(0xA8323E);
            case "nether_wart" -> Rgb.of(0x8E1F2A);
            default -> LEAF;
        };
    }

    /** Blood beads into the soil and seeps outward in a few darkening rings. */
    private static void bloodSeep(CueKit k) {
        double reach = Math.max(1.0D, k.number("radius", 3.0D));
        if (k.at(0)) {
            k.scatter(k.brush("adapt:blood_drop"), k.at(0, 0.4D, 0), 4, 0.1D, 0.02D);
            k.sound("minecraft:block.honey_block.place", 0.5D, 0.6D);
        }
        if (k.during(3, 27) && (k.age() - 3) % 6 == 0) {
            double t = (k.age() - 3) / 24.0D;
            double radius = 0.3D + (reach - 0.3D) * t;
            k.ring(k.dust(t < 0.5D ? BLOOD : DARK_BLOOD, 1.2F), k.at(0, 0.02D, 0), radius, Math.min(12, 6 + (int) (radius * 3)), 0.0D, 0.0D);
        }
        if (k.at(14)) {
            k.sound("minecraft:block.mud.step", 0.4D, 0.6D);
        }
    }

    /** An afterimage of the swing sweeps ahead of the player and shakes loose leaves. */
    private static void echoSwing(CueKit k) {
        Vec3 heading = k.heading();
        if (k.during(0, 3)) {
            k.arc(k.brush("adapt:afterimage"), k.anchor(), CueKit.turn(heading, -60.0D + 40.0D * k.age()), 0.8D, 40.0D, 4, 0.03D, 0.0D);
        }
        if (k.at(3)) {
            k.cone(k.brush("adapt:leaf_fall"), k.anchor(), heading.add(0, 0.4D, 0), 40.0D, 4, 0.05D, 0.1D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.8D);
        }
    }

    /** Spores climb the fungus as it builds, then cap off in a ring. */
    private static void fungusBuild(CueKit k) {
        if (k.age() < 16 && k.every(4)) {
            double height = 0.5D + 0.25D * k.age();
            k.spiral(k.brush("adapt:spore"), k.anchor(), Vec3.UP, 0.6D, height, 1.5D, 6, k.age() * 20.0D, 0.02D, 0.0D);
            k.sound("minecraft:block.fungus.place", 0.6D, 0.8D);
        }
        if (k.at(16)) {
            k.ring(k.brush("adapt:spore"), k.at(0, 4.0D, 0), 1.0D, 8, 0.05D, -0.02D);
            k.sound("minecraft:block.nylium.place", 0.6D, 0.6D);
        }
    }

    /** A lucky bonus is a sound only; the extra drop is there to see. */
    private static void glint(CueKit k) {
        Id sound = k.id("sound", null);
        if (sound != null && k.at(0)) {
            k.sound(sound, k.anchor(), 0.6D, 1.4D);
        }
    }

    /** A moonlit crescent sweeps once round the field. */
    private static void harvestSweep(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 2.5D));
        if (k.age() < 12 && k.every(2)) {
            Vec3 facing = CueKit.turn(new Vec3(1, 0, 0), 30.0D * k.age());
            k.arc(k.dust(MOON, 1.0F), k.at(0, 0.6D, 0), facing, radius, 40.0D, Math.min(10, 5 + (int) radius), 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.8D);
        }
        if (k.at(12)) {
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.6D, 1.0D);
        }
    }

    /** Herbalist's Hippo: a ring settles round the eater's feet in the meal colour; big meals chime. */
    private static void hippoMeal(CueKit k) {
        double radius = Math.max(0.6D, k.number("radius", 1.2D));
        Rgb color = k.color("ring", LEAF);
        if (k.at(0)) {
            k.sound("minecraft:block.pointed_dripstone.land", 1.0D, 0.25D);
            k.sound("minecraft:block.note_block.chime", 0.4D, 1.4D);
            if (k.id("glint", null) != null) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
        }
        if (k.at(2)) {
            k.ring(k.dust(color, 1.0F), k.at(0, 0.1D, 0), radius * 0.6D, 12, 0.0D, 0.0D);
        }
    }

    /** A flame lick, a crust-brown puff rising, then oven smoke. */
    private static void ovenPuff(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("minecraft:flame"), k.anchor(), Vec3.UP, 25.0D, 4, 0.02D, 0.05D);
            k.sound("minecraft:block.furnace.fire_crackle", 0.6D, 1.2D);
        }
        if (k.during(1, 4)) {
            k.scatter(k.dust(CRUST, 1.2F), k.at(0, 0.15D * k.age(), 0), 2, 0.1D, 0.01D);
        }
        if (k.at(5)) {
            k.cone(k.brush("adapt:smoke_volume"), k.at(0, 0.6D, 0), Vec3.UP, 20.0D, 2, 0.02D, 0.04D);
            k.sound("minecraft:block.smoker.smoke", 0.5D, 1.0D);
        }
    }

    /** Produce spirals into a rift that pinches shut behind it. */
    private static void riftHarvest(CueKit k) {
        if (k.age() < 8 && k.every(2)) {
            k.spiral(k.brush("adapt:sprout"), k.at(0, 0.6D, 0), Vec3.UP, 1.2D - 0.12D * k.age(), 0.01D, 0.0D, 3, k.age() * 36.0D, 0.0D, -0.05D);
        }
        if (k.at(0)) {
            k.disc(k.brush("adapt:pocket_rift"), k.at(0, 0.8D, 0), k.heading(), 0.4D, 8, 0.0D, 0.0D);
            k.sound("minecraft:block.portal.ambient", 0.2D, 1.8D);
        }
        if (k.at(10)) {
            k.disc(k.brush("adapt:tear_edge"), k.at(0, 0.8D, 0), k.heading(), 0.3D, 8, -0.03D, 0.0D);
            k.sound("minecraft:block.ender_chest.close", 0.5D, 1.2D);
        }
    }

    /** Roots grip outward from the feet in one star along the ground. */
    private static void rootedLanding(CueKit k) {
        Rgb tint = k.color("tint", null);
        if (!k.at(0)) {
            return;
        }
        CueKit.Brush bark = tint == null ? k.brush("adapt:bark") : k.brush("adapt:bark").tint(tint);
        for (int spoke = 0; spoke < 6; spoke++) {
            Vec3 out = CueKit.turn(new Vec3(0.6D, 0, 0), 60.0D * spoke);
            k.point(bark, k.at(out.x(), 0.05D, out.z()), Vec3.ZERO);
        }
        Id dust = k.id("dust", null);
        if (dust != null) {
            k.ring(k.brush(dust, Id.minecraft("poof")), k.at(0, 0.05D, 0), 0.5D, 8, 0.03D, 0.0D);
        }
        k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D);
    }

    /** Roots spring up low on the shield side as the hit is taken. */
    private static void roots(CueKit k) {
        Vec3 facing = k.heading();
        if (k.age() < 3) {
            k.arc(k.brush("adapt:bark"), k.at(0, 0.2D * k.age(), 0).add(facing.multiply(0.5D)), facing, 0.5D, 120.0D, 5, 0.0D, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.hanging_roots.break", 0.6D, 0.8D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.5D, 1.0D);
        }
    }

    /** Pets fed from the harvest: the flown meals show it, so only a bleat. */
    private static void shepherdsField(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.sheep.ambient", 0.4D, 1.2D);
        }
    }

    /** Lore charged into the book: the bottle fly-in shows it, so only the pickup chime. */
    private static void xpFold(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, 1.2D);
        }
    }

    /** Material drops into the composter mouth in its own accent. */
    private static void compostFill(CueKit k) {
        Id accent = k.id("accent", Id.adapt("sprout"));
        if (k.age() < 5) {
            k.spiral(k.brush(accent, Id.minecraft("composter")), k.at(0, 1.2D - 0.1D * k.age(), 0), Vec3.UP, 0.5D - 0.08D * k.age(), 0.01D, 0.0D, 2, k.age() * 60.0D, -0.04D, -0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.composter.fill", 0.6D, 1.1D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.composter.fill_success", 0.5D, 1.2D);
        }
    }

    /** Leaves close together into one bale that drops into the bin. */
    private static void bale(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:leaf_fall"), k.at(0, 0.8D, 0), 0.7D, 9, -0.08D, false);
        }
        if (k.at(6)) {
            k.scatter(k.brush("adapt:sawdust"), k.at(0, 0.8D, 0), 4, 0.15D, 0.03D);
            k.sound("minecraft:block.grass.place", 0.7D, 0.7D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.composter.fill_success", 0.6D, 1.0D);
        }
    }

    /** A bee haze rings the blinded mob's head. */
    private static void swarmVeil(CueKit k) {
        if (k.age() < 9 && k.every(3)) {
            k.ring(k.brush("adapt:pollen"), k.anchor(), 0.45D, 4, 0.0D, 0.01D);
            k.scatter(k.brush("adapt:shade"), k.anchor(), 1, 0.2D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.bee.loop_aggressive", 0.4D, 1.2D);
        }
    }

    /** A pinch of pollen puffs off the stung wound. */
    private static void sting(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:pollen"), k.anchor(), k.heading().multiply(-1.0D), 50.0D, 3, 0.03D, 0.08D);
            k.sound("minecraft:entity.bee.sting", 0.5D, 1.2D);
        }
    }

    /** Crimson spores run out over the ground ring by ring as the nylium spreads. */
    private static void nyliumBloom(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        if (k.age() < 12 && k.every(3)) {
            double r = 0.3D + radius * k.age() / 11.0D;
            k.ring(k.brush("adapt:spore").tint(Rgb.of(0xA02030)), k.at(0, -0.4D, 0), r, Math.min(12, 6 + (int) (r * 2)), 0.0D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.fungus.place", 0.6D, 0.7D);
        }
        if (k.at(10)) {
            k.sound("minecraft:block.nylium.place", 0.5D, 0.8D);
        }
    }

    /** One line of spores lifts off the wall's base as its caps swell. */
    private static void sporeWall(CueKit k) {
        if (k.at(0)) {
            Vec3 side = CueKit.side(k.heading());
            k.line(k.brush("adapt:spore"), k.anchor().add(side.multiply(-1.5D)), k.anchor().add(side.multiply(1.5D)), 8, new Vec3(0, 0.05D, 0));
            k.sound("minecraft:block.fungus.place", 0.7D, 0.6D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.shroomlight.place", 0.5D, 0.8D);
        }
    }

    /** The reservoir pays for the hit: heard, not drawn round the player's own chest. */
    private static void bloodAbsorb(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.honey_bottle.drink", 0.3D, 0.7D);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.generic.drink", 0.4D, 0.8D);
        }
    }

    /** The stacked golem's pumpkin head lights warm. */
    private static void pumpkinWake(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("minecraft:snowflake"), k.at(0, -1.0D, 0), 0.6D, 6, 0.04D, 0.08D);
        }
        if (k.at(8)) {
            k.sphere(k.dust(Rgb.of(0xF08A20), 1.2F), k.at(0, 0.8D, 0), 0.3D, 8, 0.03D, false);
            k.sound("minecraft:block.carved_pumpkin.place", 0.7D, 1.0D);
            k.sound("minecraft:entity.snow_golem.ambient", 0.6D, 1.2D);
        }
    }

    /** The forager's rush kicks in: heard, not drawn round the player. */
    private static void foragerRush(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.azalea_leaves.break", 0.6D, 1.2D);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.4D, 1.6D);
        }
    }

    /** Rain takes the hit: a splash ring at the feet. */
    private static void rainShield(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("minecraft:splash"), k.at(0, -0.95D, 0), 0.7D, 8, 0.03D, 0.04D);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.4D);
        }
    }

    /** The night snack takes hold: heard, not drawn round the player. */
    private static void nightSnack(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.5D, 0.8D);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.illusioner.mirror_move", 0.4D, 1.4D);
        }
    }

    /** Moss spreads out over the stone in a green creep ring. */
    private static void mossBloom(CueKit k) {
        if (k.age() < 12 && k.every(3)) {
            double r = 0.3D + 0.3D * k.age();
            k.ring(k.brush("adapt:sprout").tint(MOSS), k.at(0, 0.5D, 0), r, Math.min(12, 6 + (int) (r * 2)), 0.0D, 0.02D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.moss.place", 0.7D, 0.9D);
        }
    }

    /** A heart rises off the lured mob. */
    private static void flowerLure(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("minecraft:heart"), k.at(0, 0.3D, 0), new Vec3(0, 0.05D, 0));
            k.sound("minecraft:entity.bee.pollinate", 0.6D, 1.2D);
        }
    }

    /** Straw settles round the post; a repair knits it with a sprout ring instead. */
    private static void scarecrow(CueKit k) {
        if (k.at(0)) {
            if (k.flag("repair")) {
                k.ring(k.brush("adapt:sprout"), k.at(0, 0.4D, 0), 0.5D, 8, 0.0D, 0.05D);
                k.sound("minecraft:block.grass.place", 0.8D, 1.2D);
            } else {
                k.cone(k.brush("adapt:sawdust").tint(Rgb.of(0xD8C06A)), k.at(0, 1.6D, 0), Vec3.UP, 70.0D, 12, 0.04D, 0.1D);
                k.sound("minecraft:block.grass.place", 0.8D, 0.8D);
            }
        }
        if (k.at(6) && !k.flag("repair")) {
            k.sound("minecraft:entity.parrot.imitate.phantom", 0.2D, 0.6D);
        }
    }
}
