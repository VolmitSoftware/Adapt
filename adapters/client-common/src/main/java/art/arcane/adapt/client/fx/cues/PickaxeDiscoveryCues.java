package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Discovery abilities: Deep Survey's glint ring sweeping out with each scan, Mineral Notes' turning
 * page and far ring, and Cave Map's ring spreading from the break. Discovery's glint marks what is found and the
 * pickaxe's stone stays under it.
 */
final class PickaxeDiscoveryCues {
    static final int DEEP_SURVEY_TICKS = 24;
    static final int MINERAL_NOTES_TICKS = 20;
    static final int CAVE_MAP_TICKS = 16;
    private static final double MAX_SHOWN_RING = 24.0D;
    private static final double RING_WIDTH = 0.7D;
    private static final double GROUND_LIFT = 0.1D;
    private static final double PAGE_LIFT = 1.1D;
    private static final double PAGE_RADIUS = 0.3D;
    private static final double PAGE_GROWTH = 0.3D;

    private PickaxeDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("deep_survey", DEEP_SURVEY_TICKS, PickaxeDiscoveryCues::deepSurvey);
        cues.cue("mineral_notes", MINERAL_NOTES_TICKS, PickaxeDiscoveryCues::mineralNotes);
        cues.cue("cave_map", CAVE_MAP_TICKS, PickaxeDiscoveryCues::caveMap);
    }

    /** A teal ring sweeps out over the rock to the survey's reach, with a second chime when something was found. */
    static void deepSurvey(CueKit k) {
        double reach = Math.min(MAX_SHOWN_RING, Math.max(2.0D, k.number("radius", MAX_SHOWN_RING)));
        Looks.wave(k, 0, ground(k), 0.5D, reach, SkillMaterial.DISCOVERY_GLINT.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.spyglass.use", 0.6D, 1.2D);
        }
        if (k.at(10) && k.integer("found", 0) > 0) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
        }
    }

    /** A step turns a page over a small brass bezel; a scan sends a brass ring out to the extended reach. */
    static void mineralNotes(CueKit k) {
        double reach = k.number("reach", 0.0D);
        if (reach > 0.0D) {
            Looks.wave(k, 0, ground(k), 0.5D, Math.min(MAX_SHOWN_RING, reach), SkillMaterial.DISCOVERY_BRASS.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 0.8D);
            }
            return;
        }
        double share = Math.min(1.0D, Math.max(0.0D, k.integer("percent", 0) / 100.0D));
        TradeArt.bezel(k, 0, k.anchor().add(0.0D, PAGE_LIFT, 0.0D), PAGE_RADIUS + PAGE_GROWTH * share, k.age() * 0.15D,
                Looks.strength(k, 3.0D, 6.0D), SkillMaterial.DISCOVERY_BRASS.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, k.flag("studied") ? 1.3D : 1.0D);
        }
    }

    /** A ring spreads from the breakthrough to the map's edge as the outlines appear, with a soft amethyst step. */
    static void caveMap(CueKit k) {
        double reach = Math.min(MAX_SHOWN_RING, Math.max(2.0D, k.number("radius", MAX_SHOWN_RING)));
        int fade = Math.max(1, k.integer("fade", 10));
        double spread = Shells.ease((k.age() + 1.0D) / fade);
        Looks.wave(k, 0, ground(k), Math.max(0.5D, reach * spread), RING_WIDTH, Looks.strength(k, 2.0D, 6.0D),
                SkillMaterial.DISCOVERY_GLINT.packed());
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_cluster.step", 0.7D, 1.2D);
        }
    }

    private static Vec3 ground(CueKit k) {
        return k.anchor().add(0.0D, GROUND_LIFT, 0.0D);
    }
}
