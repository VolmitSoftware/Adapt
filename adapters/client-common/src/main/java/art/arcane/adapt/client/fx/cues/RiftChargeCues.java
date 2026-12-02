package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A gate channel on its caster: a ring of ender eyes closes in at the feet while two void ribbons wind up the body.
 * It runs the channel's {@code ticks} and stops at once when the server ends the channel early.
 */
final class RiftChargeCues {
    static final int IN = 6;
    static final int OUT = 4;
    static final double RING_START = 2.4D;
    static final double RING_END = 0.75D;
    static final double COIL_RADIUS = 0.8D;
    static final double COIL_HEIGHT = 2.0D;
    private static final Id RING = Shells.texture("gate_ring");
    private static final Id COIL = Shells.texture("gate_coil");
    /** Ring width over its radius that keeps the strip's texels square at three repeats. */
    private static final double RING_WIDTH = Math.PI * 2.0D * 8.0D / (3.0D * 64.0D);
    private static final double RIBBON = 0.36D;
    private static final double TURNS = 1.5D;
    private static final long TICK_NANOS = 50_000_000L;
    /** When the channel on each entity was last ended early. */
    private static final Map<Integer, Long> ENDED = new ConcurrentHashMap<>();

    private RiftChargeCues() {
    }

    static void register() {
        CueRuntime.register(Id.adapt("rift/gate_charge"), (CueInstance cue) -> {
            int ticks = Math.max(IN + OUT, cue.args().integer("ticks", 80));
            Long ended = ENDED.get(cue.entityId());
            if (ended != null && ended > System.nanoTime() - cue.age() * TICK_NANOS) {
                return false;
            }
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                gateCharge(kit);
            }
            return cue.age() + 1 < ticks;
        });
        CueRuntime.register(Id.adapt("rift/gate_charge_end"), (CueInstance cue) -> {
            ENDED.put(cue.entityId(), System.nanoTime());
            return false;
        });
    }

    static void gateCharge(CueKit k) {
        int age = k.age();
        int ticks = k.lifetime();
        double progress = Math.min(1.0D, (age + 1.0D) / ticks);
        double strength = Math.min(Shells.ease((age + 1.0D) / IN), Shells.ease((double) (ticks - age) / OUT));
        Vec3 feet = k.anchor();
        double reach = RING_START - (RING_START - RING_END) * progress;
        k.mesh(0, WorldMeshes.disc(RING, feet.add(0.0D, 0.05D, 0.0D), reach * (1.0D - RING_WIDTH), reach).segments(48)
                .repeat(3.0D).turn(age * 0.05D).alpha(strength));
        double climb = COIL_HEIGHT * Shells.ease(progress);
        for (int strand = 0; strand < 2; strand++) {
            k.mesh(1 + strand, WorldMeshes.band(COIL, feet.add(0.0D, 0.15D, 0.0D), COIL_RADIUS, 0.0D, RIBBON).segments(72)
                    .sweep(0.0D, Math.PI * 2.0D * TURNS).climb(climb).repeat(2.5D * TURNS).turn(strand * Math.PI - age * 0.16D).alpha(0.92D * strength));
        }
        if (strength >= 1.0D && k.every(4)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            k.point(k.brush(RiftArt.SHARD, "minecraft:reverse_portal"), feet.add(out.multiply(reach)).add(0.0D, 0.1D, 0.0D),
                    out.multiply(-0.05D).add(0.0D, 0.03D, 0.0D));
        }
    }
}
