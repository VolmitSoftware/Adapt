package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Axes leads with Blocking: Axe and Board, Bulwark Rush and Splinter Guard. */
final class AxesPairCuesD {
    static final int MAX_CLINGING = 8;
    private static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    private static final Vec3 CHIP = new Vec3(0.09D, 0.05D, 0.16D);
    private static final Id DIRT = Id.minecraft("dirt");
    private static final double FRONTAL = 60.0D;

    private AxesPairCuesD() {
    }

    static void register(CueSet cues) {
        cues.timed("axe_and_board", 60, AxesPairCuesD::axeAndBoard);
        cues.timed("bulwark_rush", 14, AxesPairCuesD::bulwarkRush);
        cues.cue("splinter_guard", 10, AxesPairCuesD::splinterGuard);
    }

    /**
     * Axe and Board. While a store is held: bark chips stuck in the off-hand shield face, more of them the closer
     * {@code stored} is to {@code cap}. With flag {@code release}: the swing throws a fan of bark chips across
     * {@code span} degrees ahead, wider with more {@code struck}, over a slate band at the swing's height; the shield
     * block rings and a heavy axe hit follows two ticks later.
     */
    static void axeAndBoard(CueKit k) {
        double stored = Math.max(0.0D, k.number("stored", 0.0D));
        double cap = Math.max(1.0D, k.number("cap", 20.0D));
        if (k.flag("release")) {
            release(k, Math.max(10.0D, Math.min(360.0D, k.number("span", 90.0D))), Math.max(1, k.integer("struck", 1)), stored / cap);
            return;
        }
        Vec3 shield = k.shieldPoint(false);
        Vec3 facing = GearMeshes.unit(CueKit.flat(k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = CueKit.side(facing);
        int chips = Math.max(1, Math.min(MAX_CLINGING, (int) Math.round(MAX_CLINGING * Math.min(1.0D, stored / cap))));
        double alpha = k.envelope(3, 6) * k.firstPersonFade(shield);
        for (int i = 0; i < chips; i++) {
            double turn = Math.PI * 2.0D * i / MAX_CLINGING;
            double reach = 0.1D + 0.12D * ((i % 3) / 2.0D);
            Vec3 at = shield.add(facing.multiply(0.06D)).add(side.multiply(Math.cos(turn) * reach)).add(0.0D, Math.sin(turn) * reach * 1.4D, 0.0D);
            Quat lean = Quat.axisAngle((float) side.x(), (float) side.y(), (float) side.z(), (float) (0.4D + 0.2D * (i % 2)));
            k.mesh(i, WorldMeshes.piece(at, FxPiece.SHARD, new Transform(Vec3.ZERO, lean, CHIP, Quat.IDENTITY))
                    .tint(AxesArt.BARK).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.hit", 0.5D, 1.3D);
        }
    }

    private static void release(CueKit k, double span, int struck, double fullness) {
        Vec3 forward = GearMeshes.unit(CueKit.flat(k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = CueKit.side(forward);
        Vec3 bite = k.anchor().add(0.0D, 1.0D, 0.0D).add(forward.multiply(0.5D));
        double half = Math.toRadians(span / 2.0D);
        int lanes = Math.max(3, Math.min(7, 2 + struck));
        for (int lane = 0; lane < lanes; lane++) {
            double turn = -half + 2.0D * half * lane / (lanes - 1);
            Vec3 out = forward.multiply(Math.cos(turn)).add(side.multiply(Math.sin(turn)));
            AxesArt.splinters(k, lane * 3, bite, out.add(0.0D, 0.2D, 0.0D), 2 + (int) Math.round(fullness), AxesArt.BARK,
                    0.3D + 0.2D * fullness, 0, 8, 14);
        }
        double share = GearMeshes.window(k, 0, 6);
        if (share >= 0.0D) {
            double middle = GearMeshes.angle(Vec3.UP, forward);
            double radius = 0.8D + 1.4D * share;
            k.mesh(30, WorldMeshes.arc(MeshArt.BAND, k.anchor().add(0.0D, 1.0D, 0.0D), radius - 0.15D, radius, middle - half,
                    middle + half).segments(24).tint(SLATE).alpha(GearMeshes.flare(share) * 0.7D * k.firstPersonFade(bite)));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 0.9D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.player.attack.strong", 1.0D, 0.7D);
        }
    }

    /**
     * Bulwark Rush. The run, for {@code ticks} along {@code direction}: dust of the {@code ground} block kicks up behind
     * the feet each tick while a slate arc on the ground ahead marks the guarded cone, with a ravager step to start.
     * Flag {@code spark}: sparks off the shield at {@code contact}, away from the hit's source {@code from}, with the
     * shield block. Flag {@code end}: a cone of bark chips thrown ahead and a deep wooden thud, plus a strong hit when
     * {@code hit} landed.
     */
    static void bulwarkRush(CueKit k) {
        Vec3 heading = GearMeshes.unit(CueKit.flat(k.vector("direction", k.heading())), new Vec3(0.0D, 0.0D, 1.0D));
        if (k.flag("spark")) {
            Vec3 contact = k.vector("contact", k.shieldPoint(false));
            Vec3 away = GearMeshes.unit(contact.subtract(k.vector("from", contact.subtract(heading))), heading.multiply(-1.0D));
            if (k.at(0)) {
                k.cone(k.brush("adapt:guard_spark", "minecraft:crit").tint(SkillMaterial.BLOCKING_SLATE), contact, away, 40.0D, 6, 0.08D, 0.2D);
                k.sound("minecraft:item.shield.block", 0.9D, 1.1D);
            }
            return;
        }
        if (k.flag("end")) {
            Vec3 chest = k.anchor().add(0.0D, 1.0D, 0.0D).add(heading.multiply(0.6D));
            AxesArt.splinters(k, 0, chest, heading.add(0.0D, 0.25D, 0.0D), 6, AxesArt.BARK, 0.4D, 0, 8, 14);
            if (k.at(0)) {
                k.sound("minecraft:block.wood.break", 1.0D, 0.5D);
                if (k.flag("hit")) {
                    k.sound("minecraft:entity.player.attack.strong", 0.9D, 0.8D);
                }
            }
            return;
        }
        int ticks = Math.max(1, k.integer("ticks", 8));
        Id ground = k.id("ground", DIRT);
        Vec3 floor = k.ground();
        if (k.age() < ticks) {
            Vec3 heel = floor.subtract(heading.multiply(0.4D));
            k.point(k.block(ground), heel.add(CueKit.side(heading).multiply(0.15D)), heading.multiply(-0.06D).add(0.0D, 0.1D, 0.0D));
            k.point(k.block(ground), heel.subtract(CueKit.side(heading).multiply(0.15D)), heading.multiply(-0.06D).add(0.0D, 0.08D, 0.0D));
        }
        double middle = GearMeshes.angle(Vec3.UP, heading);
        double half = Math.toRadians(FRONTAL);
        double alpha = 0.6D * k.envelope(2, 6);
        k.mesh(0, WorldMeshes.arc(MeshArt.BAND, floor.add(heading.multiply(0.2D)).add(0.0D, 0.03D, 0.0D), 0.9D, 1.1D,
                middle - half, middle + half).segments(16).tint(SLATE).alpha(alpha));
        if (k.at(0)) {
            k.sound("minecraft:entity.ravager.step", 0.9D, 0.8D);
        }
    }

    /**
     * Splinter Guard on the defender: bright amber splinters burst from the off-hand shield rim toward the attacker's
     * {@code contact} point and a slate ring flashes round the rim; a few chips strike the attacker at a size set by its
     * {@code height}. The shield block and a high anvil land sound.
     */
    static void splinterGuard(CueKit k) {
        Vec3 shield = k.shieldPoint(false);
        Vec3 contact = k.vector("contact", shield.add(CueKit.flat(k.look()).multiply(1.5D)));
        double height = Math.max(0.5D, Math.min(4.0D, k.number("height", 1.8D)));
        Vec3 toward = GearMeshes.unit(contact.subtract(shield), CueKit.flat(k.look()));
        AxesArt.splinters(k, 0, shield, toward.add(0.0D, 0.15D, 0.0D), 6, AxesArt.AMBER, 0.35D, 0, 5, 10);
        double share = GearMeshes.window(k, 0, 5);
        if (share >= 0.0D) {
            k.mesh(8, WorldMeshes.disc(MeshArt.BAND, shield.add(toward.multiply(0.05D)), 0.3D, 0.36D).axis(toward).segments(20)
                    .tint(SLATE).alpha(GearMeshes.flare(share) * k.firstPersonFade(shield)));
        }
        if (k.at(1)) {
            k.scatter(k.brush("adapt:woodchip", "minecraft:crit"), contact, 3 + (int) Math.round(height), 0.08D * height, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 1.0D, 1.0D);
            k.sound("minecraft:block.anvil.land", 0.4D, 1.8D);
        }
    }
}
