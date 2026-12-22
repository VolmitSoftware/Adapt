package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Nether: black petals and soul wisps bursting from a body as wither roses
 * ring it, vines racing up or down in a warped or crimson spiral, and a low line of flame skittering over the plants
 * from one mob to the next.
 */
final class HerbalismNetherCues {
    private static final int GARDEN_TICKS = 24;
    private static final int ASCENT_TICKS = 20;
    private static final int KINDLE_TICKS = 10;
    private static final Id ROSE = Id.minecraft("wither_rose");
    private static final Id WARPED_VINES = Id.minecraft("twisting_vines");
    private static final Id CRIMSON_VINES = Id.minecraft("weeping_vines");

    private HerbalismNetherCues() {
    }

    static void register(CueSet cues) {
        cues.cue("wither_garden", GARDEN_TICKS, HerbalismNetherCues::witherGarden);
        cues.cue("twisting_ascent", ASCENT_TICKS, HerbalismNetherCues::twistingAscent);
        cues.cue("kindling_field", KINDLE_TICKS, HerbalismNetherCues::kindlingField);
    }

    /**
     * A dark band opens on the ground where the roses grow, petals and soul wisps lift off the body, and an ash ring
     * runs out to the edge of the patch. Later links of a chain are lower and quieter.
     */
    static void witherGarden(CueKit k) {
        Vec3 at = k.anchor();
        int chain = Math.max(1, k.integer("chain", 1));
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 8.0D));
        double fade = k.envelope(3, 8) * k.firstPersonFade(at);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.05D, 0.0D), 0.4D + 1.6D * open, -0.03D, 0.03D)
                .axis(Vec3.UP).tint(SkillMaterial.NETHER_SOUL.packed()).alpha(0.5D * fade / chain));
        if (k.at(0)) {
            k.scatter(k.block(ROSE), at.add(0.0D, 0.5D, 0.0D), Math.max(4, 12 / chain), 0.3D, 0.06D);
            k.scatter(k.brush("minecraft:soul"), at.add(0.0D, 0.3D, 0.0D), 6, 0.4D, 0.03D);
            k.ring(k.brush("minecraft:ash"), at.add(0.0D, 0.1D, 0.0D), 1.6D, 14, 0.04D, 0.02D);
            k.sound("minecraft:block.grass.place", 0.8D, 0.6D);
            k.sound("minecraft:particle.soul_escape", 0.4D, 0.8D);
        }
    }

    /**
     * Spore-trailed vines race along the column: a teal spiral rising for twisting vines, a crimson one dropping for
     * weeping vines, with a rising or falling run of vine sounds.
     */
    static void twistingAscent(CueKit k) {
        Vec3 at = k.anchor();
        boolean up = k.flag("up");
        int blocks = Math.max(2, k.integer("blocks", 12));
        double reach = Math.min(blocks, blocks * Math.min(1.0D, (k.age() + 1.0D) / 10.0D));
        Vec3 axis = up ? Vec3.UP : new Vec3(0.0D, -1.0D, 0.0D);
        if (k.age() < 12) {
            double phase = k.age() * 40.0D;
            k.spiral(k.brush(up ? "minecraft:warped_spore" : "minecraft:crimson_spore"), at.add(0.0D, 0.5D, 0.0D), axis,
                    0.5D, reach, Math.max(1.0D, reach / 4.0D), 10, phase, up ? 0.04D : -0.04D, 0.01D);
        }
        if (k.every(3) && k.age() < 12) {
            k.point(k.block(up ? WARPED_VINES : CRIMSON_VINES), at.add(0.0D, 0.5D + (up ? reach : -reach), 0.0D),
                    new Vec3(0.0D, up ? 0.04D : -0.04D, 0.0D));
            double pitch = up ? 0.8D + 0.05D * k.age() : 1.4D - 0.05D * k.age();
            k.sound("minecraft:block.weeping_vines.place", 0.5D, pitch);
        }
    }

    /** A low line of small flames skitters from the lit mob to the one it caught, with a quiet shot at the catch. */
    static void kindlingField(CueKit k) {
        Vec3 from = k.anchor().add(0.0D, 0.15D, 0.0D);
        Vec3 to = from.add(k.vector("to", Vec3.ZERO)).withY(from.y());
        if (k.at(0)) {
            int points = Math.max(4, (int) Math.ceil(from.subtract(to).length() * 3.0D));
            k.line(k.brush("minecraft:small_flame", "minecraft:flame"), from, to, points, new Vec3(0.0D, 0.01D, 0.0D));
            k.sound("minecraft:block.fire.ambient", 0.4D, 1.0D);
        }
        if (k.at(KINDLE_TICKS / 2)) {
            k.scatter(k.brush("minecraft:small_flame", "minecraft:flame"), to, 4, 0.2D, 0.02D);
            k.sound("minecraft:entity.blaze.shoot", 0.25D, 1.4D);
        }
    }
}
