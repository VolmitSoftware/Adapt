package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.Consumer;

/** Discovery's coded cues: short ink, glint and stamp marks for fired abilities, and sounds where a mark adds nothing. */
public final class DiscoveryCues {
    private static final Rgb INK = Rgb.of(0x1E2433);
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb PIN_RED = Rgb.of(0xC0392B);

    private DiscoveryCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("novel_craft", 1, (CueKit k) -> sound(k, "minecraft:ui.cartography_table.take_result", 0.5D, 1.4D));
        cues.cue("bark_chips", 1, (CueKit k) -> sound(k, "minecraft:item.axe.strip", 0.6D, 0.9D));
        cues.cue("potion_pawn", 1, (CueKit k) -> sound(k, "minecraft:entity.generic.drink", 0.5D, 1.2D));
        cues.cue("remedy", 1, (CueKit k) -> sound(k, "minecraft:item.bottle.fill", 0.6D, 1.2D));
        cues.cue("bark_shield", 1, (CueKit k) -> sound(k, "minecraft:block.wood.break", 0.8D, 0.8D));
        cues.cue("bottle_pour", 1, (CueKit k) -> sound(k, "minecraft:block.amethyst_block.resonate", 0.4D, 1.4D));
        cues.cue("fold_out", 1, (CueKit k) -> sound(k, "minecraft:item.book.page_turn", 0.7D, 0.8D));
        cues.cue("mend_glint", 1, (CueKit k) -> sound(k, "minecraft:block.smithing_table.use", 0.35D, 1.6D));
        cues.cue("waypoint", 1, (CueKit k) -> sound(k, "minecraft:item.lodestone_compass.lock", 0.6D, 1.4D));
        cues.cue("sense_pulse", 1, (CueKit k) -> sound(k, "minecraft:block.amethyst_block.chime", 0.22D, 1.9D));
        cues.cue("trade_pact", 1, (CueKit k) -> sound(k, "minecraft:entity.villager.celebrate", 0.8D, 1.0D));
        cues.cue("rubble_pay", 1, (CueKit k) -> sound(k, "minecraft:block.gravel.break", 0.8D, 0.8D));
        cues.cue("map_fizzle", 1, DiscoveryCues::mapFizzle);
        cues.cue("salvage", 2, DiscoveryCues::salvage);
        cues.cue("appraise", 12, DiscoveryCues::appraise);
        cues.cue("brushed_find", 2, DiscoveryCues::brushedFind);
        cues.cue("brush_stroke", 2, DiscoveryCues::brushStroke);
        cues.cue("drawn_line", 4, DiscoveryCues::drawnLine);
        cues.cue("ground_ripple", 12, DiscoveryCues::groundRipple);
        cues.cue("ink_line", 40, DiscoveryCues::inkLine);
        cues.cue("ink_splash", 5, DiscoveryCues::inkSplash);
        cues.cue("page_flutter", 1, DiscoveryCues::pageFlutter);
        cues.cue("lorekeeper", 8, DiscoveryCues::lorekeeper);
        cues.cue("map_pin", 200, DiscoveryCues::mapPin);
        cues.cue("parry", 8, DiscoveryCues::parry);
        cues.cue("xp_shield", 6, DiscoveryCues::xpShield);
        cues.cue("xp_clutch", 7, DiscoveryCues::xpClutch);
        cues.cue("unity_milestone", 1, DiscoveryCues::unityMilestone);
        cues.cue("study_strike", 1, DiscoveryCues::studyStrike);
        cues.cue("discovery_find", 1, DiscoveryCues::discoveryFind);
        cues.cue("banner", 18, (CueKit k) -> hud(k, DiscoveryHud::banner, "minecraft:ui.cartography_table.take_result"));
        cues.cue("field_notes", 14, (CueKit k) -> hud(k, DiscoveryHud::notes, "minecraft:item.book.page_turn"));
        cues.cue("compass", 1, (CueKit k) -> hud(k, DiscoveryHud::compass, null));
    }

    /** Hands a HUD cue meant for this client's player to its panel on the first tick, with its sound. */
    private static void hud(CueKit k, Consumer<FxArgs> panel, String sound) {
        if (k.at(0) && DiscoveryHud.forMe(k.args())) {
            panel.accept(k.args());
            if (sound != null) {
                k.sound(sound, 0.5D, 1.2D);
            }
        }
    }

    /** The ability's sound alone, once. */
    private static void sound(CueKit k, String sound, double volume, double pitch) {
        if (k.at(0)) {
            k.sound(sound, volume, pitch);
        }
    }

    /** The refusal sound the server names, with no mark. */
    private static void mapFizzle(CueKit k) {
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.note_block.bass")), k.anchor(), 0.5D, k.number("pitch", 0.6D));
        }
    }

    /** A small burst of forge sparks as the gear breaks down. */
    private static void salvage(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:forge_spark"), k.anchor(), 0.15D, 8, 0.15D, false);
            k.sound("minecraft:entity.item.break", 0.6D, 0.9D);
        }
    }

    /** Gold glyphs close in to a seal at the hand, then the stamp settles into ink as the relic is sealed. */
    private static void appraise(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.3D);
        }
        if (k.during(0, 3)) {
            k.ring(k.brush("adapt:glyph").tint(GOLD), k.at(0, 1.0D, 0), 0.6D - 0.1D * k.age(), k.count(6), 0.0D, 0.0D);
        }
        if (k.at(4)) {
            k.ring(k.brush("adapt:map_ink"), k.at(0, 1.0D, 0), 0.25D, k.count(8), 0.0D, 0.0D);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
        }
    }

    /** One glint pops over the block as the extra find comes out. */
    private static void brushedFind(CueKit k) {
        if (k.at(0)) {
            k.sphere(k.brush("adapt:xp_glint"), k.at(0, 0.6D, 0), 0.15D, 8, 0.1D, false);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.3D);
        }
    }

    /** One stroke of the bare hand: grit pushed off the face in the stroke direction, heavier each stage. */
    private static void brushStroke(CueKit k) {
        if (!k.at(0)) {
            return;
        }
        Vec3 heading = k.heading();
        Vec3 side = CueKit.side(heading);
        int stage = Math.max(1, k.integer("stage", 1));
        CueKit.Brush grit = k.block(k.id("block", Id.minecraft("suspicious_sand")));
        Vec3 edge = k.at(0, 0.5D, 0).add(heading.multiply(-0.3D));
        k.line(grit, edge.subtract(side.multiply(0.4D)), edge.add(side.multiply(0.4D)), 2 + stage, heading.multiply(0.12D).add(0.0D, 0.05D, 0.0D));
        k.sound("minecraft:item.brush.brushing.sand", 0.5D, 0.9D + 0.12D * stage);
    }

    /** The heal line draws itself from the struck creature back to the player, a quarter per tick. */
    private static void drawnLine(CueKit k) {
        if (k.during(0, 3)) {
            Vec3 span = new Vec3(k.number("dx", 0), k.number("dy", 0), k.number("dz", 0));
            Vec3 from = k.anchor().add(span.multiply(k.age() / 4.0D));
            k.line(k.brush("adapt:thread").tint(k.color("tint", INK)), from, from.add(span.multiply(0.25D)), 4, Vec3.ZERO);
        }
    }

    /** One ink ring spreads over the ground to the reach of the reveal. */
    private static void groundRipple(CueKit k) {
        double reach = k.number("radius", 6.0D);
        if (k.every(2)) {
            double r = 0.4D + (reach - 0.4D) * k.age() / 11.0D;
            k.ring(k.brush("adapt:map_ink"), k.at(0, 0.08D, 0), r, 6 + (int) (r * 3), 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.sculk.spread", 0.5D, 1.2D);
        }
    }

    /** A thin ink contrail behind the leaping player. */
    private static void inkLine(CueKit k) {
        if (k.every(2)) {
            k.point(k.brush("adapt:thread"), k.at(0, 0.2D, 0), k.motion().multiply(-0.3D));
        }
    }

    /** An ink splash where the player lands or arrives. */
    private static void inkSplash(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:ink"), k.at(0, 0.2D, 0), Vec3.UP, 55.0D, 6, 0.12D, 0.25D);
            k.sound("minecraft:item.ink_sac.use", 0.7D, 0.9D);
        }
        if (k.during(0, 4)) {
            k.ring(k.brush("adapt:map_ink"), k.at(0, 0.05D, 0), 0.3D + 0.32D * k.age(), 6 + 2 * k.age(), 0.0D, 0.0D);
        }
    }

    /** An ink ring on the ground where the recall lands. */
    private static void pageFlutter(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:map_ink"), k.at(0, 0.05D, 0), 0.9D, 12, 0.0D, 0.0D);
            k.sound("minecraft:ui.cartography_table.take_result", 0.5D, 0.9D);
        }
    }

    /** A short glyph spiral lifts out of the chest as the book is raised. */
    private static void lorekeeper(CueKit k) {
        if (k.during(0, 6)) {
            k.spiral(k.brush("adapt:glyph"), k.at(0, 0.6D + 0.1D * k.age(), 0), Vec3.UP, 0.4D, 0.05D, 0.2D, 3, k.age() * 40.0D, 0.02D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.3D);
        }
    }

    /**
     * The marked return spot, for its owner only: an ink stem with a red clock head, redrawn well inside the sprites'
     * lifetimes so it holds steady for the whole mark and fades as the last sprites run out.
     */
    private static void mapPin(CueKit k) {
        if (!DiscoveryHud.forMe(k.args())) {
            return;
        }
        if (k.every(10)) {
            k.line(k.brush("adapt:map_ink"), k.at(0, 0.1D, 0), k.at(0, 1.5D, 0), 7, Vec3.ZERO);
        }
        if (k.every(4)) {
            k.point(k.brush("adapt:clock_tick").tint(PIN_RED), k.at(0, 1.7D, 0), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.ring(k.brush("adapt:map_ink"), k.at(0, 0.05D, 0), 0.5D, k.count(10), 0.0D, 0.0D);
            k.sound("minecraft:item.lodestone_compass.lock", 0.6D, 1.2D);
        }
    }

    /** A measured insight arc catches the blow and steel sparks snap off the read point. */
    private static void parry(CueKit k) {
        Vec3 look = k.heading();
        if (k.during(0, 1)) {
            k.arc(k.brush("adapt:insight_mote"), k.at(0, 1.2D, 0), CueKit.turn(look, -20.0D + 40.0D * k.age()), 0.8D, 70.0D, 6, 0.0D, 0.0D);
        }
        if (k.at(2)) {
            k.cone(k.brush("adapt:steel_spark"), k.at(0, 1.2D, 0).add(look.multiply(0.8D)), look, 40.0D, 8, 0.1D, 0.25D);
            k.sound("minecraft:block.note_block.hat", 0.6D, 1.8D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.3D);
        }
    }

    /** Glint rings rise round the player as the XP shell forms, then crack off; a tinted payment plays its sound alone. */
    private static void xpShield(CueKit k) {
        if (k.color("tint", null) != null) {
            sound(k, "minecraft:item.bottle.empty", 0.6D, 0.8D);
            return;
        }
        double radius = k.number("radius", 1.2D);
        if (k.during(0, 4)) {
            double rise = k.age() / 4.0D;
            k.ring(k.brush("adapt:xp_glint"), k.at(0, 0.15D + 1.7D * rise, 0), radius * (1.0D - 0.35D * rise * rise), k.count(12), 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("adapt:discovery.xp_shield", 0.7D, 1.2D);
        }
        if (k.at(5)) {
            k.sphere(k.brush("adapt:xp_glint"), k.anchor(), radius, 10, 0.08D, true);
            k.sound("minecraft:block.glass.break", 0.3D, 1.6D);
        }
    }

    /** Gold glints shed outward once for the clutch save. */
    private static void xpClutch(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:ui.toast.challenge_complete", 0.5D, 1.0D);
        }
        if (k.at(6)) {
            k.sphere(k.brush("adapt:xp_glint", "minecraft:end_rod").tint(GOLD), k.at(0, 0.9D, 0), 1.8D, k.count(16), 0.18D, true);
        }
    }

    /** A gold glint ring over the head for the milestone. */
    private static void unityMilestone(CueKit k) {
        if (k.at(0)) {
            k.ring(k.brush("adapt:xp_glint", "minecraft:wax_on").tint(GOLD), k.at(0, 2.2D, 0), 0.5D, 10, 0.03D, 0.0D);
            k.sound("minecraft:ui.toast.challenge_complete", 0.3D, 1.0D);
        }
    }

    /** The studied insight bursts out through the target on the finishing blow. */
    private static void studyStrike(CueKit k) {
        if (k.at(0)) {
            Vec3 heading = k.heading();
            k.cone(k.brush("adapt:glyph", "minecraft:enchant"), k.anchor(), heading, 25.0D, k.count(6), 0.2D, 0.45D);
            k.cone(k.brush("adapt:xp_glint", "minecraft:crit"), k.anchor(), heading, 12.0D, k.count(4), 0.3D, 0.6D);
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 1.3D);
        }
    }

    /** A rare first find stamps a gold ring over the block; a common one shows nothing. */
    private static void discoveryFind(CueKit k) {
        if (!k.flag("rare") || !k.at(0)) {
            return;
        }
        boolean force = k.flag("force");
        CueKit.Brush gold = force ? k.dust(GOLD, 1.2F).always() : k.dust(GOLD, 1.2F);
        CueKit.Brush mote = force ? k.brush("adapt:insight_mote", "minecraft:end_rod").always() : k.brush("adapt:insight_mote", "minecraft:end_rod");
        k.ring(gold, k.at(0, 0.6D, 0), 0.35D, 12, 0.0D, 0.0D);
        k.ring(mote, k.at(0, 0.6D, 0), 0.1D, 6, 0.1D, 0.03D);
        k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
    }
}
