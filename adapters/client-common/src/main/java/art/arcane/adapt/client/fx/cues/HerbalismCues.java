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
    private static final Rgb MOON = Rgb.of(0xDDE6FF);
    private static final Rgb CRUST = Rgb.of(0xC08A4A);
    private static final Rgb LEAF = Rgb.of(0x78DC5A);
    private static final Rgb MOSS = Rgb.of(0x5A7A2A);
    private static final Rgb BARK = Rgb.of(0x8A6A44);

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
        cues.cue("rain_shield", 9, HerbalismCues::rainShield);
        cues.cue("night_snack", 10, HerbalismCues::nightSnack);
        cues.cue("moss_bloom", 14, HerbalismCues::mossBloom);
        cues.cue("moss_creep", 1, (CueKit k) -> {
        });
        cues.cue("flower_lure", 10, HerbalismCues::flowerLure);
        cues.cue("scarecrow", 14, HerbalismCues::scarecrow);
        cues.cue("blood_seep", 28, HerbalismTendrils::seep);
        cues.cue("cascade_wave", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:spore", "minecraft:composter"), k.anchor(), Vec3.UP, 38, 2, 0.03, 0.09);
            }
        });
        cues.cue("echo_swing", 10, HerbalismCues::echoSwing);
        cues.cue("fungus_build", 22, HerbalismCues::fungusBuild);
        cues.cue("glint", 1, HerbalismCues::glint);
        cues.cue("grow", 12, HerbalismCues::grow);
        cues.cue("harvest_sweep", 16, HerbalismCues::harvestSweep);
        cues.cue("hippo_meal", 1, HerbalismCues::hippoMeal);
        cues.cue("hand_baked", 4, HerbalismCues::crumbs);
        cues.cue("first_taste", 1, HerbalismCues::firstTaste);
        cues.cue("leaf_trail", 1, (CueKit k) -> {
        });
        cues.cue("leaf_tuft", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:happy_villager"), k.at(0, 0.1, 0), new Vec3(0.015, 0.03, 0));
            }
        });
        cues.cue("oven_puff", 12, HerbalismCues::ovenPuff);
        cues.cue("pollen_trail", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:wax_on"), k.at(0, 0.1, 0), new Vec3(0.02, -0.01, 0));
            }
        });
        cues.cue("replant", 6, HerbalismCues::replant);
        cues.cue("rift_harvest", 14, HerbalismCues::riftHarvest);
        cues.cue("rooted_landing", 10, HerbalismCues::rootedLanding);
        cues.cue("roots", 9, HerbalismCues::roots);
        cues.cue("shepherds_field", 1, HerbalismCues::shepherdsField);
        cues.cue("spore_cloud", 1, (CueKit k) -> {
        });
        cues.cue("spore_creep", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:crimson_spore"), k.at(0, 0.04, 0), new Vec3(0.02, 0.012, 0));
            }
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
        double open = Shells.ease((k.age() + 1.0D) / 5.0D);
        NatureLooks.bloom(k, 0, k.anchor(), 0.3D, 5, open, Looks.strength(k, 2.0D, 5.0D), LEAF.packed());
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

    /** An afterimage of the swing sweeps ahead of the player and shakes loose leaves. */
    private static void echoSwing(CueKit k) {
        Vec3 heading = k.heading();
        if (k.age() < 6) {
            double sweep = Math.toRadians(60.0D - 30.0D * k.age());
            NatureLooks.crescentWall(k, 0, k.at(0, -0.3D, 0), 0.9D, 0.0D, 0.25D, NatureLooks.angle(heading) + sweep,
                    Looks.strength(k, 1.0D, 4.0D), LEAF.packed());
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
        double strength = Looks.strength(k, 3.0D, 5.0D);
        if (k.age() < 16) {
            double height = 0.5D + 0.22D * k.age();
            Looks.swirl(k, 0, k.anchor(), 0.6D, height, k.age() * 0.05D, strength * 0.8D, Rgb.of(0xC8B48A).packed());
            if (k.every(4)) {
                k.sound("minecraft:block.fungus.place", 0.6D, 0.8D);
            }
        }
        if (k.age() >= 14) {
            double open = Shells.ease((k.age() - 13.0D) / 4.0D);
            NatureLooks.bloom(k, 2, k.at(0, 3.9D, 0), 1.0D, 6, 0.6D + 0.4D * open, strength, Rgb.of(0xA02030).packed());
        }
        if (k.at(16)) {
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
        double sweep = Math.PI * 2.0D * Shells.ease((k.age() + 1.0D) / 12.0D);
        NatureLooks.crescent(k, 0, k.at(0, -0.45D, 0), radius, Math.min(1.2D, radius * 0.35D), -sweep,
                Looks.strength(k, 2.0D, 4.0D), MOON.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 0.8D);
        }
        if (k.at(12)) {
            k.sound("minecraft:block.sweet_berry_bush.pick_berries", 0.6D, 1.0D);
        }
    }

    /** Iron Stomach only marks a golden meal. The ordinary eating animation already shows each bite. */
    private static void hippoMeal(CueKit k) {
        if (k.at(0) && (k.flag("golden") || k.id("glint", null) != null)) {
            k.point(k.brush("minecraft:wax_on"), k.at(0.27, 1.08, 0.22), new Vec3(0.015, 0.02, 0));
            k.sound("minecraft:block.amethyst_block.chime", 0.13, 1.62);
        }
    }

    /** A loose pair of crumbs falls from the heel of a homemade loaf. */
    private static void crumbs(CueKit k) {
        if (k.at(0) || k.at(3)) {
            Vec3 side = CueKit.side(k.heading()).multiply(k.at(0) ? 0.29 : 0.21);
            k.point(k.dust(CRUST, 0.39F), k.at(0, k.at(0) ? 1.16 : 1.04, 0).add(side).add(k.heading().multiply(0.33)),
                    new Vec3(0.007, -0.043, 0));
        }
    }

    /** A tiny leaf turns with the page the first time the food is tasted. */
    private static void firstTaste(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("adapt:leaf_fall").tint(LEAF), k.at(-0.3, 1.22, 0.18), new Vec3(-0.021, 0.012, 0));
            k.sound("minecraft:item.book.page_turn", 0.12, 1.76);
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
        if (k.age() < 10) {
            Looks.gather(k, 0, k.at(0, 0.2D, 0), 1.2D, 0.8D, LEAF.packed());
        }
        if (k.at(0)) {
            k.point(k.brush("adapt:pocket_rift"), k.at(0, 0.8D, 0), Vec3.ZERO);
            k.sound("minecraft:block.portal.ambient", 0.2D, 1.8D);
        }
        if (k.at(10)) {
            k.point(k.brush("adapt:tear_edge"), k.at(0, 0.8D, 0), Vec3.ZERO);
            k.sound("minecraft:block.ender_chest.close", 0.5D, 1.2D);
        }
    }

    /** Roots grip outward from the feet in one star along the ground. */
    private static void rootedLanding(CueKit k) {
        Rgb tint = k.color("tint", BARK);
        double reach = Shells.ease((k.age() + 1.0D) / 3.0D);
        NatureLooks.roots(k, 0, k.anchor(), 0.3D + 0.7D * reach, Looks.strength(k, 1.0D, 5.0D), tint.packed());
        if (!k.at(0)) {
            return;
        }
        Id dust = k.id("dust", null);
        if (dust != null) {
            k.scatter(k.brush(dust, Id.minecraft("poof")), k.at(0, 0.1D, 0), 4, 0.4D, 0.02D);
        }
        k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D);
    }

    /** Roots spring up low on the shield side as the hit is taken. */
    private static void roots(CueKit k) {
        Vec3 facing = k.heading();
        double rise = Shells.ease((k.age() + 1.0D) / 3.0D);
        NatureLooks.sprouts(k, 0, k.at(0, -0.05D, 0).add(facing.multiply(0.15D)), 0.55D, 0.45D * rise,
                Looks.strength(k, 1.0D, 4.0D), BARK.packed());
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
        if (k.age() < 8) {
            double close = Shells.ease((k.age() + 1.0D) / 8.0D);
            Looks.swirl(k, 0, k.at(0, 0.5D, 0), 0.5D - 0.35D * close, 0.7D * (1.0D - close) + 0.1D, k.age() * 0.08D,
                    Looks.strength(k, 1.0D, 3.0D), LEAF.packed());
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
        double close = Shells.ease((k.age() + 1.0D) / 6.0D);
        NatureLooks.leafBall(k, 0, k.at(0, 0.8D, 0), 0.7D - 0.4D * close, Looks.strength(k, 2.0D, 3.0D), LEAF.packed());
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
        if (k.at(0)) {
            k.point(k.brush("adapt:pollen"), k.anchor(), new Vec3(0.026D, 0.012D, -0.034D));
            k.sound("minecraft:entity.bee.loop_aggressive", 0.19D, 1.2D);
        } else if (k.at(4)) {
            StealthCues.smoke(k, k.anchor(), 1);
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
        double spread = Shells.ease((k.age() + 1.0D) / 10.0D);
        NatureLooks.creep(k, 0, k.at(0, -0.48D, 0), 0.3D + (radius - 0.3D) * spread, Looks.strength(k, 2.0D, 4.0D),
                Rgb.of(0xA02030).packed());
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
            for (int tuft = -1; tuft <= 1; tuft++) {
                k.cone(k.brush("adapt:spore"), k.anchor().add(side.multiply(1.5D * tuft)), Vec3.UP, 20.0D, 3, 0.03D, 0.06D);
            }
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
        Looks.wave(k, 0, k.at(0, -1.0D, 0), 0.2D, 0.9D, 0, 6, 4, 0xEAF4FF);
        if (k.at(8)) {
            k.scatter(k.dust(Rgb.of(0xF08A20), 1.0F), k.at(0, 0.8D, 0), 4, 0.2D, 0.02D);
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
        NatureLooks.creep(k, 0, k.at(0, -0.97D, 0), 0.2D + 0.6D * Shells.ease((k.age() + 1.0D) / 5.0D),
                Looks.strength(k, 1.0D, 4.0D), 0x8FC8F0);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:splash"), k.at(0, -0.9D, 0), 4, 0.4D, 0.04D);
            k.sound("minecraft:entity.player.splash", 0.4D, 1.4D);
        }
    }

    /** The night snack takes hold: heard, not drawn round the player. */
    private static void nightSnack(CueKit k) {
        if (k.at(0)) {
            StealthCues.smoke(k, k.at(0, -0.75D, 0), 1);
        }
    }

    /** Moss spreads out over the stone in a green creep ring. */
    private static void mossBloom(CueKit k) {
        double spread = Shells.ease((k.age() + 1.0D) / 10.0D);
        NatureLooks.creep(k, 0, k.at(0, 0.5D, 0), 0.3D + 3.0D * spread, Looks.strength(k, 2.0D, 4.0D), MOSS.packed());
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
        if (k.flag("repair")) {
            double rise = Shells.ease((k.age() + 1.0D) / 4.0D);
            NatureLooks.sprouts(k, 0, k.at(0, -0.1D, 0), 0.5D, 0.35D * rise, Looks.strength(k, 1.0D, 5.0D), LEAF.packed());
        }
        if (k.at(0)) {
            if (k.flag("repair")) {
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
