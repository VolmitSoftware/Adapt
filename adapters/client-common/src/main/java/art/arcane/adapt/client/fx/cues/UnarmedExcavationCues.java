package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Unarmed leading Excavation: the clap in Unarmed's linen, and what it wins in Excavation's soil: the clods the clap
 * hurls, the mound a buried creature leaves, and the flakes that fall off a player whose Earth takes a hit.
 */
final class UnarmedExcavationCues {
    static final int SOIL = SkillMaterial.EXCAVATION_SOIL.packed();
    static final int CLAP_TICKS = 14;
    static final int IMPACT_TICKS = 6;
    static final int MOUND_TICKS = 18;
    static final int SKIN_TICKS = 9;
    static final int CLODS = 7;
    private static final double HAND_HEIGHT = 0.9D;
    private static final double CLOD_SIZE = 0.26D;
    private static final double CONE_SPAN = 70.0D;
    private static final double CLOD_SPEED = 0.55D;
    private static final Id DIRT = Id.minecraft("dirt");

    private UnarmedExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("earth_clap", CLAP_TICKS, UnarmedExcavationCues::earthClap);
        cues.cue("six_feet_under", MOUND_TICKS, UnarmedExcavationCues::sixFeetUnder);
        cues.cue("sod_skin", SKIN_TICKS, UnarmedExcavationCues::sodSkin);
    }

    /**
     * Earth Clap: a linen dent where the hands meet, then a fan of soil clods flung from the hands across the cone that
     * tumble to the ground and settle; on each struck creature, a small soil dent and a spray of its ground block.
     */
    static void earthClap(CueKit k) {
        if (k.flag("impact")) {
            struck(k);
            return;
        }
        Vec3 feet = k.anchor();
        Vec3 flat = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D)));
        Vec3 ahead = flat.lengthSquared() > 1.0E-6D ? flat.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
        double range = Math.max(2.0D, k.number("range", 6.5D));
        Vec3 hands = feet.add(0.0D, HAND_HEIGHT, 0.0D).add(ahead.multiply(0.4D));
        double floor = UnarmedArt.floorY(k, feet);
        UnarmedArt.dent(k, 0, hands, ahead, 0.1D, 0.7D, 3, 0.08D, UnarmedArt.LINEN, 0.7D * k.firstPersonFade(hands), 6);
        double reach = Math.min(1.4D, range / 6.5D * CLOD_SPEED * 2.4D);
        for (int i = 0; i < CLODS; i++) {
            double share = (i / (double) (CLODS - 1)) - 0.5D;
            Vec3 heading = CueKit.turn(ahead, share * CONE_SPAN);
            Vec3 velocity = heading.multiply(CLOD_SPEED * reach).add(0.0D, 0.18D + 0.04D * (i % 3), 0.0D);
            UnarmedArt.fallingCard(k, 1 + i, hands, velocity, CLOD_SIZE, CLOD_SIZE, floor, i % 3, CLAP_TICKS, SOIL,
                    0.9D * k.firstPersonFade(hands));
        }
        if (k.at(0)) {
            CueKit.Brush ground = k.block(k.id("block", DIRT));
            k.cone(ground, hands, ahead, 35.0D, 8, 0.1D, 0.3D);
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.8D);
            k.sound("minecraft:entity.player.attack.knockback", 0.7D, 0.9D);
        }
    }

    private static void struck(CueKit k) {
        Vec3 at = k.anchor();
        UnarmedArt.dent(k, 0, at, Vec3.UP, 0.1D, 0.6D, 2, 0.06D, SOIL, 0.7D * k.firstPersonFade(at), IMPACT_TICKS);
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", DIRT)), at, 6, 0.25D, 0.12D);
        }
    }

    /**
     * Six Feet Under: the ground's own crumbs burst up around the landing and a ring of soil opens on the ground; the
     * ring settles into a flat mound that stays a moment and fades. A buried creature gets a second, wider ring.
     */
    static void sixFeetUnder(CueKit k) {
        Vec3 landing = k.ground();
        boolean buried = k.flag("buried");
        double held = Math.min(1.0D, Math.max(0.5D, k.integer("ticks", 20) / 40.0D));
        double fade = 1.0D - Math.max(0.0D, (k.age() - (MOUND_TICKS - 6.0D)) / 6.0D);
        UnarmedArt.dent(k, 0, landing.add(0.0D, 0.04D, 0.0D), Vec3.UP, 0.2D, buried ? 1.1D : 0.8D, 4, 0.1D, SOIL,
                0.85D * k.firstPersonFade(landing), MOUND_TICKS - 4);
        if (buried) {
            UnarmedArt.dent(k, 1, landing.add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.1D, 1.6D, 6, 0.1D, UnarmedArt.LINEN,
                    0.5D * k.firstPersonFade(landing), MOUND_TICKS - 6);
        }
        if (fade > 0.0D) {
            double size = (buried ? 1.0D : 0.8D) * (0.6D + 0.4D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 5.0D)));
            k.mesh(2, UnarmedArt.card(landing.add(0.0D, 0.02D, 0.0D), new Vec3(1.0D, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, 1.0D),
                    size, size * held).tint(SOIL).alpha(0.55D * fade * k.firstPersonFade(landing)));
        }
        if (k.at(0)) {
            CueKit.Brush ground = k.block(k.id("block", DIRT));
            k.scatter(ground, landing.add(0.0D, 0.3D, 0.0D), buried ? 22 : 10, 0.35D, 0.14D);
            k.cone(ground, landing, Vec3.UP, 40.0D, buried ? 10 : 5, 0.1D, 0.25D);
            k.sound("minecraft:block.gravel.place", 0.8D, 0.8D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.8D, 0.7D);
        }
    }

    /**
     * Sod Skin: flakes of soil peel off the player's torso and fall to the ground, more of them for more damage
     * absorbed; a quiet mud thud.
     */
    static void sodSkin(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 chest = feet.add(0.0D, 1.1D, 0.0D);
        double floor = UnarmedArt.floorY(k, feet);
        double absorbed = Math.max(0.0D, k.number("absorbed", 2.0D));
        int flakes = Math.max(3, Math.min(6, (int) Math.ceil(absorbed / 2.0D) + 2));
        for (int i = 0; i < flakes; i++) {
            double turn = (i / (double) flakes) * 360.0D + 20.0D * (i % 2);
            Vec3 out = CueKit.turn(new Vec3(0.0D, 0.0D, 1.0D), turn);
            Vec3 velocity = out.multiply(0.05D + 0.01D * (i % 3)).add(0.0D, 0.04D, 0.0D);
            UnarmedArt.fallingCard(k, i, chest.add(out.multiply(0.3D)), velocity, 0.14D, 0.14D, floor, i % 2, SKIN_TICKS, SOIL,
                    0.85D * k.firstPersonFade(chest));
        }
        if (k.at(0)) {
            k.scatter(k.block(k.id("block", DIRT)), chest, 4, 0.3D, 0.04D);
            k.sound("minecraft:block.mud.hit", 0.3D, 1.1D);
        }
    }
}
