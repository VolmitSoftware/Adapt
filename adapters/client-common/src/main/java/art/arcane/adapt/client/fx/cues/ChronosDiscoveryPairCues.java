package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The coded cues of the pair abilities Chronos leads with Discovery. */
final class ChronosDiscoveryPairCues {
    static final int RETRACE_END_TICKS = 8;
    private static final int HOLD_TICKS = 10;
    private static final double SWING_DEGREES = 110.0D;
    private static final int PRINT_TICKS = 60;
    private static final Id GHOST_FIGURE = Shells.texture("chrono_ghost");

    private ChronosDiscoveryPairCues() {
    }

    static void register(CueSet cues) {
        cues.timed("foreseen_blow", HOLD_TICKS, ChronosDiscoveryPairCues::foreseenBlow);
        cues.cue("retrace", 1, ChronosDiscoveryPairCues::retrace);
        cues.cue("retrace_end", RETRACE_END_TICKS, ChronosDiscoveryPairCues::retraceEnd);
        cues.cue("foretold_road", 1, ChronosDiscoveryPairCues::foretoldRoad);
    }

    /**
     * Foreseen Blow, seen by the holder alone: a pale sand arc sweeps out from the studied mob toward them over the hold,
     * the swing that is coming, with one cyan glint where it would land.
     */
    static void foreseenBlow(CueKit k) {
        Vec3 self = k.anchor();
        Vec3 seen = k.entity("mob");
        Vec3 mob = seen == null ? self.add(1.0D, 0.0D, 0.0D) : seen;
        double reach = Math.max(0.5D, k.number("reach", 1.2D));
        Vec3 facing = RiftArt.unit(CueKit.flat(self.subtract(mob)), new Vec3(1.0D, 0.0D, 0.0D));
        Vec3 chest = mob.add(0.0D, 1.1D, 0.0D);
        double share = SWING_DEGREES / 360.0D;
        double swept = Math.min(1.0D, (k.age() + 1.0D) / Math.max(1, k.lifetime()));
        double middle = Math.atan2(-facing.z(), facing.x());
        k.mesh(0, WorldMeshes.disc(ChronosArt.BLADE_BAND, chest, Math.max(0.05D, reach - 0.14D), reach)
                .turn(middle - Math.PI * share).sweep(0.0D, Math.PI * 2.0D * share * swept).segments(14)
                .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.4D * k.envelope(3, 0)));
        if (k.at(0)) {
            k.point(k.dust(SkillMaterial.DISCOVERY_GLINT, 0.6F), chest.add(facing.multiply(reach)), Vec3.ZERO);
            k.sound("minecraft:block.lever.click", 0.35D, 1.4D);
        }
    }

    /**
     * Retrace: amber prints light up on the path ahead of the rewinding walker, map-paper flecks drift off behind
     * them, and a low hum holds while they move.
     */
    static void retrace(CueKit k) {
        Vec3 self = k.anchor();
        Vec3 ahead = k.vector("ahead", self.add(2.0D, 0.0D, 0.0D));
        Vec3 along = RiftArt.unit(CueKit.flat(ahead.subtract(self)), new Vec3(1.0D, 0.0D, 0.0D));
        Vec3 side = CueKit.side(along).multiply(0.14D);
        Vec3 ground = onGround(k, ahead);
        double strength = 0.5D * k.envelope(4, 0);
        int brass = SkillMaterial.CHRONOS_BRASS.packed();
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground.add(side), 0.0D, 0.11D).tint(brass).alpha(strength));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground.subtract(side).add(along.multiply(0.45D)), 0.0D, 0.11D)
                .tint(brass).alpha(strength));
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 0.9D);
        }
        k.loop("minecraft:block.beacon.ambient", 0.25D, 0.7D);
        if (k.every(3)) {
            Vec3 behind = self.add(along.multiply(-0.4D)).add(k.gauss(0.15D), 0.4D + k.gauss(0.2D), k.gauss(0.15D));
            k.point(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), behind, new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    /** Retrace ends: sand trickles once over the walker and a cyan ripple settles round their feet. */
    static void retraceEnd(CueKit k) {
        if (k.at(0)) {
            ChronosArt.sandFall(k, k.at(0.0D, 1.6D, 0.0D), 3, 0.15D);
            MeshArt.ring(k, MeshArt.RIPPLE, k.ground().add(0.0D, 0.02D, 0.0D), 0.2D, 0.08D, 0.06D, RETRACE_END_TICKS,
                    SkillMaterial.DISCOVERY_GLINT.packed());
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.0D);
        }
    }

    /**
     * Foretold Road, seen by the caster alone: a translucent brass figure of them walks ahead toward the structure,
     * leaving prints that fade over three seconds.
     */
    static void foretoldRoad(CueKit k) {
        Vec3 ghost = k.vector("ghost", k.anchor().add(3.0D, 0.0D, 0.0D));
        Vec3 facing = RiftArt.unit(CueKit.flat(k.vector("facing", ghost.subtract(k.anchor()))), new Vec3(1.0D, 0.0D, 0.0D));
        int brass = SkillMaterial.CHRONOS_BRASS.packed();
        k.mesh(0, WorldMeshes.sprite(GHOST_FIGURE, ghost.add(0.0D, 0.95D, 0.0D), 0.5D, 1.9D).upright()
                .tint(brass).alpha(0.4D * k.envelope(6, 0)));
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.chime", 0.7D, 0.8D);
        }
        if (k.every(10)) {
            Vec3 side = CueKit.side(facing).multiply((k.age() / 10) % 2 == 0 ? 0.14D : -0.14D);
            Vec3 print = onGround(k, ghost).add(side);
            k.flourish(PRINT_TICKS, (int age) -> WorldMeshes.disc(MeshArt.BAND, print, 0.0D, 0.11D)
                    .tint(brass).alpha(0.45D * MeshArt.fade(age, PRINT_TICKS)));
        }
    }

    /** The ground face under {@code at}, or {@code at} itself over water or open air. */
    private static Vec3 onGround(CueKit k, Vec3 at) {
        Vec3 ground = k.groundAt(at);
        return (ground == null ? at : ground).add(0.0D, 0.02D, 0.0D);
    }
}
