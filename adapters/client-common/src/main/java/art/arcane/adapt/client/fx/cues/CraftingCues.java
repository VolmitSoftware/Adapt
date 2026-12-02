package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Crafting's coded cues. */
public final class CraftingCues {
    private static final Rgb BRASS = Rgb.of(0xBF8358);
    private static final Rgb WOOD = Rgb.of(0xC59652);
    private static final Rgb GLYPH = Rgb.of(0xB58CFF);
    private static final Rgb GOLD = Rgb.of(0xE8C35A);
    private static final Rgb STEEL = Rgb.of(0xC9D0D7);
    private static final Rgb STONE = Rgb.of(0x9A9A9A);
    private static final Rgb BONE = Rgb.of(0xE6E0C8);
    private static final Rgb LEATHER = Rgb.of(0x8B5A2B);
    private static final double DRIFT = 0.9D;
    private static final double RIBBON = 0.6D;
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    private static final Id STAR = Shells.texture("star");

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
        cues.cue("skull_forge", 14, CraftingCues::skullForge);
        cues.cue("reconstruct", 10, CraftingCues::reconstruct);
        cues.cue("thrifty_pop", 8, CraftingCues::thriftyPop);
        cues.cue("masterwork_roll", 12, CraftingCues::masterworkRoll);
        cues.cue("prefab_crate", 24, CraftingCues::prefabCrate);
        cues.cue("air_rations", 12, CraftingCues::airRations);
        cues.cue("shield_clang", 8, CraftingCues::shieldClang);
        cues.cue("chisel", 8, CraftingCues::chisel);
        cues.cue("clay_thrift", 8, CraftingCues::clayThrift);
        cues.cue("clock_ring", 24, CraftingCues::clockRing);
        cues.cue("treat_eat", 12, CraftingCues::treatEat);
        cues.cue("deep_masterwork", 8, CraftingCues::deepMasterwork);
        cues.cue("familiar_rewind", 12, CraftingCues::familiarRewind);
        cues.cue("field_smelter", 16, CraftingCues::fieldSmelter);
        cues.cue("grid_smelter", 12, CraftingCues::gridSmelter);
        cues.cue("gust_burst", 12, CraftingCues::gustBurst);
        cues.cue("homegrown", 12, CraftingCues::homegrown);
        cues.cue("hunters_rations", 12, CraftingCues::huntersRations);
        cues.cue("mended_edge", 10, CraftingCues::mendedEdge);
        cues.cue("net_maker", 14, CraftingCues::netMaker);
        cues.cue("ossuary_mend", 10, CraftingCues::ossuaryMend);
        cues.cue("patch_kit", 9, CraftingCues::patchKit);
        cues.cue("rift_ripple", 12, CraftingCues::riftRipple);
        cues.cue("pocket_whetstone", 14, CraftingCues::pocketWhetstone);
        cues.cue("rift_artisan", 12, CraftingCues::riftArtisan);
        cues.cue("running_bench", 10, CraftingCues::runningBench);
        cues.cue("tipping_batch", 14, CraftingCues::tippingBatch);
        cues.cue("unpicked_rune", 14, CraftingCues::unpickedRune);
        cues.cue("bladesmith", 12, CraftingCues::bladesmith);
        cues.cue("rewrap", 8, CraftingCues::rewrap);
        CraftingHitCues.register(cues);
    }

    /** The shears close, the item cracks and its parts hop out; failed shakes it whole, reverse draws the parts back in. */
    private static void deconstruct(CueKit k) {
        if (k.flag("failed")) {
            deconstructFailed(k);
            return;
        }
        if (k.flag("reverse")) {
            reassemble(k);
            return;
        }
        Rgb tint = k.color("tint", STONE);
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
            TradeArt.glyphRing(k, 2, core, 0.3D + 0.35D * open, k.age() * 0.1D, Math.min(open * 2.0D, Shells.ease((14.0D - k.age()) / 4.0D)),
                    GLYPH.packed());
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

    private static void reassemble(CueKit k) {
        Vec3 core = k.at(0.0D, 0.25D, 0.0D);
        Rgb tint = k.color("tint", STONE);
        if (k.during(0, 6) && k.every(2)) {
            CueKit.Brush bit = k.brush("adapt:crafting/bit", "minecraft:crit").tint(tint);
            int total = k.count(6);
            for (int i = 0; i < total; i++) {
                double angle = Math.PI * 2.0D * i / total + k.age() * 0.4D;
                Vec3 from = k.at(Math.cos(angle) * 0.9D, 0.02D, Math.sin(angle) * 0.9D);
                k.point(bit, from, aim(from, core, 9 - k.age(), DRIFT));
            }
        }
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("entity.sheep.shear")), k.anchor(), 0.8D, 0.6D);
        }
        if (k.at(9)) {
            k.sphere(k.brush("adapt:ore_glint").tint(BRASS), core, 0.12D, 8, 0.03D, false);
            k.sound("minecraft:block.beehive.shear", 0.6D, 0.6D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.8D);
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
            k.sphere(k.brush("adapt:xp_glint", "minecraft:glow").tint(GOLD), k.anchor(), 0.15D, 6, 0.0D, false);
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
            k.ring(charnel ? k.brush("adapt:bone_dust", "minecraft:white_ash") : k.brush("adapt:crafting/bit", "minecraft:crit").tint(tint),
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

    /** One accent per skull at the crafter's feet, in the skull's tint, with its creature's voice. */
    private static void skullForge(CueKit k) {
        Rgb tint = k.color("tint", BONE);
        int kind = k.integer("kind", 0);
        Vec3 feet = k.at(0.0D, -0.9D, 0.0D);
        skullRing(k, kind, feet);
        if (k.at(0)) {
            k.sound("minecraft:particle.soul_escape", 0.7D, 0.6D);
            k.sound("minecraft:block.bone_block.place", 0.8D, 0.8D);
        }
        if (k.at(5)) {
            switch (kind) {
                case 1 -> {
                    k.cone(k.brush("adapt:soul_wisp", "minecraft:soul").tint(Rgb.of(0x2A2A33)), feet, Vec3.UP, 30.0D, 5, 0.05D, 0.1D);
                    k.sound("minecraft:entity.wither.spawn", 0.3D, 1.4D);
                }
                case 2 -> {
                    k.cone(k.brush("adapt:mud", "minecraft:mycelium"), feet, Vec3.UP, 40.0D, 4, 0.03D, 0.06D);
                    k.sound("minecraft:entity.zombie.ambient", 0.4D, 0.6D);
                }
                case 3 -> k.sound("minecraft:entity.creeper.primed", 0.4D, 1.2D);
                case 4 -> k.sound("minecraft:entity.ender_dragon.growl", 0.3D, 0.8D);
                default -> {
                    k.cone(k.brush("adapt:thread", "minecraft:soul").tint(tint), feet, Vec3.UP, 30.0D, 4, 0.06D, 0.1D);
                    k.sound("minecraft:entity.skeleton.ambient", 0.4D, 0.5D);
                }
            }
        }
    }

    /** The skull's accent ring at the feet for creeper and dragon heads, from tick 5. */
    private static void skullRing(CueKit k, int kind, Vec3 feet) {
        if (kind == 3) {
            Looks.wave(k, 0, feet.add(0.0D, 0.05D, 0.0D), 0.2D, 0.8D, 5, 11, 3, 0x5DBB4A);
        } else if (kind == 4) {
            Looks.wave(k, 0, feet.add(0.0D, 0.05D, 0.0D), 0.3D, 1.2D, 5, 11, 3, 0x8A4AD0);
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
            k.sphere(k.block(k.id("ore", Id.minecraft("stone"))), k.anchor(), 0.15D, 10, 0.16D, false);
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

    /** A Masterwork roll landed: one spark fan off the hammer and a glint on the gear. */
    private static void masterworkRoll(CueKit k) {
        Vec3 heading = k.heading();
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark"), k.anchor().add(heading.multiply(0.5D)), heading.add(0.0D, 0.6D, 0.0D), 35.0D, 7, 0.15D, 0.3D);
            k.sound("minecraft:block.anvil.use", 0.5D, 1.3D);
        }
        if (k.at(6)) {
            k.sphere(k.brush("adapt:xp_glint", "minecraft:glow").tint(k.flag("enchant") ? GLYPH : BRASS), k.at(0.0D, 0.3D, 0.0D), 0.1D, 6, 0.02D,
                    false);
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

    /** The blocked hit: one short spark arc off the shield rim. */
    private static void shieldClang(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 rim = k.anchor().add(heading.multiply(0.6D)).subtract(CueKit.side(heading).multiply(0.35D));
        if (k.at(0)) {
            k.arc(k.brush("adapt:forge_spark"), rim, heading, 0.05D, 120.0D, 7, 0.25D, 0.1D);
            k.sound("minecraft:item.shield.block", 0.7D, 1.2D);
            k.sound("minecraft:block.anvil.land", 0.2D, 1.8D);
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

    /** The clay comes back: a soft splat, nothing drawn over the crafting screen. */
    private static void clayThrift(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.sand.step", 0.5D, 1.4D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.mud.place", 0.3D, 1.2D);
        }
    }

    /** A clock face over the slowed target, its stacks as brass marks, and a hand that ticks slower and slower. */
    private static void clockRing(CueKit k) {
        double strength = Looks.strength(k, 3.0D, 6.0D);
        TradeArt.bezel(k, 0, k.anchor(), 0.5D, 0.0D, strength, GOLD.packed());
        int stacks = Math.max(0, Math.min(8, k.integer("stacks", 1)));
        for (int stack = 0; stack < stacks; stack++) {
            double mark = Math.PI * 2.0D * stack / 8.0D - Math.PI * 0.5D;
            k.mesh(2 + stack, WorldMeshes.sprite(STAR, k.anchor().add(Math.cos(mark) * 0.62D, 0.02D, Math.sin(mark) * 0.62D), 0.14D, 0.14D)
                    .tint(BRASS.packed()).alpha(strength));
        }
        int[] steps = {0, 2, 5, 9, 14, 20};
        int reached = 0;
        for (int index = 0; index < steps.length; index++) {
            if (k.age() >= steps[index]) {
                reached = index;
            }
            if (k.at(steps[index])) {
                k.sound("minecraft:block.note_block.hat", 0.3D, 1.8D - 0.15D * index);
            }
        }
        double angle = Math.toRadians(-90.0D + 30.0D * reached);
        Vec3 hand = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
        Looks.tether(k, 1, k.anchor().add(0.0D, 0.02D, 0.0D), k.anchor().add(hand.multiply(0.35D)).add(0.0D, 0.02D, 0.0D), 0.03D, strength,
                0x3A2A1A);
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

    /** The rewound craft: three falling chimes, nothing drawn over the crafting screen. */
    private static void familiarRewind(CueKit k) {
        if (k.at(0) || k.at(4) || k.at(8)) {
            k.sound("minecraft:block.note_block.chime", k.at(0) ? 0.4D : 0.3D, 1.6D - 0.075D * k.age());
        }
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
            k.sphere(k.brush("adapt:ore_glint").tint(Rgb.of(0xE0E0E0)), k.at(0.0D, 0.2D, 0.0D), 0.2D,
                    Math.max(2, Math.min(8, k.integer("smelted", 4))), 0.03D, true);
        }
    }

    /** The grid smelts in place: a crackle, nothing drawn over the crafting screen. */
    private static void gridSmelter(CueKit k) {
        if (k.at(5)) {
            k.sound("minecraft:block.furnace.fire_crackle", 0.6D, 1.2D);
        }
    }

    /** Gust rings roll out to the charge's true radius. */
    private static void gustBurst(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        Looks.wave(k, 0, k.anchor(), 0.3D, radius, 0, 8, 4, 0xF2F4F8);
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

    /** The kill mends the blade: one high chime, nothing drawn at the held sword. */
    private static void mendedEdge(CueKit k) {
        if (k.at(2)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.9D);
        }
    }

    /** A net of threads spreads on the water at the line, then is drawn in to the angler. */
    private static void netMaker(CueKit k) {
        Vec3 line = k.anchor().add(k.vector("line", k.heading().multiply(3.0D).add(0.0D, -1.0D, 0.0D)));
        CueKit.Brush thread = k.brush("adapt:thread", "minecraft:crit").tint(Rgb.of(0xD8D0B8));
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:splash"), line, 6, 0.2D, 0.1D);
            k.sound("minecraft:entity.fishing_bobber.splash", 0.5D, 1.4D);
        }
        if (k.age() <= 6) {
            TradeArt.bezel(k, 0, line.add(0.0D, 0.02D, 0.0D), 0.3D + 0.5D * Shells.ease((k.age() + 1.0D) / 4.0D), 0.0D,
                    Shells.ease((7.0D - k.age()) / 3.0D), 0xD8D0B8);
        }
        if (k.during(4, 10) && k.every(3)) {
            int total = k.count(4);
            for (int i = 0; i < total; i++) {
                double angle = Math.PI * 2.0D * i / total;
                Vec3 from = line.add(Math.cos(angle) * 0.6D, 0.0D, Math.sin(angle) * 0.6D);
                k.point(thread, from, aim(from, k.anchor(), 12 - k.age(), RIBBON));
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

    /** Three taps patch the shield: spark fans and wood or iron chips. */
    private static void patchKit(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 bench = k.anchor().add(heading.multiply(0.6D));
        if (k.at(0) || k.at(3) || k.at(6)) {
            int tap = k.age() / 3;
            k.arc(k.brush("adapt:forge_spark"), bench, heading, 0.05D, 120.0D, 5, 0.15D, 0.1D);
            k.cone(k.brush("adapt:crafting/part", "minecraft:crit").tint(k.flag("iron") ? STEEL : WOOD), bench, Vec3.UP, 40.0D, 3, 0.08D, 0.14D);
            k.sound("minecraft:block.anvil.use", 0.4D, 1.5D + 0.1D * tap);
        }
    }

    /** Concentric rift ripples roll out from the feet as the pets arrive. */
    private static void riftRipple(CueKit k) {
        Looks.wave(k, 0, k.at(0.0D, 0.05D, 0.0D), 0.3D, 1.2D, 0, 6, 3, 0x9A5CE6);
        Looks.wave(k, 1, k.at(0.0D, 0.05D, 0.0D), 0.2D, 0.9D, 3, 9, 3, 0x9A5CE6);
        if (k.at(0)) {
            k.cone(k.brush("adapt:tear_edge", "minecraft:portal"), k.anchor(), Vec3.UP, 30.0D, 6, 0.05D, 0.1D);
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.6D);
        }
        if (k.at(5)) {
            k.sound("minecraft:entity.enderman.teleport", 0.25D, 1.9D);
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
    private static void runningBench(CueKit k) {
        if (k.at(5)) {
            k.sound("minecraft:item.armor.equip_iron", 0.4D, 1.4D);
        }
    }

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

    /** The enchantment is kept as a book: page turn and book close, nothing drawn. */
    private static void unpickedRune(CueKit k) {
        if (k.at(8)) {
            k.sound("minecraft:item.book.page_turn", 0.9D, 1.2D);
        }
        if (k.at(10)) {
            k.sound("minecraft:item.book.put", 0.7D, 1.1D);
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
