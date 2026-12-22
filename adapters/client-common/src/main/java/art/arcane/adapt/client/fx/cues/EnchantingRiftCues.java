package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Enchanting leading Rift: Rift Rend's tear and landing, Soulbound Rift's glyph trails into the ground and Pearl
 * Strike's arrival shards, weapon glow and opening hit. Ink violet carries the enchanted action, rift violet the blink.
 */
final class EnchantingRiftCues {
    static final int REND_LIFE = 14;
    static final int LAND_LIFE = 12;
    static final int SOUL_LIFE = 20;
    static final int STRIKE_LIFE = 40;
    static final int STRIKE_HIT_LIFE = 8;
    static final int SHARDS = 8;
    static final double PUFF_RADIUS = 0.7D;
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id STREAK = Shells.texture("streak");
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int DARK = SkillMaterial.ENCHANTING_DARK_INK.packed();
    private static final int RIFT = SkillMaterial.RIFT_VIOLET.packed();
    private static final int PIN = SkillMaterial.RIFT_PINPRICK.packed();

    private EnchantingRiftCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rift_rend", REND_LIFE, EnchantingRiftCues::riftRend);
        cues.cue("rift_rend_land", LAND_LIFE, EnchantingRiftCues::riftRendLand);
        cues.cue("soul_rift", SOUL_LIFE, EnchantingRiftCues::soulRift);
        cues.timed("pearl_strike", STRIKE_LIFE, EnchantingRiftCues::pearlStrike);
        cues.cue("pearl_strike_hit", STRIKE_HIT_LIFE, EnchantingRiftCues::pearlStrikeHit);
    }

    /** A violet thread runs from the struck mob up to where it reappears and a ring opens at each end. */
    static void riftRend(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from.add(0.0D, Math.max(1.0D, k.number("lift", 6.0D)), 0.0D));
        Vec3 rise = to.subtract(from);
        double thread = MotionArt.strength(k, 0, 9, 0.6D);
        if (thread > 0.0D) {
            Vec3[] path = {Vec3.ZERO, rise.multiply(0.5D), rise};
            k.mesh(0, WorldMeshes.ribbon(STREAK, from, path, new double[]{0.001D, 0.07D, 0.001D}).tint(RIFT).alpha(0.8D * thread));
            k.mesh(1, WorldMeshes.ribbon(STREAK, from, path, new double[]{0.001D, 0.03D, 0.001D}).tint(PIN).alpha(0.7D * thread));
        }
        double open = Shells.ease(MotionArt.through(k, 0, 5));
        double fade = MotionArt.strength(k, 0, 10, 0.6D);
        if (fade > 0.0D) {
            double outer = PUFF_RADIUS * open;
            k.mesh(2, WorldMeshes.disc(MeshArt.RIPPLE, from, outer * 0.6D, outer).axis(Vec3.UP).segments(32).tint(RIFT).alpha(0.7D * fade));
            k.mesh(3, WorldMeshes.disc(MeshArt.RIPPLE, to, outer * 0.6D, outer).axis(Vec3.UP).segments(32).tint(INK).alpha(0.7D * fade));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:portal"), from, k.count(8), 0.35D, 0.2D);
            k.scatter(k.brush("minecraft:portal"), to, k.count(6), 0.3D, 0.1D);
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.6D);
        }
    }

    /** A flash and cracks open where the mob lands, and a ring grows to the crush radius when there is one. */
    static void riftRendLand(CueKit k) {
        Vec3 ground = k.ground();
        double radius = k.number("radius", 0.0D);
        MotionArt.impact(k, 0, ground.add(0.0D, 0.2D, 0.0D), 0.9D, 0, 6, INK);
        MotionArt.crack(k, 1, ground, Math.max(0.9D, radius), 0, LAND_LIFE, DARK);
        if (radius > 0.0D) {
            double grow = Shells.ease(MotionArt.through(k, 0, 6));
            double fade = MotionArt.strength(k, 0, LAND_LIFE, 0.5D);
            double outer = radius * grow;
            k.mesh(2, WorldMeshes.disc(MeshArt.RIPPLE, ground.add(0.0D, 0.02D, 0.0D), Math.max(0.0D, outer - 0.2D), outer)
                    .segments(40).tint(RIFT).alpha(0.6D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.big_fall", 0.7D, 0.9D);
        }
    }

    /** One glyph trail per saved item streaks from the body down into the ground, where a ring closes over it. */
    static void soulRift(CueKit k) {
        Vec3 ground = k.ground();
        int items = Math.max(1, Math.min(6, k.integer("items", 1)));
        for (int item = 0; item < items; item++) {
            int start = item;
            double life = MotionArt.strength(k, start, 12, 0.5D);
            if (life <= 0.0D) {
                continue;
            }
            double angle = item * (Math.PI * 2.0D / items);
            Vec3 out = new Vec3(Math.cos(angle) * 0.25D, 0.0D, Math.sin(angle) * 0.25D);
            Vec3 body = k.anchor().add(0.0D, 1.1D, 0.0D).add(out);
            Vec3 sink = ground.add(out.multiply(0.4D));
            Vec3 drop = sink.subtract(body);
            double reach = Shells.ease(MotionArt.through(k, start, 8));
            Vec3[] path = {Vec3.ZERO, drop.multiply(0.5D * reach).add(out.multiply(0.6D)), drop.multiply(reach)};
            k.mesh(item * 2, WorldMeshes.ribbon(STREAK, body, path, new double[]{0.001D, 0.05D, 0.001D}).tint(INK).alpha(0.85D * life));
            Vec3 tip = body.add(drop.multiply(reach));
            k.mesh(item * 2 + 1, WorldMeshes.card(GLYPH, tip, new double[]{0.09D, 0.09D}, new double[]{0.09D, -0.09D})
                    .axis(Vec3.UP).across(CueKit.side(out.lengthSquared() < 1.0E-6D ? Vec3.UP : out)).tint(RIFT).alpha(0.9D * life));
        }
        double ring = MotionArt.strength(k, 6, 12, 0.6D);
        if (ring > 0.0D) {
            double close = 0.9D * (1.0D - Shells.ease(MotionArt.through(k, 6, 12)) * 0.6D);
            k.mesh(12, WorldMeshes.disc(MeshArt.RIPPLE, ground.add(0.0D, 0.02D, 0.0D), close - 0.18D, close).segments(32)
                    .tint(RIFT).alpha(0.6D * ring));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.close", 0.8D, 0.9D);
        }
    }

    /** Rune shards burst out where you land and your weapon hand glows until the opening hit is spent. */
    static void pearlStrike(CueKit k) {
        Vec3 toward = EnchantingPairCues.level(k.vector("toward", null), k.heading());
        Vec3 chest = k.anchor().add(0.0D, EnchantingPairCues.HIP + 0.3D, 0.0D);
        for (int shard = 0; shard < SHARDS; shard++) {
            double strength = MotionArt.strength(k, 0, 8, 0.6D) * k.firstPersonFade(chest);
            if (strength <= 0.0D) {
                continue;
            }
            double angle = shard * (Math.PI * 2.0D / SHARDS);
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            double reach = 0.4D + 0.9D * Shells.ease(MotionArt.through(k, 0, 8));
            Vec3 centre = chest.add(out.multiply(reach)).add(0.0D, 0.15D * Math.sin(angle * 2.0D), 0.0D);
            k.mesh(shard, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                    .axis(Vec3.UP).across(CueKit.side(out)).tint(shard % 2 == 0 ? RIFT : INK).alpha(0.9D * strength));
        }
        int window = Math.max(1, k.integer("ticks", 40));
        if (k.age() < window) {
            Vec3 hand = k.handPoint(true).add(toward.multiply(0.25D));
            double glow = EnchantingPairCues.hold(k.age(), window, window + 4) * k.firstPersonFade(hand);
            if (glow > 0.0D) {
                double pulse = 0.28D + 0.03D * Math.sin(k.age() * 0.5D);
                MotionArt.halo(k, SHARDS, hand, toward, pulse, 0.55D * glow, INK);
            }
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:portal"), k.anchor().add(0.0D, EnchantingPairCues.HIP, 0.0D), k.count(10), 0.4D, 0.25D);
            k.sound("minecraft:entity.enderman.teleport", 0.7D, 1.2D);
        }
    }

    /** A thrust line crosses the struck body, two glyphs flick off it and the critical adds a wider flash. */
    static void pearlStrikeHit(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 direction = k.heading();
        Vec3 side = CueKit.side(direction);
        boolean crit = k.flag("crit");
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), at, direction, 40.0D, crit ? 6 : 3, 0.15D, 0.3D);
            k.sound("minecraft:item.trident.hit", 0.7D, 1.1D);
        }
        double thrust = MotionArt.strength(k, 0, 6, 0.6D);
        if (thrust > 0.0D) {
            Vec3[] line = {direction.multiply(-0.5D), Vec3.ZERO, direction.multiply(0.5D)};
            k.mesh(0, WorldMeshes.ribbon(STREAK, at, line, new double[]{0.001D, crit ? 0.07D : 0.045D, 0.001D}).tint(INK)
                    .alpha(0.85D * thrust));
        }
        for (int glyph = 0; glyph < 2; glyph++) {
            double flick = MotionArt.strength(k, glyph, 6, 0.5D);
            if (flick <= 0.0D) {
                continue;
            }
            Vec3 centre = at.add(side.multiply(glyph == 0 ? 0.15D : -0.15D)).add(0.0D, 0.1D + 0.25D * MotionArt.through(k, glyph, 6), 0.0D);
            k.mesh(1 + glyph, WorldMeshes.card(GLYPH, centre, new double[]{0.08D, 0.08D}, new double[]{0.08D, -0.08D})
                    .axis(Vec3.UP).across(side).tint(RIFT).alpha(0.9D * flick));
        }
        if (crit) {
            MotionArt.impact(k, 3, at, 0.8D, 0, 5, PIN);
        }
    }
}
