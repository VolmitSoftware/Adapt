package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Hunter leading Kinetics: Stooping Strike's column of blood the height of the fall driving into the creature, and
 * Run Through's spear streak through both creatures. Blood is the hunter's material on the action, the kinetics air
 * and impact colours mark the result.
 */
final class HunterKineticsCues {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int IMPACT = SkillMaterial.KINETICS_IMPACT.packed();
    static final int STRIKE_TICKS = 12;
    static final int THROUGH_TICKS = 8;
    /** Tallest column drawn, in blocks. */
    static final double MAX_COLUMN = 6.0D;
    private static final int DROP_TICKS = 3;
    private static final int COLUMN_FADE_FROM = 5;
    private static final double COLUMN_RADIUS = 0.3D;
    private static final double STREAK_RADIUS = 0.07D;
    private static final double RUN_IN = 1.2D;
    private static final double RUN_OUT = 0.8D;

    private HunterKineticsCues() {
    }

    static void register(CueSet cues) {
        cues.cue("stooping_strike", STRIKE_TICKS, HunterKineticsCues::stoopingStrike);
        cues.cue("run_through", THROUGH_TICKS, HunterKineticsCues::runThrough);
    }

    private static double in(int age, int ticks) {
        return Math.min(1.0D, (age + 1.0D) / ticks);
    }

    /**
     * Stooping Strike at the creature: a column of blood {@code fall} blocks tall (up to six) flashes down into it over
     * 3 ticks, an impact ring spreads on the ground where it lands, and the column fades. Flag {@code refund}: a puff of
     * wind and the pop of the charge coming back follow a moment later.
     */
    static void stoopingStrike(CueKit k) {
        Vec3 at = k.anchor();
        double height = Math.max(1.0D, Math.min(MAX_COLUMN, k.number("fall", 3.0D)));
        double drop = Shells.ease(in(k.age(), DROP_TICKS));
        double alpha = 0.8D * HunterArt.fadeAfter(k.age(), COLUMN_FADE_FROM, STRIKE_TICKS);
        if (alpha > 0.0D) {
            double low = height * (1.0D - drop);
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, at, COLUMN_RADIUS, low, height).tint(BLOOD).alpha(alpha));
            double ring = COLUMN_RADIUS + 0.9D * Shells.ease(in(k.age(), DROP_TICKS * 2));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.05D, 0.0D), ring, 0.0D, 0.06D).tint(IMPACT).alpha(alpha * 0.8D));
        }
        if (k.at(0)) {
            k.line(k.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), at.add(0.0D, height, 0.0D), at, (int) Math.round(height * 2.0D), Vec3.ZERO);
            k.scatter(k.brush("adapt:steel_spark", "minecraft:crit").tint(SkillMaterial.KINETICS_IMPACT), at, 6, 0.3D, 0.2D);
            k.sound("minecraft:entity.player.attack.knockback", 0.8D, 0.7D);
        }
        if (k.flag("refund") && k.at(DROP_TICKS + 1)) {
            k.scatter(k.brush("minecraft:cloud"), at.add(0.0D, 1.0D, 0.0D), 4, 0.3D, 0.05D);
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.3D, 1.4D);
        }
        if (k.flag("refund") && k.at(DROP_TICKS + 3)) {
            k.sound("minecraft:entity.item.pickup", 0.4D, 1.2D);
        }
    }

    /**
     * Run Through at the first creature: a spear streak of blood runs from just short of it along {@code direction}
     * through to the second creature at {@code to} and a little past, kinetics crit sparks fly off both ends, and the
     * trident bite sounds once per creature.
     */
    static void runThrough(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 to = k.vector("to", at.add(k.heading().multiply(3.0D)));
        Vec3 line = HunterArt.level(to.subtract(at), k.heading());
        if (k.at(0)) {
            Vec3 from = at.subtract(line.multiply(RUN_IN));
            MeshArt.streak(k, MeshArt.BAND, from, to.add(line.multiply(RUN_OUT)), STREAK_RADIUS, THROUGH_TICKS, BLOOD);
            k.scatter(k.brush("adapt:steel_spark", "minecraft:crit").tint(SkillMaterial.KINETICS_AIR), at, 4, 0.2D, 0.2D);
            k.sound("minecraft:item.trident.hit", 0.7D, 1.0D);
        }
        if (k.at(3)) {
            k.scatter(k.brush("adapt:steel_spark", "minecraft:crit").tint(SkillMaterial.KINETICS_AIR), to, 4, 0.2D, 0.2D);
            k.sound("minecraft:item.trident.hit", 0.5D, 1.4D);
        }
    }
}
