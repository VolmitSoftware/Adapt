package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Hunter: a leaf and blood swirl at the chest when a frenzy feeds you, a vine
 * tuft at the tether's anchor with a thread of leaf dust to the quarry, and a red pulse at the stomach while the food
 * wound drives the frenzy.
 */
final class HerbalismHunterCues {
    private static final int VIGOR_TICKS = 12;
    private static final int IVY_TICKS = 200;
    private static final int HUNGER_TICKS = 200;
    private static final double CHEST = 1.1D;
    private static final double STOMACH = 0.9D;
    private static final int TUFT_LEAVES = 6;
    private static final int THREAD_PERIOD = 4;

    private HerbalismHunterCues() {
    }

    static void register(CueSet cues) {
        cues.cue("wild_vigor", VIGOR_TICKS, HerbalismHunterCues::wildVigor);
        cues.timed("leash_ivy", IVY_TICKS, HerbalismHunterCues::leashIvy);
        cues.timed("hollow_hunger", HUNGER_TICKS, HerbalismHunterCues::hollowHunger);
    }

    /** Two leaf cards, one green and one blood red, circle the chest once and close in as the meal lands. */
    static void wildVigor(CueKit k) {
        double turn = k.progress() * Math.PI * 2.0D;
        double radius = 0.45D * (1.0D - 0.6D * k.progress());
        double fade = k.envelope(2, 5);
        Vec3 chest = k.anchor().add(0.0D, CHEST, 0.0D);
        for (int side = 0; side < 2; side++) {
            double angle = turn + side * Math.PI;
            Vec3 at = chest.add(Math.cos(angle) * radius, 0.1D * Math.sin(turn), Math.sin(angle) * radius);
            Vec3 across = new Vec3(-Math.sin(angle), 0.0D, Math.cos(angle));
            int tint = (side == 0 ? SkillMaterial.HERBALISM_LEAF : SkillMaterial.HUNTER_BLOOD).packed();
            k.mesh(side, HerbalismArt.leaf(at, Vec3.UP, across, 0.18D, tint, 0.85D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.eat", 0.35D, 1.1D);
        }
    }

    /**
     * Binding: a tuft of vine leaves opens at the anchor and a thread of leaf dust runs to the quarry every few ticks.
     * Ending: the leaves fall off the tuft and the vine snaps.
     */
    static void leashIvy(CueKit k) {
        boolean end = k.flag("end");
        double open = end ? 1.0D - Shells.ease(k.progress()) : Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        double fade = k.envelope(3, 5);
        Vec3 base = k.anchor().add(0.0D, CueKit.GROUND_LIFT, 0.0D);
        for (int leaf = 0; leaf < TUFT_LEAVES; leaf++) {
            double angle = leaf * Math.PI * 2.0D / TUFT_LEAVES;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 tilt = out.multiply(0.5D).add(Vec3.UP).normalize();
            Vec3 at = end ? base.add(out.multiply(0.3D * k.progress())).add(0.0D, -0.1D * k.progress(), 0.0D) : base;
            int tint = (leaf % 2 == 0 ? SkillMaterial.HERBALISM_LEAF : SkillMaterial.HERBALISM_ROOT).packed();
            k.mesh(leaf, HerbalismArt.leaf(at, tilt, CueKit.side(out), 0.45D * Math.max(0.1D, open), tint, 0.9D * fade));
        }
        Vec3 quarry = k.entity("quarry");
        if (!end && quarry != null && k.every(THREAD_PERIOD)) {
            k.line(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), base.add(0.0D, 0.4D, 0.0D), quarry.add(0.0D, 0.8D, 0.0D), 8, Vec3.ZERO);
        }
        if (k.at(0)) {
            k.sound(end ? "minecraft:block.vine.break" : "minecraft:block.vine.place", 0.7D, 1.0D);
        }
    }

    /** A blood red band beats round the stomach while the empty bar is what drives the frenzy. */
    static void hollowHunger(CueKit k) {
        double beat = 0.5D + 0.5D * Math.cos(k.age() * Math.PI * 2.0D / 20.0D);
        double fade = k.envelope(3, 6);
        double share = Math.max(0.2D, Math.min(1.0D, k.number("share", 0.5D)));
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, STOMACH, 0.0D),
                0.38D + 0.04D * beat, 0.0D, 0.06D).tint(SkillMaterial.HUNTER_BLOOD.packed()).alpha((0.25D + 0.35D * beat) * share * fade));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.burp", 0.25D, 0.7D);
        }
    }
}
