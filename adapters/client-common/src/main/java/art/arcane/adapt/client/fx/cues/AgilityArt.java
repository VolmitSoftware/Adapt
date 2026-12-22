package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Agility's shared shapes: floor-dust tongues kicked off a foot, leather scuff cards and flat cards on a face. */
final class AgilityArt {
    static final Id SOLID = MeshArt.BAND;
    static final Id STREAK = Shells.texture("streak");
    static final Id STAR = Shells.texture("star");
    static final int AIR = SkillMaterial.AGILITY_AIR.packed();
    static final int LEATHER = SkillMaterial.AGILITY_LEATHER.packed();
    static final Id STONE = Id.minecraft("stone");
    static final double CHIP_HALF_WIDTH = 0.04D;
    private static final double CHIP_GRAVITY = 0.04D;

    private AgilityArt() {
    }

    /** Level unit of {@code vector}, else {@code fallback}. */
    static Vec3 flatUnit(Vec3 vector, Vec3 fallback) {
        Vec3 flat = CueKit.flat(vector);
        return flat.lengthSquared() < 1.0E-6D ? fallback : flat.normalize();
    }

    /** 1 before {@code from}, falling linearly to 0 at {@code to}. */
    static double fade(int age, int from, int to) {
        if (age <= from) {
            return 1.0D;
        }
        return Math.max(0.0D, 1.0D - (double) (age - from) / Math.max(1, to - from));
    }

    /**
     * A low tongue of floor dust lifting off {@code root} and trailing {@code length} along {@code back}, its tail
     * {@code rise} above the root, drawn in {@code floor}'s own texture.
     */
    static WorldMeshes.Mesh tongue(Id floor, Vec3 root, Vec3 back, double length, double width, double rise, double alpha) {
        Vec3 along = flatUnit(back, new Vec3(0.0D, 0.0D, -1.0D)).multiply(length);
        Vec3[] points = {Vec3.ZERO, along.multiply(0.33D).add(0.0D, rise * 0.2D, 0.0D),
                along.multiply(0.66D).add(0.0D, rise * 0.6D, 0.0D), along.add(0.0D, rise, 0.0D)};
        return WorldMeshes.ribbon(TradeArt.blockTexture(floor == null ? STONE : floor), root, points,
                new double[]{0.001D, width, width * 0.8D, 0.001D}).tint(0xFFFFFF).alpha(alpha);
    }

    /** A card lying flat, {@code length} along {@code along} and {@code halfWidth} either side of it. */
    static WorldMeshes.Mesh flat(Id texture, Vec3 center, Vec3 along, double length, double halfWidth) {
        Vec3 axis = flatUnit(along, new Vec3(0.0D, 0.0D, 1.0D));
        return card(texture, center, axis, CueKit.side(axis), length, halfWidth);
    }

    /** A card centred on {@code center}, {@code length} along {@code axis} and {@code halfWidth} either side along {@code across}. */
    static WorldMeshes.Mesh card(Id texture, Vec3 center, Vec3 axis, Vec3 across, double length, double halfWidth) {
        return WorldMeshes.card(texture, center, new double[]{halfWidth, halfWidth}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(axis).across(across);
    }

    /** A leather scuff mark laid on the floor under {@code at}, held at full strength {@code alpha}. */
    static void scuff(CueKit k, int slot, Vec3 at, Vec3 along, double length, double width, double alpha) {
        Vec3 floor = k.groundAt(at);
        k.mesh(slot, flat(SOLID, floor == null ? at : floor, along, length, width * 0.5D).tint(LEATHER).alpha(alpha));
    }

    /** A leather scuff mark that stays where it was laid for {@code ticks}, fading out as it goes. */
    static void scuffMark(CueKit k, Vec3 at, Vec3 along, double length, double width, int ticks) {
        Vec3 floor = k.groundAt(at);
        Vec3 spot = floor == null ? at : floor;
        k.flourish(ticks, (int age) -> flat(SOLID, spot, along, length, width * 0.5D).tint(LEATHER)
                .alpha(fade(age, 0, ticks)));
    }

    /**
     * A chip of {@code block} leaving a wall at {@code from}, {@code speed} a tick out along {@code normal}, then falling
     * down the face and shrinking away over its last four ticks.
     */
    static void faceChip(CueKit k, Id block, Vec3 from, Vec3 normal, double speed, int ticks) {
        Id texture = TradeArt.blockTexture(block == null ? STONE : block);
        double spin = k.random().nextDouble() * Math.PI;
        k.flourish(ticks, (int age) -> {
            Vec3 at = from.add(normal.multiply(speed * age)).add(0.0D, -0.5D * CHIP_GRAVITY * age * age, 0.0D);
            double size = 2.0D * CHIP_HALF_WIDTH * fade(age, ticks - 4, ticks);
            return WorldMeshes.sprite(texture, at, size, size).turn(spin + age * 0.4D).tint(0xFFFFFF);
        });
    }

    /** A floor-dust tongue kicked off {@code root} that stays where it was kicked for {@code ticks}, fading. */
    static void kick(CueKit k, Id floor, Vec3 root, Vec3 back, double length, double width, double rise, int ticks) {
        k.flourish(ticks, (int age) -> tongue(floor, root, back, length * (0.6D + 0.4D * Math.min(1.0D, (age + 1) / 2.0D)), width,
                rise, 0.6D * fade(age, 1, ticks)));
    }
}
