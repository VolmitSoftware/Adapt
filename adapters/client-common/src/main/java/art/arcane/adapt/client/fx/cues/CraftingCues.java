package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Crafting's coded cues. */
public final class CraftingCues {
    private static final Rgb BRASS = Rgb.of(0xBF8358);
    private static final Rgb WOOD = Rgb.of(0xC59652);
    private static final Rgb GLYPH = Rgb.of(0xB58CFF);
    private static final Rgb GOLD = Rgb.of(0xE8C35A);
    private static final Rgb STONE = Rgb.of(0x9A9A9A);
    private static final Rgb BONE = Rgb.of(0xE6E0C8);
    private static final Rgb LEATHER = Rgb.of(0x8B5A2B);
    private static final double DRIFT = 0.9D;
    private static final double RIBBON = 0.6D;
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final String[] SKULL_VOICES = {"minecraft:block.note_block.imitate.skeleton",
            "minecraft:block.note_block.imitate.wither_skeleton", "minecraft:block.note_block.imitate.zombie",
            "minecraft:block.note_block.imitate.creeper", "minecraft:block.note_block.imitate.ender_dragon"};

    private CraftingCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("deconstruct", 14, CraftingCues::deconstruct);
        cues.cue("xp_motes", 12, CraftingCues::xpMotes);
        cues.cue("bulk_sparks", 16, CraftingCues::bulkSparks);
        cues.cue("tinker_glyphs", 12, CraftingCues::tinkerGlyphs);
        cues.cue("provisioner_crumbs", 10, CraftingCues::provisionerCrumbs);
        cues.cue("reforge", 16, CraftingCues::reforge);
        cues.cue("compact", 14, CraftingCues::compact);
        cues.cue("station", 10, CraftingCues::station);
        cues.cue("leather_smoulder", 14, CraftingCues::leatherSmoulder);
        cues.cue("skull_forge", 8, CraftingCues::skullForge);
        cues.cue("reconstruct", 10, CraftingCues::reconstruct);
        cues.cue("thrifty_pop", 8, CraftingCues::thriftyPop);
        cues.cue("masterwork_roll", 12, CraftingCues::masterworkRoll);
        cues.cue("prefab_crate", 24, CraftingCues::prefabCrate);
        cues.cue("air_rations", 12, CraftingCues::airRations);
        cues.cue("chisel", 8, CraftingCues::chisel);
        cues.cue("treat_eat", 12, CraftingCues::treatEat);
        cues.cue("deep_masterwork", 8, CraftingCues::deepMasterwork);
        cues.cue("field_smelter", 16, CraftingCues::fieldSmelter);
        cues.cue("grid_smelter", 12, CraftingCues::gridSmelter);
        cues.cue("gust_burst", 12, CraftingCues::gustBurst);
        cues.cue("homegrown", 12, CraftingCues::homegrown);
        cues.cue("hunters_rations", 12, CraftingCues::huntersRations);
        cues.cue("net_maker", 14, CraftingCues::netMaker);
        cues.cue("ossuary_mend", 10, CraftingCues::ossuaryMend);
        cues.cue("pocket_whetstone", 14, CraftingCues::pocketWhetstone);
        cues.cue("rift_artisan", 12, CraftingCues::riftArtisan);
        cues.cue("tipping_batch", 14, CraftingCues::tippingBatch);
        cues.cue("bladesmith", 12, CraftingCues::bladesmith);
        cues.cue("rewrap", 8, CraftingCues::rewrap);
        CraftingHitCues.register(cues);
        CraftingMutationCues.register(cues);
        CraftingBrewCues.register(cues);
        CraftingChronosCues.register(cues);
        CraftingDiscoveryCues.register(cues);
        CraftingEnchantingCues.register(cues);
        CraftingExcavationCues.register(cues);
        CraftingGolemancyCues.register(cues);
        CraftingStealthCues.register(cues);
    }

    /** The shears close, the item cracks and its parts hop out; failed shakes it whole. */
    private static void deconstruct(CueKit k) {
        if (k.flag("failed")) {
            deconstructFailed(k);
            return;
        }
        Rgb tint = STONE;
        Vec3 core = k.at(0.0D, 0.25D, 0.0D);
        Vec3 side = CueKit.side(k.heading());
        if (k.age() <= 5) {
            double open = 0.24D - 0.18D * Shells.ease((k.age() + 1.0D) / 3.0D);
            Vec3 rise = new Vec3(0.0D, 0.2D, 0.0D);
            double strength = Shells.ease((6.0D - k.age()) / 3.0D);
            Looks.tether(k, 0, core.add(side.multiply(open)).add(rise), core.subtract(side.multiply(open)).subtract(rise), 0.025D, strength,
                    0xDCE0E6);
            Looks.tether(k, 1, core.subtract(side.multiply(open)).add(rise), core.add(side.multiply(open)).subtract(rise), 0.025D, strength,
                    0xDCE0E6);
        }
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("entity.sheep.shear")), k.anchor(), 1.0D, 1.0D);
        }
        if (k.at(2)) {
            CueKit.Brush part = k.brush("adapt:crafting/part", "minecraft:crit").tint(tint);
            k.cone(part, core, Vec3.UP, 50.0D, 8, 0.12D, 0.24D);
            k.cone(k.brush("adapt:steel_spark"), core, Vec3.UP, 80.0D, 4, 0.04D, 0.08D);
            k.sound("minecraft:block.basalt.break", 0.8D, 0.7D);
            k.sound("minecraft:entity.item.break", 0.4D, 1.5D);
        }
        if (k.flag("enchanted") && k.age() >= 3) {
            double open = Shells.ease((k.age() - 2.0D) / 8.0D);
            MeshArt.taper(k, 2, GLYPH.packed(), 0.026, Looks.strength(k, 2, 4),
                    new Vec3(-0.21, 0.24, 0), new Vec3(0, 0.28 + open * 0.23, -0.09),
                    new Vec3(0.38 * open, 0.29, 0.14), new Vec3(0.59 * open, 0.39, 0.23));
        }
        if (k.at(8) || k.at(11)) {
            k.sound("minecraft:entity.item.pickup", 0.3D, 0.6D + 0.1D * k.age() / 8.0D);
        }
    }

    private static void deconstructFailed(CueKit k) {
        Vec3 core = k.at(0.0D, 0.2D, 0.0D);
        Vec3 side = CueKit.side(k.heading());
        if (k.during(0, 7) && k.every(2)) {
            double jolt = (k.age() / 2) % 2 == 0 ? 0.14D : -0.14D;
            k.scatter(k.brush("adapt:thread").tint(BRASS), core.add(side.multiply(jolt)), 2, 0.03D, 0.01D);
            k.point(k.brush("adapt:steel_spark"), core.add(side.multiply(-jolt)), side.multiply(-jolt * 0.3D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.redstone_torch.burnout", 0.8D, 1.0D);
        }
        if (k.at(3) || k.at(6)) {
            k.sound("minecraft:block.chain.hit", 0.5D, k.at(3) ? 1.6D : 1.3D);
        }
        if (k.at(8)) {
            k.cone(k.brush("adapt:smoke_volume", "minecraft:smoke"), core, Vec3.UP, 20.0D, 2, 0.02D, 0.04D);
        }
    }

    /** The crafter gets a real XP orb; the cue only rings, louder from level 5. */
    private static void xpMotes(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.experience_orb.pickup", 0.5D, k.number("pitch", 1.0D));
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.3D);
        }
        if (k.integer("motes", 8) >= 11 && k.at(2)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.8D);
        }
    }

    /** One barrel knock per part of the batch, rising in pitch, then the pickup. Played behind the crafting screen, so sound only. */
    private static void bulkSparks(CueKit k) {
        int sparks = Math.max(1, k.integer("sparks", 6));
        int layers = Math.max(1, Math.min(5, 1 + sparks / 5));
        if (k.age() % 2 == 0 && k.age() / 2 < layers) {
            k.sound("minecraft:block.barrel.close", 0.4D, 1.0D + 0.15D * (k.age() / 2));
        }
        if (k.at(layers * 2 + 1)) {
            k.sound("minecraft:entity.item.pickup", 0.5D, 1.2D);
        }
    }

    /** The two inputs fuse behind the crafting screen: anvil and enchant sounds only. */
    private static void tinkerGlyphs(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.use", 0.5D, 1.1D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, k.number("pitch", 1.4D));
        }
    }

    /** The bonus portion: a bite and a chime, no crumbs over the crafting screen. */
    private static void provisionerCrumbs(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.4D, k.number("pitch", 1.4D));
        }
        if (k.at(3)) {
            k.sound("minecraft:block.note_block.chime", 0.3D, 1.8D);
        }
    }

    /** Three hammer strikes, each a spark fan off the result, then the reforged gear glints. */
    private static void reforge(CueKit k) {
        int strike = k.at(0) ? 0 : k.at(5) ? 1 : k.at(10) ? 2 : -1;
        if (strike >= 0) {
            k.arc(k.brush("adapt:forge_spark"), k.anchor(), k.heading(), 0.05D, 160.0D, 7, 0.22D, 0.12D);
            k.sound("minecraft:block.anvil.use", 0.6D, 1.0D + 0.12D * strike);
        }
        if (k.at(13)) {
            CueMotifs.scatter(k, k.brush("adapt:xp_glint", "minecraft:glow").tint(GOLD), k.anchor(), 0.15D, 6, 0.0D, false);
            k.sound("minecraft:block.smithing_table.use", 0.6D, 1.2D);
        }
    }

    /**
     * Stacks stream from the player into the table top, which presses and pushes the blocks up; with {@code hand} set
     * (Unmaker, no table) they press together just in front of the hands instead.
     */
    private static void compact(CueKit k) {
        int blocks = Math.max(1, Math.min(12, k.integer("blocks", 4)));
        boolean charnel = k.flag("charnel");
        boolean hand = k.flag("hand");
        Vec3 fallbackTable = k.heading().multiply(1.0D).add(0.0D, -0.5D, 0.0D);
        Vec3 table = hand ? k.anchor().add(k.heading().multiply(0.55D)).add(0.0D, 0.2D, 0.0D)
                : k.anchor().add(k.vector("table", fallbackTable));
        Rgb tint = charnel ? BONE : STONE;
        if (k.during(0, 5)) {
            CueKit.Brush bit = charnel && k.age() % 2 == 1 ? k.brush("adapt:blood_mote", "minecraft:crit")
                    : k.brush("adapt:crafting/bit", "minecraft:crit").tint(tint);
            int total = k.count(Math.max(1, blocks / 3));
            for (int i = 0; i < total; i++) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                Vec3 from = k.at(Math.cos(angle) * 0.5D, k.gauss(0.15D), Math.sin(angle) * 0.5D);
                k.point(bit, from, aim(from, table, 7 - k.age(), DRIFT));
            }
        }
        if (k.at(6)) {
            k.sound("minecraft:block.piston.contract", 0.4D, 1.2D);
        }
        if (k.at(7) && hand) {
            k.sound("minecraft:block.stone.place", 0.4D, 1.1D);
        }
        if (k.at(7) && !hand) {
            CueMotifs.wake(k, charnel ? k.brush("adapt:bone_dust", "minecraft:white_ash") : k.brush("adapt:crafting/bit", "minecraft:crit").tint(tint),
                    table, 0.2D, 6, 0.08D, 0.02D);
            k.sound(charnel ? "minecraft:block.bone_block.place" : "minecraft:block.stone.place", 0.6D, 0.7D);
        }
        if (k.at(9)) {
            k.line(k.brush("adapt:crafting/bit", "minecraft:crit").tint(tint), table.add(-0.12D, 0.15D, 0.0D),
                    table.add(0.12D, 0.15D, 0.0D), 3, new Vec3(0.0D, 0.03D, 0.0D));
        }
        if (k.at(10)) {
            k.sound("minecraft:block.stone.hit", 0.4D, 1.3D);
        }
        if (charnel && k.integer("globes", 0) > 0 && k.at(11)) {
            k.cone(k.brush("adapt:blood_mote", "minecraft:crit"), table.add(0.0D, 0.4D, 0.0D), Vec3.UP, 25.0D, 6, 0.08D, 0.15D);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.1D);
        }
    }

    /** The station's menu opens at once, so the fold-out is heard, not drawn in front of the camera. */
    private static void station(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wooden_trapdoor.open", 0.5D, 1.3D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.wood.place", 0.5D, 1.3D);
        }
    }

    /** The hide shrinks in on the campfire and pops off as leather; the campfire's own smoke does the rest. */
    private static void leatherSmoulder(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 0.9D);
            k.sound("minecraft:block.campfire.crackle", 0.5D, 1.0D);
        }
        if (k.age() >= 4 && k.age() <= 11) {
            double pull = Shells.ease((k.age() - 3.0D) / 5.0D);
            TradeArt.strap(k, 0, k.anchor(), 0.4D - 0.25D * pull, Math.min(pull * 2.0D, Shells.ease((12.0D - k.age()) / 2.0D)));
        }
        if (k.at(11)) {
            k.cone(k.brush("adapt:crafting/part", "minecraft:crit").tint(LEATHER), k.anchor(), Vec3.UP, 30.0D, 4, 0.12D, 0.2D);
            k.sound("minecraft:entity.item.pickup", 0.5D, 0.8D);
        }
    }

    /** Sound only, private to the crafter: a bone knock, then the note-block imitation of the head's mob. */
    private static void skullForge(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.place", 0.6D, 0.9D);
        }
        if (k.at(4)) {
            k.sound(SKULL_VOICES[Math.clamp(k.integer("kind", 0), 0, SKULL_VOICES.length - 1)], 0.4D, 1.0D);
        }
    }

    /** The recrafted ore bursts once in its own crack; rare ores add a short glint line. */
    private static void reconstruct(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.8D, 0.6D);
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, k.number("pitch", 1.2D));
            if (k.flag("debris")) {
                k.sound("minecraft:block.respawn_anchor.deplete", 0.5D, 0.5D);
            }
        }
        if (k.at(2)) {
            CueMotifs.scatter(k, k.block(k.id("ore", Id.minecraft("stone"))), k.anchor(), 0.15D, 10, 0.16D, false);
        }
        if (k.flag("rare") && k.age() >= 2) {
            Looks.tether(k, 0, k.anchor(), k.at(0.0D, 0.6D * Shells.ease((k.age() - 1.0D) / 3.0D), 0.0D), 0.03D,
                    Shells.ease((10.0D - k.age()) / 4.0D), GOLD.packed());
        }
    }

    /** The refunded unit lands back in the inventory: a pickup tick, nothing drawn. */
    private static void thriftyPop(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.item.pickup", 0.4D, 1.6D);
        }
    }

    /** A hammer strike flattens a bright edge. The last glint runs out along its bevel. */
    static void masterworkRoll(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        double flatten = Shells.ease((k.age() + 1) / 3.0);
        double shine = Shells.ease((k.age() - 3) / 7.0);
        Vec3 edge = heading.multiply(0.48).add(0, 0.12, 0);
        MeshArt.taper(k, 0, (k.flag("enchant") ? GLYPH : BRASS).packed(), 0.053,
                Looks.strength(k, 1, 5), edge.add(side.multiply(-0.29 + 0.49 * shine)),
                edge.add(side.multiply(0.23 * shine)).add(0, 0.25 * (1 - flatten), 0.045),
                edge.add(side.multiply(0.09 + 0.25 * flatten)));
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark"), k.anchor().add(edge), heading.add(0, 0.6, 0), 23, 3, 0.07, 0.15);
            k.sound("minecraft:block.anvil.use", 0.45, 1.3);
        }
        if (k.at(6)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:glow"), k.anchor().add(edge).add(side.multiply(0.31)),
                    side.multiply(0.04));
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, k.number("pitch", 1.4D));
        }
    }

    /** The lid pops, hinge sparks fly, and waves roll out from the crate in build order with wood creaks. */
    private static void prefabCrate(CueKit k) {
        int blocks = Math.max(1, k.integer("blocks", 8));
        int waves = Math.min(10, 1 + blocks / 4);
        CueKit.Brush wood = k.brush("adapt:crafting/bit", "minecraft:crit").tint(WOOD);
        if (k.at(0)) {
            k.cone(wood, k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 40.0D, 10, 0.15D, 0.3D);
            k.cone(k.brush("adapt:sawdust", "minecraft:composter"), k.at(0.0D, 0.5D, 0.0D), Vec3.UP, 80.0D, 6, 0.08D, 0.14D);
            k.sound("minecraft:block.chest.open", 0.8D, 0.8D);
            k.sound("minecraft:block.barrel.open", 0.5D, 0.7D);
        }
        if (k.at(1)) {
            for (int i = 0; i < 4; i++) {
                Vec3 corner = k.anchor().add(CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 45.0D + 90.0D * i).multiply(0.6D)).add(0.0D, 0.5D, 0.0D);
                k.cone(k.brush("adapt:forge_spark"), corner, Vec3.UP, 30.0D, 2, 0.06D, 0.12D);
            }
        }
        int step = (k.age() - 2) / 2;
        TradeArt.heaveRun(k, 0, k.at(0.0D, -0.5D, 0.0D), 0.5D, 0.7D + 0.18D * waves, 0.15D, 2, 3 + 2 * waves, Id.minecraft("oak_planks"));
        if (k.age() >= 2 && k.age() % 2 == 0 && step < waves) {
            if (step % 2 == 0) {
                k.sound("minecraft:block.wood.place", 0.3D, 0.9D + 0.05D * step);
            }
        }
    }

    /** The ration's breath and a bubble pop; the Water Breathing icon carries the state. */
    private static void airRations(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.player.breath", 0.4D, 1.3D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 1.2D);
        }
    }

    /** Chips fly off the ore face toward the chisel with a metal tick. */
    private static void chisel(CueKit k) {
        Vec3 toward = k.vector("toward", Vec3.UP);
        Vec3 face = k.anchor().add(toward.normalize().multiply(0.5D));
        CueKit.Brush chip = k.block(k.id("block", Id.minecraft("stone")));
        if (k.at(0)) {
            k.cone(chip, face, toward, 35.0D, 7, 0.12D, 0.26D);
            k.scatter(k.brush("adapt:steel_spark"), face, 3, 0.03D, 0.05D);
            k.sound("minecraft:block.chain.hit", 0.5D, 1.7D);
            k.sound("minecraft:block.stone.hit", 1.0D, 1.6D);
        }
        if (k.at(3)) {
            k.cone(chip, face, toward, 25.0D, 3, 0.08D, 0.16D);
        }
    }

    /** Three bites heard, one crumb fall on the first, then a heart. */
    private static void treatEat(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:crafting/crumb", "minecraft:composter"), k.anchor(), DOWN, 70.0D, 4, 0.04D, 0.1D);
        }
        if (k.at(0) || k.at(3) || k.at(6)) {
            k.sound("minecraft:entity.generic.eat", 0.5D, 1.3D + 0.05D * k.age());
        }
        if (k.at(8)) {
            k.point(k.brush("minecraft:heart"), k.at(0.0D, 0.3D, 0.0D), new Vec3(0.0D, 0.04D, 0.0D));
            k.sound("minecraft:entity.player.burp", 0.3D, 1.6D);
        }
    }

    /** Fires as each deep block starts to break; the faster dig is the feedback, so nothing is drawn or played. */
    private static void deepMasterwork(CueKit k) {
    }

    /** One flare off the held furnace, then the smelted ingots glint out. */
    private static void fieldSmelter(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark"), k.anchor(), Vec3.UP, 40.0D, 5, 0.1D, 0.22D);
            k.sound("minecraft:block.furnace.fire_crackle", 0.8D, 1.0D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.blastfurnace.fire_crackle", 0.5D, 1.1D);
        }
        if (k.at(10)) {
            CueMotifs.scatter(k, k.brush("adapt:ore_glint").tint(Rgb.of(0xE0E0E0)), k.at(0.0D, 0.2D, 0.0D), 0.2D,
                    Math.max(2, Math.min(8, k.integer("smelted", 4))), 0.03D, true);
        }
    }

    /** The grid smelts in place: a crackle, nothing drawn over the crafting screen. */
    private static void gridSmelter(CueKit k) {
        if (k.at(5)) {
            k.sound("minecraft:block.furnace.fire_crackle", 0.6D, 1.2D);
        }
    }

    /** The wind splits into two uneven, curling fronts and carries them out to the charge's reach. */
    static void gustBurst(CueKit k) {
        double radius = Math.max(0.5, k.number("radius", 3));
        for (int i = 0; i < 2; i++) {
            double travel = Shells.ease((k.age() + 1 - i * 2) / 9.0);
            Vec3 out = CueKit.turn(k.heading(), i == 0 ? -37 : 104);
            Vec3 side = CueKit.side(out);
            Vec3 tip = out.multiply(radius * travel).add(0, 0.18 + 0.41 * travel, 0);
            MeshArt.taper(k, i, 0xF2F4F8, 0.056, Looks.strength(k, 2, 4) * travel,
                    tip.subtract(out.multiply(1.1)).add(side.multiply(-0.38)), tip.subtract(out.multiply(0.45)),
                    tip.add(side.multiply(0.36)), tip.add(side.multiply(0.51)).add(0, 0.27, 0));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.6D, 0.9D);
        }
        if (k.at(3)) {
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.3D, 1.3D);
        }
    }

    /** Two staggered harvest chimes for the extra portions, the second higher. */
    private static void homegrown(CueKit k) {
        if (k.at(0) || k.at(5)) {
            k.sound("minecraft:item.crop.plant", 0.4D, 1.4D);
            k.sound("minecraft:block.note_block.chime", 0.3D, k.at(5) ? 1.8D : 1.4D);
        }
    }

    /** The ration's speed is the Speed effect itself; the cue is the bite and a quick flap. */
    private static void huntersRations(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.4D, 1.3D);
            k.sound("minecraft:entity.phantom.flap", 0.3D, 1.6D);
        }
    }

    /** A net of threads spreads on the water at the line, then is drawn in to the angler. */
    static void netMaker(CueKit k) {
        Vec3 line = k.anchor().add(k.vector("line", k.heading().multiply(3.0D).add(0.0D, -1.0D, 0.0D)));
        CueKit.Brush thread = k.brush("adapt:thread", "minecraft:crit").tint(Rgb.of(0xD8D0B8));
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:splash"), line, 6, 0.2D, 0.1D);
            k.sound("minecraft:entity.fishing_bobber.splash", 0.5D, 1.4D);
        }
        double fold = Shells.ease((k.age() - 3) / 7.0);
        double spread = 0.54 * Shells.ease((k.age() + 1) / 4.0) * (1 - fold);
        Vec3 net = line.subtract(k.anchor()).multiply(1 - 0.45 * fold).add(0, 0.07, 0);
        for (int i = 0; i < 3; i++) {
            double z = spread * (i - 1);
            MeshArt.taper(k, i, 0xD8D0B8, 0.024, Looks.strength(k, 1, 5),
                    net.add(-spread, 0, z), net.add(0, 0.07 + fold * 0.13, z - spread * 0.5),
                    net.add(spread, 0, z));
            if (k.at(7)) {
                Vec3 from = k.anchor().add(net).add(0, 0.15, z);
                k.point(thread, from, aim(from, k.anchor(), 5, RIBBON));
            }
        }
        if (k.at(10)) {
            k.sound("minecraft:entity.fishing_bobber.retrieve", 0.4D, 1.2D);
        }
    }

    /** Bone knits into the armour: two bone knocks, nothing spiralling round the wearer. */
    private static void ossuaryMend(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.bone_block.place", 0.6D, 1.2D);
        }
        if (k.at(7)) {
            k.sound("minecraft:block.bone_block.hit", 0.5D, 1.5D);
        }
    }

    /** One short spray of sparks off the blade edge, aimed down and away from the view. */
    private static void pocketWhetstone(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        Vec3 hand = k.anchor().add(side.multiply(0.35D)).add(heading.multiply(0.5D));
        Vec3 spray = heading.multiply(0.8D).add(0.0D, -0.6D, 0.0D).add(side.multiply(0.4D));
        if (k.during(0, 3)) {
            k.cone(k.brush("adapt:forge_spark"), hand, spray, 20.0D, k.count(2), 0.15D, 0.3D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.grindstone.use", 0.8D, 1.3D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.grindstone.use", 0.5D, 1.5D);
        }
    }

    /** The twin result: the rift heard opening and filling, nothing drawn at the crafter's eyes. */
    private static void riftArtisan(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.3D, 1.7D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.end_portal_frame.fill", 0.4D, 1.5D);
        }
    }

    /** The armour bonus applies: an iron equip, nothing flying round the torso. */
    /** The batch is tipped: the bottle empties and the tips glint once in the potion's colour. */
    private static void tippingBatch(CueKit k) {
        Vec3 heading = k.heading();
        Rgb tint = k.color("tint", Rgb.of(0x7A5FC0));
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.5D, 1.2D);
        }
        if (k.at(9)) {
            for (int i = -2; i <= 2; i++) {
                k.point(k.brush("adapt:ore_glint").tint(tint), k.anchor().add(CueKit.turn(heading, i * 14.0D).multiply(0.25D)), Vec3.ZERO);
            }
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.4D);
        }
    }

    /** A forge spark at the merged sword, then one tick of light per carried kill. */
    private static void bladesmith(CueKit k) {
        Vec3 bench = k.anchor().add(k.heading().multiply(0.6D));
        int kills = Math.max(0, Math.min(8, k.integer("kills", 0)));
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark"), bench, Vec3.UP, 30.0D, 8, 0.1D, 0.22D);
            k.point(k.brush("adapt:impact_ring").tint(BRASS), bench, Vec3.ZERO);
            k.sound("minecraft:block.anvil.use", 0.5D, 1.4D);
        }
        int index = k.age() - 2;
        if (index >= 0 && index < kills) {
            k.point(k.brush("adapt:ore_glint").tint(GOLD), bench.add(0.0D, 0.1D * (index + 1), 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.note_block.hat", 0.3D, 1.2D + 0.08D * index);
        }
    }

    /** The wraps snap tight on a hit: leather and a leash knot, nothing drawn at the off hand. */
    private static void rewrap(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.3D);
        }
        if (k.at(4)) {
            k.sound("minecraft:entity.leash_knot.place", 0.5D, 1.4D);
        }
    }

    /** Velocity that carries a particle with {@code friction} from {@code from} to {@code to} in about {@code ticks}. */
    private static Vec3 aim(Vec3 from, Vec3 to, int ticks, double friction) {
        int steps = Math.max(1, ticks);
        double reach = (1.0D - Math.pow(friction, steps)) / (1.0D - friction);
        return to.subtract(from).multiply(1.0D / reach);
    }
}
