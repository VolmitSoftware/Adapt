package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import static art.arcane.adapt.client.fx.cues.StealthCues.smoke;

/**
 * Stealth leading Blocking: smoke carries the action, Blocking's glass and slate mark the result. Bulwark Double's ward
 * pane and the smoke thread of a returned shot, Blindside Bash's ring of smoke at knee height, Shadow Guard's silver rim
 * and the pane that shatters toward the attacker.
 */
final class StealthBlockingCues {
    static final int DOUBLE_TICKS = 10;
    static final int BASH_TICKS = 14;
    static final int GUARD_TICKS = 12;
    static final int PANE_TICKS = 4;
    private static final int WARD = SkillMaterial.BLOCKING_GLASS.packed();
    private static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    private static final int SILVER = StealthArt.mix(SkillMaterial.BLOCKING_GLASS, SkillMaterial.STEALTH_WOOL, 0.6D);
    private static final double THREAD_REACH = 20.0D;
    private static final double RING_GROW_TICKS = 6.0D;
    private static final double KNEE = 0.45D;

    private StealthBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bulwark_double", DOUBLE_TICKS, StealthBlockingCues::bulwarkDouble);
        cues.cue("blindside_bash", BASH_TICKS, StealthBlockingCues::blindsideBash);
        cues.cue("shadow_guard", GUARD_TICKS, StealthBlockingCues::shadowGuard);
    }

    /**
     * Bulwark Double: a pane of ward glass in a slate frame flashes in front of the decoy on the side the blow came
     * from, and a returned shot leaves a thin thread of smoke from the decoy toward its shooter.
     */
    static void bulwarkDouble(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 to = k.vector("to", null);
        Vec3 along = to == null ? Vec3.ZERO : to.subtract(at);
        Vec3 out = CueKit.flat(along).lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : CueKit.flat(along).normalize();
        int age = k.age();
        if (age < PANE_TICKS) {
            Vec3 face = at.add(out.multiply(0.5D));
            double alpha = 0.7D * (1.0D - age / (double) PANE_TICKS);
            k.mesh(0, StealthArt.pane(TradeArt.blockTexture(StealthArt.WARD_GLASS), face, out, 0.3D, 0.4D).tint(WARD).alpha(alpha));
            k.mesh(1, StealthArt.pane(StealthArt.VEIL, face.subtract(out.multiply(0.01D)), out, 0.34D, 0.44D).tint(SLATE).alpha(alpha));
        }
        if (k.flag("shot") && along.lengthSquared() > 1.0E-6D) {
            double reach = Math.min(THREAD_REACH, along.length());
            double alpha = 0.5D * k.envelope(2, 6);
            StealthArt.tongue(k, 2, at, along, reach, 0.0D, 0.08D, StealthArt.SMOKE, alpha);
        }
        if (k.at(0)) {
            if (!k.flag("shot")) {
                k.scatter(k.brush("minecraft:crit").tint(SkillMaterial.BLOCKING_SLATE), at.add(out.multiply(0.5D)), 3, 0.08D, 0.04D);
            }
            k.sound(Id.minecraft("item.shield.block"), at, 0.65D, 1.2D);
        }
    }

    /**
     * Blindside Bash: a ring of smoke at knee height opens round the target to the blind radius in six ticks and fades,
     * iron-coloured sparks leave the struck body, and one deep thud sounds.
     */
    static void blindsideBash(CueKit k) {
        Vec3 tracked = k.entity("target");
        Vec3 feet = tracked == null ? k.anchor() : tracked;
        double reach = Math.max(1.0D, k.number("radius", 3.0D));
        int age = k.age();
        double grown = reach * Shells.ease(Math.min(1.0D, (age + 1.0D) / RING_GROW_TICKS));
        double alpha = 0.7D * k.envelope(3, 6);
        Vec3 knee = feet.add(0.0D, KNEE, 0.0D);
        double spin = age * 40.0D;
        StealthArt.curl(k, 0, knee, grown, spin, 360.0D, 0.2D, StealthArt.SMOKE, alpha);
        StealthArt.curl(k, 1, knee, grown * 0.9D, spin + 30.0D, 360.0D, 0.1D, StealthArt.SMOKE_DARK, 0.6D * alpha);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:crit").tint(SkillMaterial.BLOCKING_SLATE),
                    feet.add(0.0D, k.number("height", 1.8D) * 0.6D, 0.0D), 6, 0.3D, 0.12D);
            smoke(k, knee, 2);
            k.sound(Id.minecraft("item.shield.block"), feet, 0.9D, 0.55D);
        }
    }

    /**
     * Shadow Guard, charged: three thin silver rims ripple up the ghost armor and fade. Fired: a ward pane in a slate
     * frame takes the blow on the attacker's side, cracks on tick 2 and breaks on tick 4 into shards that fall away from
     * the attacker, and the veil drops in a puff of smoke.
     */
    static void shadowGuard(CueKit k) {
        if (k.flag("charge")) {
            rim(k);
            return;
        }
        Vec3 at = k.anchor();
        Vec3 dir = CueKit.flat(k.vector("dir", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 away = dir.lengthSquared() < 1.0E-9D ? new Vec3(0.0D, 0.0D, 1.0D) : dir.normalize();
        Vec3 facing = away.multiply(-1.0D);
        int age = k.age();
        if (age < PANE_TICKS) {
            double alpha = 0.7D * (k.firstPersonActor() ? k.nearCamera(at) : 1.0D);
            k.mesh(0, StealthArt.pane(TradeArt.blockTexture(StealthArt.WARD_GLASS), at, facing, 0.275D, 0.35D).tint(WARD)
                    .alpha(alpha));
            k.mesh(1, StealthArt.pane(StealthArt.VEIL, at.add(away.multiply(0.01D)), facing, 0.325D, 0.4D).tint(SLATE)
                    .alpha(alpha));
            if (age >= 2) {
                k.mesh(2, StealthArt.pane(StealthArt.CRACK, at.add(facing.multiply(0.01D)), facing, 0.25D, 0.32D).alpha(alpha));
            }
        }
        Vec3 floor = k.groundAt(at);
        StealthArt.pieces(k, 3, at, away.add(0.0D, 0.2D, 0.0D), StealthArt.WARD_GLASS, 5, 0.05D, 0.06D,
                floor == null ? at.y() - 1.1D : floor.y(), age - PANE_TICKS, 8);
        if (k.at(0)) {
            k.sound(Id.minecraft("item.shield.block"), at, 0.5D, 1.25D);
        }
        if (k.at(PANE_TICKS)) {
            smoke(k, at.add(0.0D, -0.45D, 0.0D), 2);
        }
    }

    private static void rim(CueKit k) {
        Vec3 at = k.anchor();
        int age = k.age();
        double alpha = 0.45D * k.envelope(3, 6);
        double spread = Shells.ease(Math.min(1.0D, (age + 1.0D) / RING_GROW_TICKS));
        for (int ring = 0; ring < 3; ring++) {
            Vec3 level = at.add(0.0D, (ring - 1) * 0.5D * spread, 0.0D);
            double near = k.firstPersonActor() ? k.nearCamera(level) : 1.0D;
            k.mesh(ring, WorldMeshes.disc(MeshArt.BAND, level, 0.42D, 0.46D).segments(24).tint(SILVER).alpha(alpha * near));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("item.armor.equip_iron"), at, 0.3D, 1.5D);
        }
    }
}
