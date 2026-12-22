package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Brewing: Bell Jar and Distillery Row. */
final class ArchitectBrewingCues {
    static final int JAR_TICKS = 16;
    static final int ROW_TICKS = 32;
    static final int ROW_STEP = 3;
    static final int MAX_ROW = 8;
    private static final Id VEIL = Shells.texture("veil");
    private static final Id LINE = Shells.texture("line");
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();

    private ArchitectBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("bell_jar", JAR_TICKS, ArchitectBrewingCues::bellJar);
        cues.cue("distillery_row", ROW_TICKS, ArchitectBrewingCues::distilleryRow);
    }

    /**
     * Bell Jar at the splash floor, {@code radius} out, {@code height} tall, tinted {@code color}. Rising, a chalk ring
     * snaps round the splash and a pane of tinted glass light rises up the ring line in five ticks with a bright chime,
     * then thins out to the real glass. With flag {@code again} the brew washes in from the glass toward the middle at
     * half height. With flag {@code fold} the glass breaks into coloured flecks that fall from the ring.
     */
    static void bellJar(CueKit k) {
        Rgb colour = k.color("color", SkillMaterial.BREWING_GLASS);
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        double height = Math.max(1, k.integer("height", 3));
        Vec3 floor = k.anchor();
        if (k.flag("fold")) {
            if (k.at(0)) {
                int flecks = k.count(Math.min(40, (int) Math.round(6.0D * radius)));
                for (int i = 0; i < flecks; i++) {
                    Vec3 at = floor.add(spoke(i, flecks).multiply(radius)).add(0.0D, height * ((i % 3) + 1) / 4.0D, 0.0D);
                    k.point(k.dust(colour, 0.6F), at, new Vec3(0.0D, -0.08D, 0.0D));
                }
                k.sound("minecraft:block.glass.break", 0.6D, 1.3D);
            }
            return;
        }
        if (k.flag("again")) {
            double run = Shells.ease((k.age() + 1.0D) / 8.0D);
            double fade = Shells.ease((JAR_TICKS - k.age()) / 6.0D);
            k.mesh(0, WorldMeshes.disc(VEIL, floor.add(0.0D, height * 0.5D, 0.0D), radius * (1.0D - run) * 0.9D, radius * (1.0D - run * 0.85D))
                    .axis(Vec3.UP).tint(colour.packed()).alpha(0.45D * fade));
            if (k.at(0)) {
                k.sound("minecraft:entity.splash_potion.break", 0.5D, 1.4D);
            }
            return;
        }
        double rise = Shells.ease((k.age() + 1.0D) / 5.0D);
        double alpha = k.age() < 5 ? 0.6D : 0.6D * Shells.ease((JAR_TICKS - k.age()) / (JAR_TICKS - 5.0D));
        k.mesh(0, WorldMeshes.band(VEIL, floor.add(0.0D, 0.02D, 0.0D), radius, 0.0D, height * rise)
                .tint(colour.packed()).alpha(alpha));
        double chalk = Math.min(Shells.ease((k.age() + 1.0D) / 2.0D), Shells.ease((JAR_TICKS - k.age()) / 8.0D));
        k.mesh(1, WorldMeshes.disc(LINE, floor.add(0.0D, 0.03D, 0.0D), radius - 0.06D, radius + 0.06D).axis(Vec3.UP)
                .tint(CHALK).alpha(0.8D * chalk));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 1.0D, 1.2D);
        }
    }

    /**
     * Distillery Row from the source stand: {@code count} stands at {@code s0} to {@code s7}, source first. Bubbles of
     * brewing glass rise from each stand's top in turn down the line, {@link #ROW_STEP} ticks apart, each with a soft
     * glug. With flag {@code done} a finished stand gives off one bright bubble and a chime.
     */
    static void distilleryRow(CueKit k) {
        Rgb glass = SkillMaterial.BREWING_GLASS;
        if (k.flag("done")) {
            double life = Shells.ease((10.0D - k.age()) / 6.0D);
            if (life > 0.0D) {
                Vec3 bubble = k.anchor().add(0.0D, 0.4D + 0.04D * k.age(), 0.0D);
                k.mesh(0, WorldMeshes.sphere(VEIL, bubble, 0.12D).tint(glass.packed()).alpha(0.7D * life));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            }
            return;
        }
        int count = Math.max(1, Math.min(MAX_ROW, k.integer("count", 1)));
        for (int i = 0; i < count; i++) {
            Vec3 stand = k.vector("s" + i, k.anchor());
            int start = i * ROW_STEP;
            int age = k.age() - start;
            if (age < 0 || age >= 10) {
                continue;
            }
            for (int b = 0; b < 3; b++) {
                double up = Shells.ease((age + 1.0D - b * 2.0D) / 6.0D);
                if (up <= 0.0D) {
                    continue;
                }
                Vec3 bubble = stand.add(CueKit.turn(new Vec3(0.18D, 0.0D, 0.0D), 120.0D * b)).add(0.0D, 0.2D + 0.5D * up, 0.0D);
                k.mesh(i * 3 + b, WorldMeshes.sphere(VEIL, bubble, 0.06D).tint(glass.packed())
                        .alpha(0.6D * Shells.ease((10.0D - age) / 4.0D)));
            }
            if (age == 0) {
                k.sound(Id.minecraft("block.bubble_column.bubble_pop"), stand, 0.4D, 0.9D + 0.05D * i);
            }
        }
    }

    private static Vec3 spoke(int index, int count) {
        double angle = (Math.PI * 2.0D * index) / count;
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
