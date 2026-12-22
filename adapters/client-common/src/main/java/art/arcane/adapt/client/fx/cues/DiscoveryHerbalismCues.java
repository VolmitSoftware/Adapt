package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Discovery leading Herbalism: Discovery's brass where the trip or the lesson pays, Herbalism's leaf and
 * the plants themselves where they grow.
 */
final class DiscoveryHerbalismCues {
    private static final Id BUSH = Id.minecraft("sweet_berry_bush");
    private static final int RING_POINTS = 20;

    private DiscoveryHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.timed("while_you_wander", 25, DiscoveryHerbalismCues::whileYouWander);
        cues.cue("harvest_lessons", 12, DiscoveryHerbalismCues::harvestLessons);
        cues.timed("native_thicket", 9, DiscoveryHerbalismCues::nativeThicket);
    }

    /**
     * While You Wander, for everyone: a leaf-green ripple rolls out across the field from its middle while green growth
     * sparkles rise along its front, with one low crop rustle and a brass glint where it began.
     */
    static void whileYouWander(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 24.0D));
        int ticks = Math.max(1, k.lifetime());
        int stages = Math.max(1, k.integer("stages", 1));
        Vec3 floor = k.ground();
        if (k.at(0)) {
            MeshArt.ring(k, MeshArt.RIPPLE, floor, 0.5D, radius / ticks, 0.3D, ticks, SkillMaterial.HERBALISM_LEAF.packed());
            k.sound("minecraft:block.crop.break", 0.9D, 0.55D);
            DiscoveryArt.star(k, 1, floor.add(0.0D, 0.4D, 0.0D), 0.12D, 0.8D);
        }
        if (k.every(2)) {
            double front = 0.5D + radius * Shells.ease((k.age() + 1.0D) / ticks);
            k.ring(k.brush("minecraft:happy_villager"), floor.add(0.0D, 0.3D, 0.0D), front,
                    k.count(Math.min(RING_POINTS * 2, RING_POINTS + stages * 2)), 0.02D, 0.06D);
        }
    }

    /**
     * Harvest Lessons, for everyone: a few brass motes lift from the harvested row and wink out, with a soft orb chime;
     * the orbs themselves are real.
     */
    static void harvestLessons(CueKit k) {
        int orbs = Math.max(1, k.integer("orbs", 1));
        int points = Math.max(1, k.integer("points", orbs));
        Vec3 row = k.anchor();
        if (k.at(0)) {
            k.scatter(k.brush("adapt:xp_glint", "minecraft:happy_villager").tint(SkillMaterial.DISCOVERY_BRASS),
                    row.add(0.0D, 0.4D, 0.0D), k.count(Math.min(8, orbs + 2)), 0.3D, 0.04D);
            k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.2D + Math.min(0.6D, points * 0.01D));
        }
        double glint = DiscoveryArt.envelope(k.age(), 0, 2, k.lifetime(), 5);
        if (glint > 0.01D) {
            DiscoveryArt.star(k, 1, row.add(0.0D, 0.5D + 0.04D * k.age(), 0.0D), 0.08D, glint);
        }
    }

    /**
     * Native Thicket, for everyone: crumbs of the raised plant burst up in a ring that runs out from the caster's feet
     * to the thicket's edge, over a leaf-green ripple, with the plant's place sound; when it ends, the ring runs back in
     * as the plants wither into the soil.
     */
    static void nativeThicket(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 5.0D));
        Id plant = k.id("plant", BUSH);
        boolean fade = k.flag("fade");
        int ticks = Math.max(1, k.lifetime());
        Vec3 floor = k.ground();
        double share = Shells.ease((k.age() + 1.0D) / ticks);
        double front = fade ? radius * (1.0D - share) + 0.5D : 0.5D + radius * share;
        if (k.at(0)) {
            if (!fade) {
                MeshArt.ring(k, MeshArt.RIPPLE, floor, 0.5D, radius / ticks, 0.3D, ticks, SkillMaterial.HERBALISM_LEAF.packed());
                k.sound("minecraft:block.grass.place", 0.8D, 0.85D);
            } else {
                k.sound("minecraft:block.grass.break", 0.6D, 0.7D);
            }
        }
        k.ring(k.block(plant), floor.add(0.0D, fade ? 0.2D : 0.4D, 0.0D), front, k.count(RING_POINTS), 0.02D,
                fade ? -0.04D : 0.12D);
    }
}
