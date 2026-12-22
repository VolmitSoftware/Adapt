package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Ranged: the pavise flare a drawn bow's shield throws on a block, a return or the loosed critical
 * shot, and the fan of caught arrows leaving the shield. The shield's glass carries the action, the fletching the shot.
 */
final class BlockingRangedCues {
    static final int PAVISE_TICKS = 10;
    static final int QUIVER_TICKS = 12;
    private static final int GLASS = SkillMaterial.BLOCKING_GLASS.packed();
    private static final int FLETCHING = SkillMaterial.RANGED_FLETCHING.packed();
    private static final int LIGHT = SkillMaterial.RANGED_LIGHT.packed();
    private static final int STAGE_BLOCK = 0;
    private static final int STAGE_RETURN = 1;
    private static final int STAGE_VOLLEY = 1;
    private static final int MAX_FAN = 13;
    private static final double REACH = 2.4D;

    private BlockingRangedCues() {
    }

    static void register(CueSet cues) {
        cues.cue("pavise_draw", PAVISE_TICKS, BlockingRangedCues::paviseDraw);
        cues.cue("borrowed_quiver", QUIVER_TICKS, BlockingRangedCues::borrowedQuiver);
    }

    /**
     * Pavise Draw. A glass ring flares on the shield face under a clang and a bowstring creak. A returned shot also
     * throws a fletching streak straight out from the face; the loosed critical shot is a corkscrew of light along the aim.
     */
    static void paviseDraw(CueKit k) {
        Vec3 facing = facing(k);
        Vec3 face = BlockingCues.guardPoint(k, facing);
        int stage = (int) k.number("stage", STAGE_BLOCK);
        if (stage >= 2) {
            Vec3 aim = k.look();
            GearMeshes.swirl(k, 0, GearMeshes.SWIRL, FLETCHING, face.add(aim.multiply(0.4D + k.age() * 0.4D)), aim, 0.16D, 0.7D,
                    k.age() * 1.2D, GearMeshes.life(k, 1, 4));
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.3D);
                k.sound("minecraft:item.crossbow.loading_end", 0.4D, 1.3D);
            }
            return;
        }
        double share = GearMeshes.window(k, 0, 7);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, GLASS, face.add(facing.multiply(0.05D)), facing, 0.06D + 0.12D * share,
                0.2D + 0.22D * share, 0.0D, GearMeshes.flare(share));
        if (stage == STAGE_RETURN) {
            GearMeshes.streak(k, 1, GearMeshes.STRAND, FLETCHING, face, face.add(facing.multiply(REACH)), 0.06D, 0, 5);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
            k.sound("minecraft:item.crossbow.loading_middle", 0.5D, 1.2D);
        }
    }

    /**
     * Borrowed Quiver. A caught arrow flashes a glint on the shield face. The volley leaves the face as one strand per
     * arrow, each at its own angle across the fan, with a second arrow sound layered under the first.
     */
    static void borrowedQuiver(CueKit k) {
        Vec3 facing = facing(k);
        Vec3 face = BlockingCues.guardPoint(k, facing);
        int stage = (int) k.number("stage", STAGE_BLOCK);
        if (stage != STAGE_VOLLEY) {
            GearMeshes.glint(k, 0, LIGHT, face, 0.18D, 0, 5);
            if (k.at(0)) {
                k.sound("minecraft:entity.arrow.hit", 0.5D, 1.3D);
            }
            return;
        }
        int arrows = Math.max(1, Math.min(MAX_FAN, (int) k.number("arrows", 1.0D) + 1));
        double fan = Math.toRadians(k.number("fan", 20.0D));
        Vec3 aim = k.look();
        Vec3 side = CueKit.side(CueKit.flat(aim).lengthSquared() > 1.0E-6D ? CueKit.flat(aim).normalize() : facing);
        for (int i = 0; i < arrows; i++) {
            double spread = arrows == 1 ? 0.0D : (i / (double) (arrows - 1) - 0.5D) * fan;
            Vec3 heading = aim.multiply(Math.cos(spread)).add(side.multiply(Math.sin(spread)));
            GearMeshes.streak(k, i, GearMeshes.STRAND, i % 2 == 0 ? FLETCHING : LIGHT, face, face.add(heading.multiply(REACH)),
                    0.05D, i / 4, 6);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.arrow.shoot", 0.8D, 1.0D);
            k.sound("minecraft:entity.arrow.shoot", 0.6D, 1.4D);
        }
    }

    private static Vec3 facing(CueKit k) {
        Vec3 direction = k.vector("direction", null);
        Vec3 level = direction == null ? Vec3.ZERO : CueKit.flat(direction);
        return level.lengthSquared() > 1.0E-6D ? level.normalize() : k.heading();
    }
}
