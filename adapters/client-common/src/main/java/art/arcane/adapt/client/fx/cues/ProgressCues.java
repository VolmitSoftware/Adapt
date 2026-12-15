package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.Palette;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The client paints continuous ribbons through the same points used by the display rigs. */
final class ProgressCues {
    private static final Id LINE = Shells.texture("line");
    private static final Id STAR = Shells.texture("star");
    private static final int SAMPLES = 2 * ProgressMagic.TRAIL_TICKS + 1;

    private ProgressCues() {
    }

    static void register(CueSet cues) {
        cues.cue("level_up", ProgressMagic.LEVEL_UP.ticks(), k -> draw(k, ProgressMagic.LEVEL_UP));
        cues.cue("learn", ProgressMagic.LEARN.ticks(), k -> draw(k, ProgressMagic.LEARN));
        cues.cue("discover", ProgressMagic.DISCOVER.ticks(), k -> draw(k, ProgressMagic.DISCOVER));
        cues.cue("masterwork", ProgressMagic.MASTERWORK.ticks(), k -> draw(k, ProgressMagic.MASTERWORK));
    }

    static void draw(CueKit k, ProgressMagic magic) {
        boolean rank = magic == ProgressMagic.LEVEL_UP;
        Id skill = rank ? k.id("lead", skill(k)) : skill(k);
        Id partner = rank ? k.id("partner", null) : null;
        Id mastery = rank ? k.id("mastery", null) : null;
        Rgb tint = skill == null ? null : Palette.color(skill);
        int primary = tint == null ? ProgressMagic.GOLD : tint.packed();
        Id brush = Shells.texture(magic.brush(skill).modelName());
        int slot = 0;
        var paths = mastery == null ? magic.flights(skill, k.integer("level", 1), partner)
                : ProgressMagic.mastery(skill, mastery);
        for (ProgressMagic.Flight flight : paths) {
            Id tip = flight.gold() && partner != null ? Shells.texture(magic.brush(partner).modelName()) : brush;
            int color = flight.gold() ? ProgressMagic.GOLD : primary;
            if (k.during(flight.start(), flight.end() + ProgressMagic.TRAIL_TICKS)) {
                Vec3[] points = new Vec3[SAMPLES];
                double[] widths = new double[SAMPLES];
                double[] fades = new double[SAMPLES];
                for (int i = 0; i < SAMPLES; i++) {
                    double lag = i * 0.5;
                    points[i] = flight.trailPoint(k.age(), lag);
                    widths[i] = flight.thickness(k.age(), lag);
                    fades[i] = 1 - lag / ProgressMagic.TRAIL_TICKS;
                }
                k.mesh(slot, WorldMeshes.ribbon(LINE, k.anchor(), points, widths).fades(fades).tint(color));
                for (int i = 0; i < SAMPLES; i++) {
                    widths[i] *= 0.22;
                }
                k.mesh(slot + 1, WorldMeshes.ribbon(LINE, k.anchor(), points, widths).fades(fades)
                        .tint(ProgressMagic.IVORY).alpha(0.76));
            }
            slot += 2;
            for (int i = 0; i < ProgressMagic.SPARKS; i++) {
                ProgressMagic.Spark spark = flight.spark(i, k.age());
                if (spark.size() > 0.001) {
                    k.mesh(slot + i, WorldMeshes.sprite(i == 0 ? tip : STAR, k.anchor().add(spark.at()), spark.size(), spark.size())
                            .turn(spark.turn()).tint(i % 2 == 0 ? ProgressMagic.IVORY : color));
                }
            }
            slot += ProgressMagic.SPARKS;
        }
    }

    private static Id skill(CueKit k) {
        Id skill = k.id("skill", null);
        Id adaptation = k.id("adaptation", null);
        if (skill == null && adaptation != null && adaptation.path().indexOf('/') > 0) {
            skill = Id.of(adaptation.namespace(), adaptation.path().substring(0, adaptation.path().indexOf('/')));
        }
        return skill == null ? k.skill() : skill;
    }
}
