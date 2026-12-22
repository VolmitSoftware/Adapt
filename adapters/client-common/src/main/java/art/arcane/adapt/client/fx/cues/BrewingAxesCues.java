package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing paired with Axes: the widened Cleave crescent, the shudder of a grove, and the thread a rending blow runs along. */
final class BrewingAxesCues {
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final Id OAK_SAPLING = Id.minecraft("oak_sapling");
    private static final Id SWEEP = Id.minecraft("entity.player.attack.sweep");
    private static final Id STRIP = Id.minecraft("item.axe.strip");
    private static final Id SCRAPE = Id.minecraft("item.axe.scrape");
    private static final int SWEEP_TICKS = 4;
    private static final int THREAD_TICKS = 3;
    private static final int MAX_THREADS = 8;

    private BrewingAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("splitting_draught", 12, BrewingAxesCues::splittingDraught);
        cues.cue("grove_tonic", 14, BrewingAxesCues::groveTonic);
        cues.cue("rending_mist", 8, BrewingAxesCues::rendingMist);
    }

    /**
     * The widened Cleave: a crescent in the brew's colour sweeps across the whole arc at waist height over steel, then
     * fades, with a few droplets of the brew thrown off its ends.
     */
    static void splittingDraught(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        double half = Math.toRadians(Math.max(1.0D, k.number("half", 60.0D)));
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 facing = Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F);
        Vec3 waist = k.anchor().add(0.0D, 0.9D, 0.0D);
        if (k.at(0)) {
            k.sound(SWEEP, k.anchor(), 0.8D, 1.0D);
            k.sound(STRIP, k.anchor(), 0.35D, 1.2D);
        }
        double centre = Math.atan2(-facing.z(), facing.x());
        double sweep = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / SWEEP_TICKS));
        double alpha = k.age() < SWEEP_TICKS ? 1.0D : Math.max(0.0D, (k.lifetime() - k.age()) / (double) (k.lifetime() - SWEEP_TICKS));
        double from = centre - half;
        double to = from + 2.0D * half * sweep;
        k.mesh(0, WorldMeshes.arcBand(MeshArt.BAND, waist, radius, -0.08D, 0.08D, from, to).segments(16)
                .tint(SkillMaterial.AXES_STEEL.packed()).alpha(0.6D * alpha));
        k.mesh(1, WorldMeshes.arcBand(MeshArt.BAND, waist, radius * 1.004D, -0.06D, 0.06D, from, to).segments(16)
                .tint(color.packed()).alpha(0.85D * alpha));
        if (k.age() < SWEEP_TICKS) {
            double angle = to;
            Vec3 tip = waist.add(Math.cos(angle) * radius, 0.0D, -Math.sin(angle) * radius);
            k.point(k.dust(color, 0.5F), tip, new Vec3(0.0D, -0.02D, 0.0D));
        }
    }

    /**
     * A tree about to come down in the grove: gold dust shakes loose up its trunk and bark chips fall, then, when the
     * leaves gave saplings, they pop out of the canopy.
     */
    static void groveTonic(CueKit k) {
        Rgb gold = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 base = k.anchor();
        if (k.integer("phase", 0) == 1) {
            if (k.at(0)) {
                k.sound("minecraft:item.crop.plant", 0.5D, 1.2D);
            }
            int saplings = Math.min(3, Math.max(1, k.integer("count", 1)));
            k.scatter(k.item(OAK_SAPLING), base.add(0.0D, 0.6D, 0.0D), saplings, 0.3D, 0.12D);
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.55D, 0.85D);
        }
        double height = Math.min(8.0D, Math.max(1.0D, k.integer("logs", 4)));
        if (k.every(2)) {
            double shake = 0.12D * (1.0D - k.progress());
            for (int puff = 0; puff < 3; puff++) {
                double up = k.random().nextDouble() * height;
                Vec3 at = base.add((k.random().nextDouble() - 0.5D) * 2.0D * shake, up - 0.4D, (k.random().nextDouble() - 0.5D) * 2.0D * shake);
                k.scatter(k.dust(gold, 0.6F), at, 2, 0.35D, 0.02D);
            }
            k.scatter(k.block(OAK_LOG), base.add(0.0D, height * 0.5D, 0.0D), 2, 0.3D, 0.02D);
        }
    }

    /** A thin thread in the brew's colour from the struck creature to each creature the blow splits to, for two ticks. */
    static void rendingMist(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 from = k.vector("from", k.anchor());
        int count = Math.min(MAX_THREADS, k.integer("count", 0));
        for (int thread = 0; thread < count; thread++) {
            Vec3 to = k.vector("t" + thread, null);
            if (to == null) {
                continue;
            }
            if (k.at(thread % 3)) {
                k.sound(SCRAPE, to, 0.35D, 1.2D + 0.05D * thread);
            }
            if (k.age() < THREAD_TICKS) {
                Vec3[] points = {from.subtract(k.anchor()), from.add(to.subtract(from).multiply(0.5D)).add(0.0D, 0.08D, 0.0D)
                        .subtract(k.anchor()), to.subtract(k.anchor())};
                k.mesh(thread, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, new double[]{0.035D, 0.03D, 0.035D})
                        .tint(color.packed()).alpha(0.8D));
            }
        }
    }
}
