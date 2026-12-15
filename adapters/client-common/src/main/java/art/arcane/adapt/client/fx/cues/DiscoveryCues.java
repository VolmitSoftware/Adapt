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
    private static final Rgb LORE = Rgb.of(0xC8A2FF);
    private static final Rgb INSIGHT = Rgb.of(0xA8E6F0);
    private static final int XP_GREEN = 0x9CF05A;

    private DiscoveryCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("novel_craft", 1, (CueKit k) -> sound(k, "minecraft:ui.cartography_table.take_result", 0.5D, 1.4D));
        cues.cue("bark_chips", 1, (CueKit k) -> sound(k, "minecraft:item.axe.strip", 0.6D, 0.9D));
        cues.cue("potion_pawn", 1, (CueKit k) -> sound(k, "minecraft:entity.generic.drink", 0.5D, 1.2D));
        DiscoveryTravel.register(cues);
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
        cues.cue("brush_stroke", 10, DiscoveryCues::brushStroke);
        cues.cue("drawn_line", 10, DiscoveryCues::drawnLine);
        cues.cue("ground_ripple", 14, DiscoveryCues::groundRipple);
        cues.cue("ink_line", 40, DiscoveryCues::inkLine);
        cues.cue("ink_splash", 10, DiscoveryCues::inkSplash);
        cues.cue("page_flutter", 12, DiscoveryCues::pageFlutter);
        cues.cue("lorekeeper", 12, DiscoveryCues::lorekeeper);
        cues.cue("map_pin", 200, DiscoveryCues::mapPin);
        cues.cue("parry", 8, DiscoveryCues::parry);
        cues.cue("xp_shield", 14, DiscoveryCues::xpShield);
        cues.cue("xp_clutch", 16, DiscoveryCues::xpClutch);
        cues.cue("unity_milestone", 16, DiscoveryCues::unityMilestone);
        cues.cue("study_strike", 1, DiscoveryCues::studyStrike);
        cues.cue("discovery_find", 12, DiscoveryCues::discoveryFind);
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
            CueMotifs.scatter(k, k.brush("adapt:forge_spark"), k.anchor(), 0.15D, 8, 0.15D, false);
            k.sound("minecraft:entity.item.break", 0.6D, 0.9D);
        }
    }

    /** The nib dips and draws a short underline on the relic. */
    static void appraise(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.3D);
        }
        double press = Shells.ease((k.age() + 1) / 5.0);
        double blot = Shells.ease((k.age() - 3) / 6.0);
        Vec3 nib = new Vec3(0.39, 1.38 - 0.32 * press, 0.37);
        MeshArt.taper(k, 0, GOLD.packed(), 0.046, Looks.strength(k, 1, 6), nib.add(0.1, 0.22, 0),
                nib.add(0.02, 0.13, -0.04), nib);
        if (blot > 0) {
            MeshArt.taper(k, 1, INK.packed(), 0.04, Looks.strength(k, 1, 4), nib,
                    nib.add(-0.13 * blot, 0.02, 0.05), nib.add(-0.27 * blot, 0.07, -0.02));
        }
        if (k.at(4)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
        }
    }

    /** One glint pops over the block as the extra find comes out. */
    private static void brushedFind(CueKit k) {
        if (k.at(0)) {
            CueMotifs.scatter(k, k.brush("adapt:xp_glint"), k.at(0, 0.6D, 0), 0.15D, 8, 0.1D, false);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.3D);
        }
    }

    /** One stroke of the bare hand: grit pushed off the face in the stroke direction, heavier each stage. */
    private static void brushStroke(CueKit k) {
        Vec3 heading = k.heading();
        int stage = Math.max(1, k.integer("stage", 1));
        Vec3 edge = k.at(0, 0.5D, 0).add(heading.multiply(-0.3D));
        TradeArt.chipsOut(k, 0, edge, heading.add(0.0D, 0.4D, 0.0D), k.id("block", Id.minecraft("suspicious_sand")), 2 + stage,
                0.08D, k.age(), 10);
        if (k.at(0)) {
            k.sound("minecraft:item.brush.brushing.sand", 0.5D, 0.9D + 0.12D * stage);
        }
    }

    /** The heal line draws itself from the struck creature back to the player, a quarter per tick. */
    private static void drawnLine(CueKit k) {
        Vec3 span = new Vec3(k.number("dx", 0), k.number("dy", 0), k.number("dz", 0));
        Looks.tether(k, 0, k.anchor(), k.anchor().add(span.multiply(Shells.ease((k.age() + 1.0D) / 4.0D))), 0.035D,
                Shells.ease((10.0D - k.age()) / 5.0D), k.color("tint", INK).packed());
    }

    /** Three wandering trails of ink run to the reach of the reveal. */
    static void groundRipple(CueKit k) {
        double reach = k.number("radius", 6.0D);
        double reachNow = reach * TradeArt.eased(k);
        for (int i = 0; i < 3; i++) {
            Vec3 path = CueKit.turn(k.heading(), i == 0 ? -68 : i == 1 ? 32 : 156);
            Vec3 side = CueKit.side(path);
            Vec3 tip = path.multiply(reachNow).add(0, 0.065, 0);
            MeshArt.taper(k, i, 0x536475, 0.048, Looks.strength(k, 2, 6),
                    tip.subtract(path.multiply(1.15)), tip.subtract(path.multiply(0.73)).add(side.multiply(0.19)),
                    tip.subtract(path.multiply(0.31)).add(side.multiply(-0.08)), tip);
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
    static void inkSplash(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:ink"), k.at(0, 0.2D, 0), Vec3.UP, 55.0D, 6, 0.12D, 0.25D);
            k.sound("minecraft:item.ink_sac.use", 0.7D, 0.9D);
        }
        double spread = TradeArt.eased(k);
        MeshArt.taper(k, 0, INK.packed(), 0.105, Looks.strength(k, 1, 4), new Vec3(-0.21, 0.065, -0.25),
                new Vec3(0.06, 0.052, 0.09), new Vec3(0.42 * spread, 0.066, 0.17),
                new Vec3(0.75 * spread, 0.062, 0.51 * spread));
    }

    /** The edge of a loose page skips off the ground and comes to rest. */
    static void pageFlutter(CueKit k) {
        double t = TradeArt.eased(k);
        double hop = (1 - t) * Math.abs(Math.sin(t * 6.7));
        Vec3 fold = new Vec3(-0.39 + t * 0.93, 0.08 + hop * 0.28, -0.37);
        MeshArt.taper(k, 0, 0xEBDDAF, 0.091, Looks.strength(k, 1, 4),
                fold.add(-0.22, 0.18 * hop, 0.05), fold, fold.add(0.15, 0.15 - 0.14 * t, 0.19));
        if (k.at(0)) {
            k.sound("minecraft:ui.cartography_table.take_result", 0.5D, 0.9D);
        }
    }

    /** A bookmark comes unstuck from the chest above the column holding the improved book. */
    static void lorekeeper(CueKit k) {
        double lift = Shells.ease((k.age() + 1) / 8.0);
        double flick = Shells.ease((k.age() - 4) / 6.0);
        double x = (Math.floorMod(k.integer("slot", 4), 9) - 4) * 0.083;
        MeshArt.taper(k, 0, LORE.packed(), 0.052, Looks.strength(k, 2, 4),
                new Vec3(x, 0.39 + flick * 0.67, 0.16), new Vec3(x - 0.21 * lift, 0.48 + lift * 0.48, 0.2),
                new Vec3(x + 0.14 * lift, 0.53 + lift * 0.61, 0.12),
                new Vec3(x + 0.13 - flick * 0.31, 0.61 + lift * 0.74, -0.07));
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
        double strength = Looks.strength(k, 4.0D, 20.0D);
        Looks.tether(k, 0, k.at(0, 0.05D, 0), k.at(0, 0.05D + 1.5D * Shells.ease((k.age() + 1.0D) / 5.0D), 0), 0.03D, strength,
                INK.packed());
        double flutter = Math.sin(k.age() * 0.22);
        MeshArt.taper(k, 1, PIN_RED.packed(), 0.092, strength, new Vec3(0, 1.42, 0),
                new Vec3(0.17, 1.39, 0.07), new Vec3(0.39, 1.34 + 0.06 * flutter, -0.09));
        if (k.every(4)) {
            k.point(k.brush("adapt:clock_tick").tint(PIN_RED), k.at(0, 1.7D, 0), Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.lodestone_compass.lock", 0.6D, 1.2D);
        }
    }

    /** A measured insight arc catches the blow and steel sparks snap off the read point. */
    private static void parry(CueKit k) {
        Vec3 look = k.heading();
        TradeArt.cleave(k, 0, k.at(0, 1.2D, 0), CueKit.flat(look), 0.9D, (TradeArt.eased(k) - 0.5D) * 0.6D, Looks.strength(k, 1.0D, 4.0D),
                INSIGHT.packed());
        if (k.at(2)) {
            k.cone(k.brush("adapt:steel_spark"), k.at(0, 1.2D, 0).add(look.multiply(0.8D)), look, 40.0D, 8, 0.1D, 0.25D);
            k.sound("minecraft:block.note_block.hat", 0.6D, 1.8D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.3D);
        }
    }

    /** Two raised edges catch a hit and split apart. A tinted payment plays its sound alone. */
    static void xpShield(CueKit k) {
        if (k.color("tint", null) != null) {
            sound(k, "minecraft:item.bottle.empty", 0.6D, 0.8D);
            return;
        }
        double rise = Shells.ease((k.age() + 1) / 5.0);
        double split = Shells.ease((k.age() - 5) / 7.0);
        Vec3 front = k.heading().multiply(k.number("radius", 1.2) * 0.63);
        for (int i = 0; i < 2; i++) {
            Vec3 side = CueKit.side(front).multiply(i == 0 ? 1 : -1);
            Vec3 edge = front.add(side.multiply(0.06 + split * 0.57)).add(0, 0.41 + rise * 0.58, 0);
            MeshArt.taper(k, i, XP_GREEN, 0.079, Looks.strength(k, 2, 6), edge.add(0, -0.47, 0),
                    edge.add(side.multiply(0.31)).add(0, -0.15, 0), edge.add(side.multiply(0.42)).add(0, 0.33, 0),
                    edge.add(side.multiply(0.19)).add(0, 0.57 - split * 0.39, 0));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_cluster.hit", 0.7D, 1.2D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.glass.break", 0.3D, 1.6D);
        }
    }

    /** A gold thread catches the fall and snaps taut. */
    static void xpClutch(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:ui.toast.challenge_complete", 0.5D, 1.0D);
        }
        if (k.age() >= 6) {
            double open = Shells.ease((k.age() - 5.0D) / 5.0D);
            Vec3 catchPoint = new Vec3(-0.09, 0.36 + open * 0.67, 0.44);
            MeshArt.taper(k, 0, GOLD.packed(), 0.043, open * Looks.strength(k, 1, 5),
                    new Vec3(-0.69, 1.12, 0.16), catchPoint.add(-0.18, 0.13, 0), catchPoint,
                    new Vec3(0.57 + 0.17 * open, 1.07, 0.23));
        }
    }

    /** Two pen strokes meet and lift as one. */
    static void unityMilestone(CueKit k) {
        double meet = Shells.ease((k.age() + 1) / 7.0);
        double rise = Shells.ease((k.age() - 6) / 8.0);
        Vec3 tip = new Vec3(0.09 + 0.33 * rise, 2.06 + 0.52 * rise, 0.11);
        for (int i = 0; i < 2; i++) {
            double sign = i == 0 ? 1 : -1;
            MeshArt.taper(k, i, GOLD.packed(), 0.038, Looks.strength(k, 2, 6),
                    new Vec3(sign * 0.7, 1.7 + 0.46 * rise, -0.13), new Vec3(sign * 0.52, 2.17, 0.27),
                    tip.add(sign * 0.47 * (1 - meet), 0, 0));
        }
        if (k.at(0)) {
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

    /** A rare first find catches light along one edge of the block. */
    private static void discoveryFind(CueKit k) {
        if (!k.flag("rare")) {
            return;
        }
        double glint = TradeArt.eased(k);
        Vec3 edge = new Vec3(-0.39 + 0.71 * glint, 0.55, -0.33);
        MeshArt.taper(k, 0, GOLD.packed(), 0.033, Looks.strength(k, 2, 5), edge.add(-0.18, 0, 0.09),
                edge, edge.add(0.12, 0.08 * glint, -0.11));
        if (k.at(0)) {
            CueKit.Brush mote = k.flag("force") ? k.brush("adapt:insight_mote", "minecraft:end_rod").always()
                    : k.brush("adapt:insight_mote", "minecraft:end_rod");
            k.cone(mote, k.at(0, 0.6D, 0), Vec3.UP, 60.0D, 3, 0.03D, 0.06D);
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
        }
    }
}
