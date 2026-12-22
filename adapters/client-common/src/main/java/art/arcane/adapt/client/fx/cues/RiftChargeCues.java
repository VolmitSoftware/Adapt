package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueInstance;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A gate channel on its caster: a loose hem gathers at the feet and lifts into two uneven folds, over a floor tear at
 * the spot the caster rises from. Both run the channel's {@code ticks} and stop at once when the server ends the
 * channel early.
 */
final class RiftChargeCues {
    static final int IN = 6;
    static final int OUT = 4;
    private static final long TICK_NANOS = 50_000_000L;
    /** When the channel on each entity was last ended early. */
    private static final Map<Integer, Long> ENDED = new ConcurrentHashMap<>();

    private RiftChargeCues() {
    }

    static void register() {
        channel(Id.adapt("rift/gate_charge"), RiftChargeCues::gateCharge);
        channel(Id.adapt("rift/gate_floor"), RiftGroundCues::gateFloor);
        CueRuntime.register(Id.adapt("rift/gate_charge_end"), (CueInstance cue) -> {
            ENDED.put(cue.entityId(), System.nanoTime());
            return false;
        });
    }

    /** A cue on the caster that runs the channel's {@code ticks} unless the channel on that entity ended after it began. */
    private static void channel(Id id, CueSet.Drawing drawing) {
        CueRuntime.register(id, (CueInstance cue) -> {
            int ticks = Math.max(IN + OUT, cue.args().integer("ticks", 80));
            Long ended = ENDED.get(cue.entityId());
            if (ended != null && ended > System.nanoTime() - cue.age() * TICK_NANOS) {
                return false;
            }
            CueKit kit = CueKit.of(cue, ticks);
            if (kit != null) {
                drawing.draw(kit);
            }
            return cue.age() + 1 < ticks;
        });
    }

    /** The hem folds climbing the caster; skipped through the caster's own eyes, where they would sweep the screen. */
    static void gateCharge(CueKit k) {
        if (k.firstPersonActor()) {
            return;
        }
        int age = k.age();
        int ticks = k.lifetime();
        double progress = Math.min(1.0D, (age + 1.0D) / ticks);
        double strength = Math.min(Shells.ease((age + 1.0D) / IN), Shells.ease((double) (ticks - age) / OUT));
        double gather = Shells.ease(progress);
        double reach = 1.8 - 1.35 * gather;
        Vec3 along = k.heading();
        Vec3 cross = CueKit.side(along);
        for (int side : new int[]{-1, 1}) {
            double sway = 0.21 * Math.sin(age * 0.17 + side);
            double climb = (side < 0 ? 2.1 : 1.57) * gather;
            Vec3 out = cross.multiply(side);
            MeshArt.taper(k, side + 1, side < 0 ? 0xA977EF : 0x693EC4, 0.095, 0.78 * strength,
                    out.multiply(reach).add(along.multiply(0.36)).add(0, 0.045, 0),
                    out.multiply(0.62 + sway).add(along.multiply(0.12)).add(0, 0.09 + 0.23 * climb, 0),
                    out.multiply(0.41).add(along.multiply(-0.22)).add(0, 0.11 + 0.48 * climb, 0),
                    out.multiply(0.57 - sway).add(along.multiply(-0.46)).add(0, 0.13 + 0.74 * climb, 0),
                    out.multiply(0.3 - sway).add(along.multiply(-0.55)).add(0, 0.23 + climb, 0));
        }
    }
}
