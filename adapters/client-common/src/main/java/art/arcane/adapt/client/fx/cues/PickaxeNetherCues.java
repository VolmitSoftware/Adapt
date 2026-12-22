package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Nether abilities: Highway Bore's ember dust along the bore and the hiss of sealed lava, Hellblast
 * Charge's red-hot shell over the blast, and Hellforge Pick's flare that cools from ember to ash on forged drops. Stone
 * carries the action, the Nether's own ember the result.
 */
final class PickaxeNetherCues {
    static final int BORE_TICKS = 14;
    static final int BLAST_TICKS = 24;
    static final int FORGE_TICKS = 20;
    private static final double BORE_REACH = 2.5D;
    private static final double FLASH_FROM = 0.4D;
    private static final double FLASH_TO = 1.9D;
    private static final double FLARE_RADIUS = 0.55D;
    private static final double FLARE_RISE = 0.25D;

    private PickaxeNetherCues() {
    }

    static void register(CueSet cues) {
        cues.cue("highway_bore", BORE_TICKS, PickaxeNetherCues::highwayBore);
        cues.cue("hellblast_charge", BLAST_TICKS, PickaxeNetherCues::hellblastCharge);
        cues.cue("hellforge_pick", FORGE_TICKS, PickaxeNetherCues::hellforgePick);
    }

    /**
     * Block crumbs and embers fly down the bore along {@code direction} and a ring of ember light runs out over the
     * floor; with {@code sealed} lava the sound is the hiss of it cooling, else the crumble of the block.
     */
    static void highwayBore(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 direction = k.vector("direction", Vec3.UP);
        Id host = k.id("block", Id.minecraft("netherrack"));
        if (k.at(0)) {
            k.cone(k.block(host), at, direction, 35.0D, 10, 0.08D, 0.25D);
            k.cone(k.brush("adapt:ember", "minecraft:flame"), at, direction, 25.0D, 6, 0.05D, 0.15D);
            if (k.integer("sealed", 0) > 0) {
                k.sound("minecraft:block.lava.extinguish", 0.7D, 1.0D);
            } else {
                k.sound("minecraft:block.netherrack.break", 0.6D, 0.8D);
            }
        }
        if (k.during(1, 8) && k.every(2)) {
            k.point(k.dust(SkillMaterial.NETHER_EMBER, 0.9F), at.add(direction.multiply(0.4D * k.age())).add(k.gauss(0.3D), k.gauss(0.3D), k.gauss(0.3D)),
                    direction.multiply(0.02D));
        }
        Looks.wave(k, 0, at.add(direction.multiply(-0.5D)), FLASH_FROM, BORE_REACH, 0, 9, 5, SkillMaterial.NETHER_EMBER.packed());
    }

    /**
     * A shell of ember light swells to {@code radius} in six ticks, holds and thins, with soul embers thrown from the
     * centre; one low blast.
     */
    static void hellblastCharge(CueKit k) {
        Vec3 centre = k.anchor();
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        double swell = Shells.ease((k.age() + 1.0D) / 6.0D);
        Looks.shell(k, 0, centre, radius * swell, false, Looks.strength(k, 3.0D, 8.0D) * 0.6D, SkillMaterial.NETHER_EMBER.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.explode", 0.5D, 0.8D);
            k.scatter(k.brush("adapt:soul_ember", "minecraft:soul_fire_flame"), centre, 18, radius * 0.5D, 0.06D);
        }
        if (k.during(2, 10) && k.every(2)) {
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), centre, 4, radius * 0.4D, 0.04D);
        }
        Looks.wave(k, 2, centre.add(0.0D, -0.5D, 0.0D), 0.3D, radius, 0, 10, 8, SkillMaterial.NETHER_SOUL.packed());
        if (k.integer("debris", 0) > 0) {
            Looks.wave(k, 4, centre.add(0.0D, -0.4D, 0.0D), 0.3D, radius + 1.0D, 4, 14, 8, SkillMaterial.TRAGOUL_BLOOD.packed());
        }
    }

    /**
     * The broken debris or ore flares ember-orange and cools to ash grey over a second as {@code count} glowing
     * specks rise from it; one furnace crackle.
     */
    static void hellforgePick(CueKit k) {
        Vec3 centre = k.anchor();
        double cool = Shells.ease((k.age() + 1.0D) / FORGE_TICKS);
        double fade = Shells.ease((FORGE_TICKS - k.age()) / 6.0D);
        double rise = FLARE_RISE * cool;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, centre.add(0.0D, rise, 0.0D), 0.0D, FLARE_RADIUS * (0.6D + 0.4D * cool))
                .segments(24).axis(Vec3.UP).tint(BrewDrops.mix(SkillMaterial.NETHER_EMBER, SkillMaterial.NETHER_CRUST, cool))
                .alpha(0.7D * Math.min(1.0D, fade) * k.nearCamera(centre)));
        if (k.at(0)) {
            k.sound("minecraft:block.blastfurnace.fire_crackle", 0.5D, 1.0D);
            k.scatter(k.brush("adapt:ember", "minecraft:flame"), centre, 3 + 2 * Math.min(4, k.integer("count", 1)), 0.25D, 0.04D);
            k.scatter(k.block(k.id("block", Id.minecraft("ancient_debris"))), centre, 4, 0.2D, 0.05D);
        }
    }
}
