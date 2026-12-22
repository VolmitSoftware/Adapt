package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Chronos: Tick Keeper, Still Sentry and Iron Debt. */
final class GolemancyChronosCues {
    private static final Id CHRONO_HAND = Shells.texture("chrono_hand");
    private static final int KEEPER_TICKS = 20;
    private static final int SENTRY_TICKS = 24;
    private static final int DEBT_TICKS = 10;
    private static final int DEBT_RUN = 5;
    private static final double MOST_RING = 12.0D;
    private static final double MOST_HAND = 2.0D;
    private static final double SENTRY_RIM_GRAINS = 3.0D;

    private GolemancyChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tick_keeper", KEEPER_TICKS, GolemancyChronosCues::tickKeeper);
        cues.timed("still_sentry", SENTRY_TICKS, GolemancyChronosCues::stillSentry);
        cues.cue("iron_debt", DEBT_TICKS, GolemancyChronosCues::ironDebt);
    }

    /**
     * A working golem's node runs in fast time: a faint brass ring marks the area's edge on the ground and two clock
     * hands lie at its middle, the long one sweeping round faster the higher the speed, with a few grains of sand
     * lifting off the ground. The golem itself ticks once, softly.
     */
    static void tickKeeper(CueKit k) {
        int age = k.age();
        double radius = Math.max(1.0D, k.number("radius", 2.0D));
        double speed = Math.max(1.0D, k.number("speed", 2.0D));
        Vec3 middle = k.anchor().add(k.vector("center", Vec3.ZERO));
        Vec3 ground = k.groundAt(middle);
        Vec3 dial = (ground == null ? middle : ground).add(0.0D, 0.05D, 0.0D);
        double fade = GolemArt.envelope(age, k.lifetime(), 4.0D, 8.0D);
        int brass = SkillMaterial.CHRONOS_BRASS.packed();
        k.mesh(0, GolemArt.edgeDisc(dial, Vec3.UP, Math.min(radius, MOST_RING), 0.15D, brass, 0.3D * fade));
        double reach = Math.min(MOST_HAND, 0.3D + radius * 0.2D);
        Vec3 minute = GolemArt.atAngle(Math.toRadians(90.0D - 360.0D * speed * 0.25D * age / KEEPER_TICKS));
        Vec3 hour = GolemArt.atAngle(Math.toRadians(-30.0D - 6.0D * age / KEEPER_TICKS));
        k.mesh(1, WorldMeshes.card(CHRONO_HAND, dial, new double[]{0.06D, 0.06D}, new double[]{reach, 0.0D}).axis(minute)
                .across(CueKit.side(minute)).tint(brass).alpha(0.8D * fade));
        k.mesh(2, WorldMeshes.card(CHRONO_HAND, dial, new double[]{0.08D, 0.08D}, new double[]{reach * 0.65D, 0.0D}).axis(hour)
                .across(CueKit.side(hour)).tint(brass).alpha(0.8D * fade));
        if (k.every(5)) {
            double spread = Math.min(radius, MOST_RING) * 0.6D;
            ChronosArt.grain(k, SkillMaterial.CHRONOS_SAND, dial.add(k.gauss(spread), 0.1D, k.gauss(spread)), new Vec3(0.0D, 0.02D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.comparator.click", 0.1D, 1.7D);
        }
    }

    /**
     * The held field of a golem on hold: a pale sand dome stands on the ground round it with slow dust inside, and a few
     * grains drift off the rim. A hostile shot that stalls in it gets its own small brass star and a chime.
     */
    static void stillSentry(CueKit k) {
        if (k.flag("stall")) {
            double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 4.0D);
            k.mesh(0, GolemArt.mark(GolemArt.STAR, k.at(0.0D, 0.0D, 0.0D), 0.3D, k.age() * 0.2D, SkillMaterial.CHRONOS_BRASS.packed(), fade));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
            return;
        }
        double radius = Math.max(0.2D, k.number("radius", 1.0D));
        double height = Math.max(0.1D, k.number("height", radius));
        Rgb tint = k.color("tint", SkillMaterial.CHRONOS_SAND);
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).tint(tint.packed())
                .shell(FieldLookCues.FieldVolume.SOFT, 0.3D).floor(FieldLookCues.FieldVolume.SOFT, 0.2D)
                .drift(FieldLookCues.FieldVolume.Drift.DUST).draw();
        if (drawn.strength() > 0.0D && !drawn.inside() && k.every(4)) {
            Vec3 base = drawn.floor() == null ? k.anchor() : drawn.floor();
            for (int grain = 0; grain < SENTRY_RIM_GRAINS; grain++) {
                double angle = k.random().nextDouble() * Math.PI * 2.0D;
                double rise = k.random().nextDouble() * height * 0.8D;
                ChronosArt.grain(k, tint, base.add(Math.cos(angle) * radius, rise, Math.sin(angle) * radius), new Vec3(0.0D, 0.01D, 0.0D));
            }
        }
    }

    /**
     * A repayment pulse moves from the player onto the golem: a thin sand thread runs from the golem's shoulder to the
     * player, a brass star flashes where the golem takes it, and a clock ticks.
     */
    static void ironDebt(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 path = k.vector("to", Vec3.ZERO);
        Vec3 to = k.at(path.x(), path.y(), path.z());
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 4.0D);
        double sag = -Math.min(0.4D, 0.06D * to.subtract(from).length());
        GolemArt.rope(k::mesh, 0, 8, from, to, sag, Shells.ease((k.age() + 1.0D) / DEBT_RUN), 0.03D, k.age() * 0.25D,
                SkillMaterial.CHRONOS_SAND.packed(), fade);
        double flash = Math.sin(Math.PI * Math.min(1.0D, (k.age() + 1.0D) / k.lifetime()));
        k.mesh(8, GolemArt.mark(GolemArt.STAR, from, 0.15D + 0.3D * flash, k.age() * 0.1D, SkillMaterial.CHRONOS_BRASS.packed(), flash * fade));
        if (k.at(0)) {
            k.sound("minecraft:block.comparator.click", 0.4D, 1.2D);
        }
    }
}
