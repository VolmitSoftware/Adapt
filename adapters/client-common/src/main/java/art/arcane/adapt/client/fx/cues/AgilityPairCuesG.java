package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Agility pair cues with Chronos: Time Wake's frozen streak, Snapback's echo flash and Banked Stride's clock hand. */
final class AgilityPairCuesG {
    static final int WAKE_TICKS = 120;
    static final int ECHO_TICKS = 10;
    static final int STRIDE_TICKS = 16;
    private static final int CLOCK_STEP = 10;
    private static final int MAX_HANDS = 6;
    private static final int STREAK_POINTS = 5;

    private AgilityPairCuesG() {
    }

    static void register(CueSet cues) {
        cues.timed("time_wake", WAKE_TICKS, AgilityPairCuesG::timeWake);
        cues.cue("snapback", ECHO_TICKS, AgilityPairCuesG::snapback);
        cues.cue("banked_stride", STRIDE_TICKS, AgilityPairCuesG::bankedStride);
    }

    /**
     * A pale sand streak hangs along the dash path between two thin air edges, and brass clock hands along it step
     * forward once every half second.
     */
    static void timeWake(CueKit k) {
        Vec3 span = new Vec3(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        double width = Math.max(0.5D, k.number("width", 2.0D));
        double fade = k.envelope(4, 10);
        Vec3 start = k.anchor();
        Vec3 side = CueKit.side(AgilityArt.flatUnit(span, k.heading()));
        Vec3[] line = new Vec3[STREAK_POINTS];
        for (int i = 0; i < STREAK_POINTS; i++) {
            line[i] = span.multiply(i / (STREAK_POINTS - 1.0D));
        }
        double core = width * 0.14D;
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, start, line, new double[]{0.001D, core, core * 1.2D, core, 0.001D})
                .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.35D * fade));
        for (int edge = 0; edge < 2; edge++) {
            Vec3 rim = start.add(side.multiply((edge == 0 ? 0.5D : -0.5D) * width));
            k.mesh(1 + edge, WorldMeshes.ribbon(MeshArt.BAND, rim, line, new double[]{0.001D, 0.02D, 0.025D, 0.02D, 0.001D})
                    .tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.3D * fade));
        }
        int hands = Math.min(MAX_HANDS, Math.max(1, (int) Math.round(span.length() / 2.0D)));
        double angle = (k.age() / CLOCK_STEP) * (Math.PI / 6.0D);
        for (int h = 0; h < hands; h++) {
            Vec3 at = start.add(span.multiply((h + 0.5D) / hands)).add(0.0D, 0.15D, 0.0D);
            k.mesh(3 + h, WorldMeshes.sprite(MeshArt.BAND, at, 0.03D, 0.18D).turn(angle + h * 0.9D)
                    .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.6D * fade * k.firstPersonFade(at)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.resonate", 0.6D, 0.7D);
        }
    }

    /** A brass ring flashes round the creature the echo strikes and closes on its chest. */
    static void snapback(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        int order = k.integer("order", 0);
        Vec3 chest = k.anchor();
        double through = MotionArt.through(k, 0, ECHO_TICKS);
        double strength = MotionArt.strength(k, 0, ECHO_TICKS, 0.6D);
        MotionArt.halo(k, 0, chest, Vec3.UP, height * 0.45D * (1.0D - 0.6D * through), strength * 0.8D,
                SkillMaterial.CHRONOS_BRASS.packed());
        MotionArt.halo(k, 1, chest, AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D)),
                height * 0.3D * (1.0D - 0.5D * through), strength * 0.6D, SkillMaterial.CHRONOS_SAND.packed());
        if (k.at(0) && order < 3) {
            k.sound("minecraft:block.amethyst_block.hit", 0.4D, 1.4D);
        }
    }

    /**
     * With {@code banked}: sand runs down a small brass frame at the hip as the run is banked. Without it: a brass
     * clock hand turns at the main hand while the runner holds top speed.
     */
    static void bankedStride(CueKit k) {
        double fade = k.envelope(3, 6);
        if (k.flag("banked")) {
            double share = Math.max(0.2D, Math.min(1.0D, k.number("share", 1.0D)));
            Vec3 hip = k.at(0.0D, 0.9D, 0.0D).add(CueKit.side(k.heading()).multiply(0.35D));
            double drop = 0.3D * share;
            MotionArt.thrust(k, 0, hip.add(0.0D, drop, 0.0D), hip.add(0.0D, -drop, 0.0D), 0.03D, 0, STRIDE_TICKS,
                    SkillMaterial.CHRONOS_SAND.packed());
            for (int end = 0; end < 2; end++) {
                Vec3 cap = hip.add(0.0D, end == 0 ? drop : -drop, 0.0D);
                k.mesh(1 + end, WorldMeshes.sprite(MeshArt.BAND, cap, 0.1D, 0.02D)
                        .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.6D * fade * k.firstPersonFade(cap)));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.sand.step", 0.4D, 1.4D);
            }
            return;
        }
        Vec3 hand = k.handPoint(true);
        double angle = k.age() * (Math.PI / 8.0D);
        k.mesh(0, WorldMeshes.sprite(MeshArt.BAND, hand.add(0.0D, 0.12D, 0.0D), 0.025D, 0.14D).turn(angle)
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.55D * fade * k.firstPersonFade(hand)));
        Vec3 back = AgilityArt.flatUnit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D)).multiply(-0.5D);
        MotionArt.thrust(k, 1, hand, hand.add(back), 0.03D, 0, STRIDE_TICKS, SkillMaterial.AGILITY_AIR.packed());
    }
}
