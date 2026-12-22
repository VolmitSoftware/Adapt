package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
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
    private static final Rgb LEAF = Rgb.of(0x78DC5A);
    private static final Rgb MOSS = Rgb.of(0x5A7A2A);
    private static final Rgb BARK = Rgb.of(0x8A6A44);

    private HerbalismCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("swarm_veil", 10, HerbalismCues::swarmVeil);
        cues.cue("sting", 2, HerbalismCues::sting);
        cues.cue("blood_absorb", 10, HerbalismCues::bloodAbsorb);
        cues.cue("rain_shield", 9, HerbalismCues::rainShield);
        cues.cue("night_snack", 10, HerbalismCues::nightSnack);
        cues.cue("moss_bloom", 14, HerbalismCues::mossBloom);
        cues.cue("flower_lure", 10, HerbalismCues::flowerLure);
        cues.cue("scarecrow", 14, HerbalismCues::scarecrow);
        cues.cue("cascade_wave", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.cone(k.brush("adapt:spore", "minecraft:composter"), k.anchor(), Vec3.UP, 38, 2, 0.03, 0.09);
            }
        });
        cues.timed("echo_swing", 18, HerbalismCues::echoSwing);
        cues.cue("glint", 1, HerbalismCues::glint);
        cues.cue("grow", 12, HerbalismCues::grow);
        cues.cue("harvest_sweep", 16, HerbalismCues::harvestSweep);
        cues.cue("hippo_meal", 1, HerbalismCues::hippoMeal);
        cues.cue("first_taste", 1, HerbalismCues::firstTaste);
        cues.cue("leaf_tuft", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:happy_villager"), k.at(0, 0.1, 0), new Vec3(0.015, 0.03, 0));
            }
        });
        cues.cue("pollen_trail", 1, (CueKit k) -> {
            if (k.at(0)) {
                k.point(k.brush("minecraft:wax_on"), k.at(0, 0.1, 0), new Vec3(0.02, -0.01, 0));
            }
        });
        cues.cue("replant", 6, HerbalismCues::replant);
        cues.cue("rift_harvest", 14, HerbalismCues::riftHarvest);
        cues.cue("rooted_landing", 10, HerbalismCues::rootedLanding);
        cues.cue("shepherds_field", 1, HerbalismCues::shepherdsField);
        cues.cue("spore_creep", 1, HerbalismCues::sporeCreep);
        cues.cue("sprout_puff", 1, (CueKit k) -> {
        });
        HerbalismHitCues.register(cues);
        HerbalismPairCues.register(cues);
        HerbalismPairCuesB.register(cues);
        HerbalismPairCuesC.register(cues);
        HerbalismPairCuesD.register(cues);
        HerbalismPairCuesE.register(cues);
        HerbalismPairCuesF.register(cues);
        HerbalismCraftingCues.register(cues);
        HerbalismEnchantingCues.register(cues);
        HerbalismBrewingCues.register(cues);
        HerbalismDiscoveryCues.register(cues);
        HerbalismChronosCues.register(cues);
        HerbalismExcavationCues.register(cues);
        HerbalismNetherCues.register(cues);
        HerbalismGolemancyCues.register(cues);
        HerbalismHunterCues.register(cues);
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

    /**
     * The echo reaches a crop down the row: a faint brass afterimage of the player stands beside the row and a time-arc
     * sweeps from it across the crop, its edge reaching the crop on the harvest tick; then sand falls and leaves fly.
     */
    private static void echoSwing(CueKit k) {
        int harvest = Math.max(1, k.integer("harvest", Math.max(1, k.lifetime() - 8)));
        Vec3 row = k.heading();
        Vec3 side = CueKit.side(row);
        Vec3 crop = k.at(0, -0.3D, 0);
        Vec3 feet = k.at(0, -0.8D, 0).subtract(row.multiply(0.6D)).add(side.multiply(0.8D));
        int start = Math.max(0, harvest - 6);
        if (k.at(start)) {
            ChronosArt.ghost(k, feet, 1.8D, row.multiply(0.02D), 0.35D * k.nearCamera(feet.add(0.0D, 1.0D, 0.0D)));
            Vec3 centre = feet.add(0.0D, 0.5D, 0.0D);
            ChronosArt.sweep(k, ChronosArt.BLADE_BAND, centre, 1.0D, 0.25D, echoStart(centre, crop), 90.0D,
                    Math.toRadians(90.0D) / Math.max(1, harvest - start));
            k.sound("minecraft:block.sand.fall", 0.35D, 1.5D);
        }
        if (k.during(harvest, harvest + 3)) {
            ChronosArt.sandFall(k, crop, 1, 0.1D);
        }
        if (k.at(harvest)) {
            k.cone(k.brush("adapt:leaf_fall"), k.anchor(), row.add(0, 0.4D, 0), 40.0D, 4, 0.05D, 0.1D);
        }
    }

    /**
     * Start angle, in degrees, of a 90 degree {@link ChronosArt#sweep} round {@code centre} whose leading edge turns a
     * quarter round onto {@code crop}: the sweep's span runs from its start toward larger world angles and turns on.
     */
    static double echoStart(Vec3 centre, Vec3 crop) {
        return Math.toDegrees(Math.atan2(crop.z() - centre.z(), crop.x() - centre.x())) - 180.0D;
    }

    /** A spreading surface sheds one speck of what it turns into, on its edge nearest the player. */
    private static void sporeCreep(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Id surface = k.id("surface", null);
        String path = surface == null ? "" : surface.path();
        CueKit.Brush speck = switch (path) {
            case "mycelium" -> k.brush("minecraft:mycelium");
            case "moss_block" -> k.brush("adapt:spore").tint(MOSS);
            case "podzol" -> k.dust(SkillMaterial.HERBALISM_ROOT, 0.8F);
            default -> k.brush("minecraft:white_ash");
        };
        Vec3 toward = CueKit.flat(k.vector("from", k.anchor()).subtract(k.anchor()));
        double reach = Math.max(Math.abs(toward.x()), Math.abs(toward.z()));
        Vec3 edge = reach < 1.0E-6D ? Vec3.ZERO : toward.multiply(0.45D / reach);
        k.point(speck, k.anchor().add(edge).add(0.0D, 0.04D, 0.0D), new Vec3(0.0D, 0.012D, 0.0D));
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

    /** A tiny leaf turns with the page the first time the food is tasted. */
    private static void firstTaste(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("adapt:leaf_fall").tint(LEAF), k.at(-0.3, 1.22, 0.18), new Vec3(-0.021, 0.012, 0));
            k.sound("minecraft:item.book.page_turn", 0.12, 1.76);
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

    /** Pets fed from the harvest: the flown meals show it, so only a bleat. */
    private static void shepherdsField(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.sheep.ambient", 0.4D, 1.2D);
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

    /** The reservoir pays for the hit: heard, not drawn round the player's own chest. */
    private static void bloodAbsorb(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.honey_bottle.drink", 0.3D, 0.7D);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.generic.drink", 0.4D, 0.8D);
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
