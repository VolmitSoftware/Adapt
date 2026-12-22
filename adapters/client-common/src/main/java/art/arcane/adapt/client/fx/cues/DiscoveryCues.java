package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.Consumer;

/** Discovery's coded cues: short ink, glint and stamp marks for fired abilities, and sounds where a mark adds nothing. */
public final class DiscoveryCues {
    private static final Rgb INK = Rgb.of(0x1E2433);
    private static final Rgb GOLD = Rgb.of(0xE8C44A);
    private static final Rgb LORE = Rgb.of(0xC8A2FF);
    private static final Rgb INSIGHT = Rgb.of(0xA8E6F0);
    private static final int XP_GREEN = 0x9CF05A;
    /**
     * The mended tool in first person as {right, up, forward} from the camera: a third of the way up the handle, which
     * the game draws from about (0.56, -0.52, 0.72), and the head above it. The glint keeps to the tool's top edge.
     */
    static final Vec3 MEND_VIEW_GRIP = new Vec3(0.72D, -0.38D, 0.75D);
    static final Vec3 MEND_VIEW_HEAD = new Vec3(0.62D, -0.11D, 0.75D);
    private static final double MEND_STAR_VIEW = 0.035D;
    private static final double MEND_STAR_BODY = 0.1D;
    private static final double MEND_STREAK_WIDTH = 0.035D;
    private static final Id EDGE_RING = Shells.texture("edge_ring");

    private DiscoveryCues() {
    }

    public static void register(CueSet cues) {
        DiscoveryTravel.register(cues);
        DiscoveryPairCues.register(cues);
        DiscoveryHerbalismCues.register(cues);
        cues.cue("fold_out", 1, (CueKit k) -> sound(k, "minecraft:item.book.page_turn", 0.7D, 0.8D));
        cues.cue("mend_glint", 8, DiscoveryCues::mendGlint);
        cues.cue("waypoint", 1, (CueKit k) -> sound(k, "minecraft:item.lodestone_compass.lock", 0.6D, 1.4D));
        cues.cue("sense_pulse", 1, (CueKit k) -> sound(k, "minecraft:block.amethyst_block.chime", 0.22D, 1.9D));
        cues.cue("trade_pact", 1, (CueKit k) -> sound(k, "minecraft:entity.villager.celebrate", 0.8D, 1.0D));
        cues.cue("map_fizzle", 1, DiscoveryCues::mapFizzle);
        cues.cue("appraise", 12, DiscoveryCues::appraise);
        cues.cue("brushed_find", 2, DiscoveryCues::brushedFind);
        cues.cue("brush_stroke", 10, DiscoveryCues::brushStroke);
        cues.cue("drawn_line", 10, DiscoveryCues::drawnLine);
        cues.cue("ground_ripple", 14, DiscoveryCues::groundRipple);
        cues.cue("ink_line", 40, DiscoveryCues::inkLine);
        cues.cue("ink_splash", 10, DiscoveryCues::inkSplash);
        cues.cue("page_flutter", 12, DiscoveryCues::pageFlutter);
        cues.cue("lorekeeper", 12, DiscoveryCues::lorekeeper);
        cues.cue("parry", 8, DiscoveryCues::parry);
        cues.cue("xp_shield", 14, DiscoveryCues::xpShield);
        cues.cue("xp_clutch", 16, DiscoveryCues::xpClutch);
        cues.cue("unity_milestone", 16, DiscoveryCues::unityMilestone);
        cues.hard("study_strike", 5, DiscoveryCues::studyStrike);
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

    /**
     * A brass glint runs up the held tool while it mends, as far as the share of the damage repaired, and sparks cyan at
     * its end; a press that mends it fully sends a second glint after the first. Onlookers also see a brass streak
     * along the tool behind the glint. The press is a click that hit nothing, so on the mender's own client the tool
     * is lifted straight back instead of sinking out of view under the glint.
     */
    static void mendGlint(CueKit k) {
        int from = k.integer("from", 0);
        int to = k.integer("to", 0);
        double share = from <= 0 ? 1.0D : Math.max(0.15D, Math.min(1.0D, (from - to) / (double) from));
        MendTool tool = mendTool(k);
        Vec3 grip = tool.grip();
        Vec3 run = tool.head().subtract(grip).multiply(share);
        boolean ownView = tool.ownView();
        double half = ownView ? MEND_STAR_VIEW : MEND_STAR_BODY;
        double first = Shells.ease((k.age() + 1.0D) / 5.0D);
        DiscoveryArt.star(k, 0, grip.add(run.multiply(first)), half, DiscoveryArt.envelope(k.age(), 0, 2, 8, 3));
        if (to <= 0 && k.age() >= 4) {
            DiscoveryArt.star(k, 1, grip.add(run.multiply(Shells.ease((k.age() - 3.0D) / 4.0D))), half,
                    DiscoveryArt.envelope(k.age(), 4, 2, 8, 2));
        }
        if (!ownView && k.during(0, 5)) {
            Vec3 base = grip.subtract(k.anchor());
            MeshArt.taper(k, 2, GOLD.packed(), MEND_STREAK_WIDTH, DiscoveryArt.envelope(k.age(), 0, 1, 6, 2), base,
                    base.add(run.multiply(first * 0.5D)), base.add(run.multiply(first)));
        }
        if (k.at(5)) {
            CueKit.Brush spark = k.brush("adapt:insight_mote", "minecraft:end_rod").tint(SkillMaterial.DISCOVERY_GLINT);
            Vec3 end = grip.add(run);
            Vec3 along = run.normalize();
            double speed = ownView ? 0.006D : 0.02D;
            for (int i = 0; i < 3; i++) {
                k.point(spark, end, CueKit.turn(along, 120.0D * i).add(0.0D, 0.5D, 0.0D).normalize().multiply(speed));
            }
        }
        if (k.at(0)) {
            k.raiseHeldItem();
            k.sound("minecraft:entity.experience_orb.pickup", 0.28D, 1.4D);
        }
        if (k.at(7) && to <= 0) {
            k.sound("minecraft:block.amethyst_block.chime", 0.27D, 1.9D);
        }
    }

    /** Where the mended tool runs from grip to head, and whether that is the mender's own first-person view. */
    record MendTool(Vec3 grip, Vec3 head, boolean ownView) {
    }

    /**
     * For the mender in first person, the tool as the game draws it in the hand; for everyone else, from the hand of
     * the body to the tool head.
     */
    static MendTool mendTool(CueKit k) {
        CueKit.Camera camera = k.camera();
        if (k.firstPersonActor() && camera != null) {
            boolean rightHand = k.handSide(true).dot(camera.right()) >= 0.0D;
            return new MendTool(inView(camera, rightHand, MEND_VIEW_GRIP), inView(camera, rightHand, MEND_VIEW_HEAD), true);
        }
        Vec3 grip = k.anchor().add(0.0D, 0.75D, 0.0D).add(k.handSide(true).multiply(0.38D))
                .add(DiscoveryArt.facing(k).multiply(0.2D));
        return new MendTool(grip, k.toolHead(), false);
    }

    /** A point given as {right, up, forward} from the camera, the frame the game places a held item in. */
    static Vec3 inView(CueKit.Camera camera, boolean rightHand, Vec3 offset) {
        return camera.position().add(camera.right().multiply(rightHand ? offset.x() : -offset.x()))
                .add(camera.up().multiply(offset.y())).add(camera.forward().multiply(offset.z()));
    }

    /** The refusal sound the server names, with no mark. */
    private static void mapFizzle(CueKit k) {
        if (k.at(0)) {
            k.sound(k.id("sound", Id.minecraft("block.note_block.bass")), k.anchor(), 0.5D, k.number("pitch", 0.6D));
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
        TradeArt.chipsOut(k, 0, edge, heading.add(0.0D, 0.4D, 0.0D), k.id("block", Id.minecraft("suspicious_sand")),
                TradeArt.Chips.thrown(2 + stage, 0.08D), k.age(), 10);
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

    /**
     * One brass survey ring sweeps flat across the ground from the landing to the reach of the reveal, violet pinpricks
     * along its rim. It is public, so it says nothing about what the survey found.
     */
    static void groundRipple(CueKit k) {
        double reach = Math.max(0.6D, k.number("radius", 6.0D));
        double r = 0.5D + (reach - 0.5D) * Shells.ease((k.age() + 1.0D) / 11.0D);
        double alpha = 0.8D * Math.min(1.0D, (14.0D - k.age()) / 6.0D);
        Vec3 floor = k.ground().add(0.0D, 0.01D, 0.0D);
        k.mesh(0, WorldMeshes.disc(EDGE_RING, floor, Math.max(0.0D, r - 0.12D), r)
                .segments(Math.max(24, Math.min(96, (int) Math.round(r * 12.0D)))).repeat(Math.max(2, Math.round(r * 2.0D)))
                .tint(DiscoveryArt.BRASS).alpha(alpha));
        if (k.every(3) && k.age() < 9) {
            CueKit.Brush prick = k.brush("adapt:void_mote", "minecraft:portal").tint(SkillMaterial.RIFT_VIOLET);
            double turn = k.age() * 0.3D;
            for (int i = 0; i < 8; i++) {
                double angle = turn + Math.PI * 0.25D * i;
                k.point(prick, floor.add(Math.cos(angle) * r, 0.05D, Math.sin(angle) * r), Vec3.ZERO);
            }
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
        if (k.flag("added")) {
            DiscoveryArt.star(k, 1, k.at(x, 0.62D, 0.16D), 0.1D, DiscoveryArt.envelope(k.age(), 2, 3, k.lifetime(), 5));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.0D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.enchantment_table.use", 0.7D, 1.3D);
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

    /** Two raised edges catch a hit and split apart. */
    static void xpShield(CueKit k) {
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

    /**
     * The finishing blow on the studied weak point: a cyan lens ring snaps shut on the hit, then one pale steel cut
     * with a gold edge opens along the swing and is gone by tick 4.
     */
    static void studyStrike(CueKit k) {
        Vec3 hit = k.anchor();
        Vec3 swing = k.vector("direction", DiscoveryArt.facing(k));
        if (k.during(0, 1)) {
            double radius = 0.2D - 0.15D * Shells.ease((k.age() + 1.0D) / 2.0D);
            k.mesh(0, WorldMeshes.disc(TradeArt.BEZEL, hit, radius * 0.7D, radius).axis(swing).segments(24).repeat(2.0D)
                    .tint(DiscoveryArt.GLINT).alpha(0.9D));
        }
        if (k.at(1)) {
            MeshArt.slash(k, MeshArt.BAND, hit, swing, 0.45D, 70.0D, 0.05D, 3, SkillMaterial.SWORDS_STEEL.packed());
            MeshArt.slash(k, MeshArt.BAND, hit, swing, 0.47D, 70.0D, 0.015D, 3, SkillMaterial.SWORDS_GOLD.packed());
        }
        if (k.at(0)) {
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
