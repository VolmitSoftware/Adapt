package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Architect: Builder Golem, Mason's Watch and Siege Ladder. */
final class GolemancyArchitectCues {
    private static final int BUILD_TICKS = 10;
    private static final int MASON_TICKS = 12;
    private static final int LADDER_TICKS = 10;
    private static final int EDGE_SLOT = 20;
    private static final double EDGE = 0.04D;
    private static final Id STONE = Id.minecraft("stone");
    private static final Id RAMP = Id.minecraft("bamboo_mosaic");
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int MORTAR = SkillMaterial.ARCHITECT_MORTAR.packed();
    private static final int COPPER = SkillMaterial.GOLEMANCY_COPPER.packed();

    private GolemancyArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.cue("builder_golem", BUILD_TICKS, GolemancyArchitectCues::builderGolem);
        cues.cue("masons_watch", MASON_TICKS, GolemancyArchitectCues::masonsWatch);
        cues.cue("siege_ladder", LADDER_TICKS, GolemancyArchitectCues::siegeLadder);
    }

    // Builder Golem

    /**
     * The stamp's outline in faint chalk for its owner while the job runs. Each laid block: a mortar shell closes on the
     * cell over a few ticks while chips of the block itself settle out of its foot, with the block's place sound.
     */
    static void builderGolem(CueKit k) {
        if (k.flag("outline")) {
            outline(k, k.vector("min", k.anchor()), k.vector("max", k.anchor()), 0.3D);
            return;
        }
        settle(k, k.anchor(), k.id("block", STONE), k.id("sound", null), 1.0D);
    }

    // Mason's Watch

    /**
     * On record the site's box is traced in chalk and fades. On a rebuild the block drops the last hand's breadth into
     * its cell inside a mortar shell, its own chips settle out of the seam and its place sound plays.
     */
    static void masonsWatch(CueKit k) {
        if (k.flag("outline")) {
            double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
            outline(k, k.vector("min", k.anchor()), k.vector("max", k.anchor()), 0.45D * fade);
            return;
        }
        double drop = 0.3D * (1.0D - Shells.ease((k.age() + 1.0D) / 4.0D));
        Vec3 center = k.anchor().add(0.0D, drop, 0.0D);
        double alpha = 0.4D * GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
        k.mesh(1, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(1.04D, 1.04D, 1.04D), Quat.IDENTITY))
                .tint(MORTAR).alpha(alpha * 0.5D));
        settle(k, center, k.id("block", STONE), k.id("sound", null), 0.0D);
    }

    // Siege Ladder

    /**
     * A ramp block shoots up into its cell from a step below inside a mortar shell with its own chips and the scaffolding
     * place sound; on collapse it sinks and breaks into its own chips with the scaffolding break sound. The punch after
     * the climb is a copper ring and a burst of air thrown the way the mob is knocked.
     */
    static void siegeLadder(CueKit k) {
        Id block = k.id("block", RAMP);
        if (k.flag("punch")) {
            Vec3 away = k.vector("toward", k.anchor()).subtract(k.anchor());
            Vec3 heading = away.lengthSquared() < 1.0E-6D ? k.heading() : away.normalize();
            double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
            k.mesh(0, GolemArt.runeRing(k.anchor().add(0.0D, 0.6D, 0.0D), heading, 0.3D + (0.06D * k.age()), 0.12D, 0.0D, COPPER,
                    0.7D * fade));
            if (k.at(0)) {
                k.cone(k.brush("minecraft:cloud"), k.anchor().add(0.0D, 0.8D, 0.0D), heading, 30.0D, 5, 0.08D, 0.18D);
                k.sound("minecraft:entity.iron_golem.attack", 0.9D, 0.8D);
            }
            return;
        }
        boolean collapse = k.flag("collapse");
        double t = Shells.ease((k.age() + 1.0D) / 4.0D);
        double lift = collapse ? -0.5D * t : -0.6D * (1.0D - t);
        double alpha = 0.5D * GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
        k.mesh(0, WorldMeshes.box(k.anchor().add(0.0D, lift, 0.0D),
                new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(1.02D, 1.02D, 1.02D), Quat.IDENTITY)).tint(MORTAR).alpha(alpha * 0.4D));
        double floor = k.anchor().y() - 0.5D;
        if (collapse) {
            TradeArt.chipsOut(k, 1, k.anchor(), null, block, TradeArt.Chips.scatter(6, 0.1D, 0.05D, k.ground().y()), k.age(), LADDER_TICKS);
        } else {
            TradeArt.chipsOut(k, 1, k.anchor().add(0.0D, -0.45D, 0.0D), Vec3.UP, block, TradeArt.Chips.settle(4, 0.08D, 0.12D, floor),
                    k.age(), LADDER_TICKS);
        }
        if (k.at(0)) {
            k.sound(collapse ? "minecraft:block.scaffolding.break" : "minecraft:block.scaffolding.place", 0.7D, collapse ? 0.9D : 1.1D);
        }
    }

    /** A laid block's shell and settling chips; {@code shell} 0 skips the shell. */
    private static void settle(CueKit k, Vec3 center, Id block, Id sound, double shell) {
        double close = Shells.ease((k.age() + 1.0D) / 4.0D);
        double alpha = 0.35D * GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
        if (shell > 0.0D) {
            double size = 1.25D - (0.22D * close);
            k.mesh(0, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(size, size, size), Quat.IDENTITY))
                    .tint(MORTAR).alpha(alpha * shell));
        }
        TradeArt.chipsOut(k, 2, center.add(0.0D, -0.45D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.settle(5, 0.07D, 0.1D, center.y() - 0.5D), k.age(), BUILD_TICKS);
        if (k.at(0) && sound != null) {
            k.sound(sound, center, 0.7D, 1.0D);
        }
    }

    /** The twelve edges of the box from {@code min} to {@code max} as thin chalk bars. */
    private static void outline(CueKit k, Vec3 min, Vec3 max, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        Vec3 size = max.subtract(min);
        int slot = EDGE_SLOT;
        for (int corner = 0; corner < 8; corner++) {
            Vec3 from = corner(min, max, corner);
            for (int axis = 0; axis < 3; axis++) {
                if ((corner & (1 << axis)) != 0) {
                    continue;
                }
                double length = axis == 0 ? size.x() : axis == 1 ? size.y() : size.z();
                Vec3 along = axis == 0 ? new Vec3(length, 0.0D, 0.0D) : axis == 1 ? new Vec3(0.0D, length, 0.0D) : new Vec3(0.0D, 0.0D, length);
                Vec3 scale = new Vec3(axis == 0 ? length : EDGE, axis == 1 ? length : EDGE, axis == 2 ? length : EDGE);
                k.mesh(slot++, WorldMeshes.box(from.add(along.multiply(0.5D)), new Transform(Vec3.ZERO, Quat.IDENTITY, scale, Quat.IDENTITY))
                        .tint(CHALK).alpha(alpha));
            }
        }
    }

    private static Vec3 corner(Vec3 low, Vec3 high, int bits) {
        return new Vec3((bits & 1) == 0 ? low.x() : high.x(), (bits & 2) == 0 ? low.y() : high.y(),
                (bits & 4) == 0 ? low.z() : high.z());
    }
}
