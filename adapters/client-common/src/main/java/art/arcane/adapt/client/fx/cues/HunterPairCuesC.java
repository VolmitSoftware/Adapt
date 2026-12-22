package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Hunter leading Axes: Deadfall's trap line and fallen trunk, Marking Throw's mark, Wild Turn's full spin. */
final class HunterPairCuesC {
    private static final int HIDE = SkillMaterial.HUNTER_HIDE.packed();
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    static final int FALL_TICKS = 20;
    static final int MARK_TICKS = 12;
    static final int TURN_TICKS = 10;
    /** Most logs a fallen trunk draws. */
    private static final int MAX_LOGS = 12;
    /** Edge of one fallen log, a little under a block so the row reads as logs, not a wall. */
    private static final double LOG = 0.8D;
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final Id OAK_LEAVES = Id.minecraft("oak_leaves");

    private HunterPairCuesC() {
    }

    static void register(CueSet cues) {
        cues.timed("deadfall", FALL_TICKS, HunterPairCuesC::deadfall);
        cues.cue("marking_throw", MARK_TICKS, HunterPairCuesC::markingThrow);
        cues.cue("wild_turn", TURN_TICKS, HunterPairCuesC::wildTurn);
    }

    /**
     * Deadfall at the stump. While the trunk tips: a hide-brown line darkens on the ground along {@code direction} for
     * {@code length} blocks, where the trunk will land, and wood splits once. Flag {@code impact}: the trunk lies flat
     * from the stump to {@code to} as a row of bark logs that holds for the pin and fades, with a puff of {@code log}
     * chips along it, {@code leaves} drifting down over the middle (more for more {@code hits}) and the door-breaking
     * slam.
     */
    static void deadfall(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", FALL_TICKS));
        if (k.flag("impact")) {
            fallen(k, ticks);
            return;
        }
        Vec3 along = HunterArt.level(k.vector("direction", k.heading()), k.heading());
        double length = Math.max(1, k.integer("length", 3));
        Vec3 stump = k.ground();
        double grown = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        Vec3 center = stump.add(along.multiply(0.5D + length * 0.5D)).add(0.0D, 0.02D, 0.0D);
        AxesArt.strip(k, 0, center, along, CueKit.side(along), length, 0.6D, HIDE, 0.5D * grown);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.9D, 0.7D);
        }
    }

    private static void fallen(CueKit k, int ticks) {
        Vec3 stump = k.ground();
        Vec3 to = k.vector("to", stump.add(k.heading()));
        Vec3 span = new Vec3(to.x() - stump.x(), 0.0D, to.z() - stump.z());
        int logs = Math.max(1, Math.min(MAX_LOGS, (int) Math.round(span.length())));
        Vec3 along = HunterArt.level(span, k.heading());
        Quat yaw = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) Math.atan2(along.x(), along.z()));
        double alpha = HunterArt.fadeAfter(k.age(), ticks - 6, ticks);
        for (int i = 0; i < logs && alpha > 0.0D; i++) {
            Vec3 floor = k.groundAt(stump.add(along.multiply(i + 1.0D)));
            k.mesh(i, WorldMeshes.box(floor.add(0.0D, LOG * 0.5D, 0.0D),
                    new Transform(Vec3.ZERO, yaw, new Vec3(LOG, LOG, 1.0D), Quat.IDENTITY)).tint(AxesArt.BARK).alpha(alpha));
        }
        if (k.at(0)) {
            Vec3 lift = new Vec3(0.0D, 0.06D, 0.0D);
            k.line(k.block(k.id("log", OAK_LOG)), stump.add(0.0D, 0.3D, 0.0D), to.add(0.0D, 0.3D, 0.0D), 3 * logs, lift);
            Vec3 middle = stump.add(along.multiply(logs * 0.5D)).add(0.0D, 1.5D, 0.0D);
            k.scatter(k.block(k.id("leaves", OAK_LEAVES)), middle, 4 + 2 * Math.max(0, k.integer("hits", 0)), 0.9D, 0.02D);
            k.sound("minecraft:entity.zombie.break_wooden_door", 0.8D, 0.8D);
        }
    }

    /**
     * Marking Throw where the axe struck: bark splinters spring back toward the thrower at {@code from}, a splash of red
     * dust sized by the Apex {@code stacks} it opened at, and the axe's scrape. Flag {@code trailed}: two blood drops
     * fall a moment later as the trail starts.
     */
    static void markingThrow(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at.subtract(k.heading()));
        Vec3 back = HunterArt.level(from.subtract(at), k.heading().multiply(-1.0D));
        int stacks = Math.max(1, k.integer("stacks", 3));
        AxesArt.splinters(k, 0, at, back, 3 + Math.min(3, stacks / 2), AxesArt.BARK, 0.15D, 0, 8, MARK_TICKS);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), at, 3 + stacks, 0.25D, 0.04D);
            k.sound("minecraft:item.axe.scrape", 0.8D, 0.8D);
        }
        if (k.at(3) && k.flag("trailed")) {
            k.scatter(k.brush("adapt:blood_drop", "minecraft:damage_indicator"), at, 2, 0.1D, 0.02D);
        }
    }

    /**
     * Wild Turn round the player's feet: a blood-red swing band runs the full circle at waist height out to
     * {@code radius} in the first 6 ticks, starting from {@code direction}, a ring of sweep flashes follows it and bark
     * chips scatter round the ring, more for more {@code hits}. A low sweep with a quiet ravager bite.
     */
    static void wildTurn(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 look = HunterArt.level(k.vector("direction", k.heading()), k.heading());
        Vec3 waist = k.ground().add(0.0D, 0.9D, 0.0D);
        double yaw = Math.toDegrees(Math.atan2(-look.x(), look.z()));
        AxesArt.swingBand(k, 0, BLOOD, 0.85D, waist, yaw, false, radius * 0.35D, radius, 359.0D, 0.0D, 1.0D, 0, 6);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.9D, 0.6D);
            k.sound("minecraft:entity.ravager.attack", 0.3D, 1.1D);
        }
        if (k.at(2)) {
            k.ring(k.brush("minecraft:sweep_attack"), waist, radius * 0.6D, 8, 0.0D, 0.0D);
            int hits = Math.max(1, k.integer("hits", 1));
            k.ring(k.block(OAK_LOG), waist, radius * 0.5D, Math.min(16, 4 + 2 * hits), 0.08D, 0.05D);
        }
    }
}
