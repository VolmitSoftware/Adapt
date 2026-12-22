package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Crafting leading Chronos: the wound clockwork double, hurried hands and a blast rewound. Forge iron where the
 * crafter acts, brass and sand where time answers.
 */
final class CraftingChronosCues {
    private static final int UNEXPLODED_TICKS = 40;
    private static final double DIAL_CAP = 3.0D;
    private static final Id EDGE_RING = Shells.texture("edge_ring");

    private CraftingChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("clockwork_double", 12, CraftingChronosCues::clockworkDouble);
        cues.cue("practiced_hands", 8, CraftingChronosCues::practicedHands);
        cues.timed("unexploded", UNEXPLODED_TICKS, CraftingChronosCues::unexploded);
    }

    /**
     * Clockwork Double. {@code wind}: a brass dial opens at its feet under a chime. {@code tick}: one hand turns on its
     * chest with a quiet hat. {@code echo}: a brass arc crosses the struck creature with gear sparks off it.
     * {@code end}: sand runs off the body as it winds down.
     */
    static void clockworkDouble(CueKit k) {
        Vec3 at = k.anchor();
        switch (k.args().text("kind", "wind")) {
            case "tick" -> {
                double strength = k.envelope(2, 4);
                ChronosArt.heldDial(k, 0, at, 0.22D, 0.6D * strength);
                ChronosArt.hands(k, at.add(0.0D, 0.02D, 0.0D), 0.18D, 2, k.integer("turn", 0) * 30.0D + k.age() * 6.0D);
                if (k.at(0)) {
                    k.sound("minecraft:block.note_block.hat", 0.2D, k.flag("tock") ? 1.2D : 1.6D);
                }
            }
            case "echo" -> {
                Vec3 direction = GearMeshes.unit(k.vector("direction", k.heading()), k.heading());
                if (k.at(0)) {
                    ChronosArt.streak(k, at.subtract(direction.multiply(0.5D)), at.add(direction.multiply(0.4D)));
                    k.cone(k.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), at, direction, 50.0D, 5, 0.06D, 0.14D);
                    k.cone(k.brush("adapt:forge_spark").tint(SkillMaterial.CRAFTING_WARM_IRON), at, direction, 35.0D, 3,
                            0.08D, 0.16D);
                    k.sound("minecraft:block.note_block.hat", 0.35D, 1.8D);
                }
                double reach = 0.22D + 0.03D * k.age();
                k.mesh(0, WorldMeshes.disc(EDGE_RING, at, reach - 0.05D, reach).axis(direction).segments(24)
                        .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(k.envelope(1, 6) * k.firstPersonFade(at)));
            }
            case "end" -> {
                if (k.at(0)) {
                    ChronosArt.sandFall(k, at.add(0.0D, 1.0D, 0.0D), 8, 0.3D);
                    ChronosArt.chime(k, 0.35D, 0.6D);
                }
            }
            default -> {
                if (k.at(0)) {
                    ChronosArt.dial(k, k.ground().add(0.0D, 0.02D, 0.0D), 0.5D, 0.04D);
                    ChronosArt.chime(k, 0.5D, 1.2D);
                    k.cone(k.brush("adapt:forge_spark").tint(SkillMaterial.CRAFTING_WARM_IRON), at.add(0.0D, 1.0D, 0.0D),
                            Vec3.UP, 60.0D, 4, 0.05D, 0.12D);
                }
                ChronosArt.hands(k, k.ground().add(0.0D, 0.04D, 0.0D), 0.4D, 2, -k.age() * 30.0D);
            }
        }
    }

    /**
     * Practiced Hands: a small brass hand spins at the working hand, faster the shorter the hurried use, with two faint sparkles
     * circling it for an eat or a load and a puff of brass off the face of a raised shield.
     */
    static void practicedHands(CueKit k) {
        Vec3 hand = k.handPoint(!k.flag("off_hand"));
        double strength = 0.6D * k.envelope(2, 4) * k.firstPersonFade(hand);
        double turnPerTick = 360.0D / Math.max(2, k.integer("ticks", 8));
        ChronosArt.hands(k, hand, 0.12D, 1, -k.age() * turnPerTick);
        if (k.args().text("kind", "eat").equals("block")) {
            if (k.at(0)) {
                k.cone(k.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), hand, k.heading(), 60.0D, 4, 0.04D, 0.1D);
            }
        } else if (k.every(3)) {
            double angle = Math.toRadians(k.age() * 40.0D);
            for (int sparkle = 0; sparkle < 2; sparkle++) {
                double turn = angle + Math.PI * sparkle;
                k.point(k.brush("minecraft:end_rod").tint(SkillMaterial.CHRONOS_SAND),
                        hand.add(Math.cos(turn) * 0.16D, 0.04D, Math.sin(turn) * 0.16D), Vec3.ZERO);
            }
        }
        if (strength > 0.0D) {
            ChronosArt.heldDial(k, 0, hand, 0.14D, strength);
        }
    }

    /**
     * Unexploded: a brass dial as wide as the restore lies at the clicked block, its hands winding backward while
     * reversed motes rise across the crater, under a chime that steps down as the blocks return.
     */
    static void unexploded(CueKit k) {
        double radius = Math.clamp(k.number("radius", 12.0D), 1.0D, 32.0D);
        double dial = Math.min(DIAL_CAP, radius * 0.25D);
        Vec3 at = k.anchor();
        ChronosArt.heldDial(k, 0, at, dial, 0.8D * k.envelope(4, 8));
        ChronosArt.hands(k, at.add(0.0D, 0.03D, 0.0D), dial * 0.8D, 2, -k.age() * 18.0D);
        int count = Math.max(1, Math.min(6, k.integer("count", 8) / 8));
        if (k.every(2)) {
            for (int mote = 0; mote < count; mote++) {
                Vec3 spot = at.add(k.gauss(radius * 0.3D), k.random().nextDouble() * 2.0D, k.gauss(radius * 0.3D));
                k.point(k.brush("minecraft:reverse_portal"), spot, new Vec3(0.0D, 0.03D, 0.0D));
            }
        }
        for (int step = 0; step < 4; step++) {
            if (k.at(step * 10)) {
                k.sound("minecraft:block.note_block.chime", 0.4D, 1.4D - 0.15D * step);
            }
        }
    }
}
