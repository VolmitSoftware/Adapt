package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Seaborne leading Chronos: the field Undertow Hour leaves where the jet began. */
final class SeaborneChronosCues {
    static final int FIELD_TICKS = 80;

    private SeaborneChronosCues() {
    }

    static void register(CueSet cues) {
        cues.timed("undertow_hour", FIELD_TICKS, SeaborneChronosCues::undertowHour);
    }

    /**
     * Undertow Hour. Slow water ribbons turn up from the start point, two rings of water and sand spread out to the
     * field's edge, and bubbles drift upward through it for as long as it holds.
     */
    static void undertowHour(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        Vec3 base = k.anchor().add(0.0D, -0.8D, 0.0D);
        double fade = Looks.strength(k, 4.0D, 12.0D);
        Looks.swirl(k, 0, base, Math.min(radius * 0.4D, 2.0D), 1.8D, k.age() * 0.04D, fade * 0.8D,
                SkillMaterial.SEABORNE_WATER.packed());
        Looks.wave(k, 2, base.add(0.0D, 0.05D, 0.0D), 0.5D, radius, SkillMaterial.SEABORNE_WATER.packed());
        Looks.wave(k, 3, base.add(0.0D, 0.08D, 0.0D), 0.3D, radius * 0.85D, SkillMaterial.CHRONOS_SAND.packed());
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.6D, 0.8D);
            k.scatter(k.brush("minecraft:bubble_pop"), base.add(0.0D, 0.9D, 0.0D), k.count(10), radius * 0.3D, 0.04D);
            if (k.flag("land")) {
                k.scatter(k.brush("minecraft:splash"), base.add(0.0D, 0.1D, 0.0D), k.count(8), 0.6D, 0.12D);
            }
        }
        if (k.every(4) && fade > 0.1D) {
            double angle = k.age() * 1.3D;
            Vec3 drift = new Vec3(Math.cos(angle) * radius * 0.6D, 0.2D, Math.sin(angle) * radius * 0.6D);
            k.point(k.brush("minecraft:bubble"), base.add(drift), new Vec3(0.0D, 0.015D, 0.0D));
        }
    }
}
