package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Excavation: Spoil Line, Cut and Fill and Berm Wave. */
final class ArchitectExcavationCues {
    static final int SPOIL_TICKS = 14;
    static final int GRADE_TICKS = 40;
    static final int BERM_TICKS = 12;
    static final int MAX_CLODS = 3;
    static final double CLOD_SIZE = 0.14D;
    private static final Id DIRT = Id.minecraft("dirt");

    private ArchitectExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.cue("spoil_line", SPOIL_TICKS, ArchitectExcavationCues::spoilLine);
        cues.cue("cut_and_fill", GRADE_TICKS, ArchitectExcavationCues::cutAndFill);
        cues.cue("berm_wave", BERM_TICKS, ArchitectExcavationCues::bermWave);
    }

    /**
     * Spoil Line at the dug block. The dug block's chips puff once, then up to three clods of {@code block} lift and arc
     * to the guide cell at offset {@code to} over {@code travel} ticks, a little apart. Where the first lands a chalk dust
     * ring fades and a soft rooted dirt whump plays.
     */
    static void spoilLine(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 to = k.vector("to", new Vec3(0.0D, 1.0D, 0.0D));
        int travel = Math.max(2, Math.min(SPOIL_TICKS - 3, k.integer("travel", 8)));
        int clods = Math.min(MAX_CLODS, Math.max(1, k.integer("count", 1)));
        if (k.at(0)) {
            k.scatter(k.block(block), k.anchor(), k.count(6), 0.25D, 0.08D);
            k.sound("minecraft:block.rooted_dirt.break", 0.5D, 0.9D);
        }
        Id texture = TradeArt.blockTexture(block);
        double rise = 1.0D + Math.min(4.0D, to.length() * 0.25D);
        for (int clod = 0; clod < clods; clod++) {
            int age = k.age() - clod;
            if (age < 0 || age > travel) {
                continue;
            }
            double flown = Shells.ease(age / (double) travel);
            Vec3 at = k.anchor().add(to.x() * flown, to.y() * flown + rise * Math.sin(Math.PI * flown), to.z() * flown);
            k.mesh(clod, WorldMeshes.lathe(texture, at, new double[]{0.0D, CLOD_SIZE, CLOD_SIZE, 0.0D},
                            new double[]{CLOD_SIZE, CLOD_SIZE, -CLOD_SIZE, -CLOD_SIZE})
                    .segments(5).turn(age * 0.5D));
        }
        if (k.at(travel)) {
            Vec3 landed = k.anchor().add(to.x(), to.y(), to.z());
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.6F), landed, k.count(6), 0.3D, 0.02D);
            k.ring(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), landed.add(0.0D, -0.45D, 0.0D), 0.55D, k.count(8), 0.0D, 0.0D);
            k.sound("minecraft:block.rooted_dirt.place", 0.7D, 0.7D);
        }
    }

    /**
     * Cut and Fill over the guide from {@code min} to {@code max} at the finished level. A sweep of soil chips runs
     * across the pad, far side to near side, over the first half; fill steps of soil dust rise with soft gravel sounds
     * every four ticks through the second half; at the end a chalk dust outline marks the finished pad once.
     */
    static void cutAndFill(CueKit k) {
        Vec3 min = k.vector("min", k.anchor());
        Vec3 max = k.vector("max", k.anchor());
        int half = GRADE_TICKS / 2;
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.8D, 0.8D);
        }
        if (k.age() < half && k.integer("cut", 0) > 0) {
            double z = min.z() + (max.z() - min.z()) * (k.age() + 0.5D) / half;
            for (int step = 0; step < 6; step++) {
                double x = min.x() + (max.x() - min.x()) * (step + 0.5D) / 6.0D;
                k.scatter(k.block(DIRT), new Vec3(x, min.y() + 0.2D, z), k.count(2), 0.4D, 0.05D);
            }
        }
        if (k.age() >= half && k.integer("fill", 0) > 0 && k.every(4)) {
            Vec3 centre = new Vec3((min.x() + max.x()) / 2.0D, min.y(), (min.z() + max.z()) / 2.0D);
            k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.7F), centre, k.count(10),
                    Math.max(1.0D, (max.x() - min.x()) / 3.0D), 0.03D);
            k.sound("minecraft:block.gravel.place", 0.5D, 1.1D);
        }
        if (k.at(GRADE_TICKS - 2)) {
            for (int step = 0; step <= 8; step++) {
                double t = step / 8.0D;
                k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), new Vec3(min.x() + (max.x() - min.x()) * t, min.y() + 0.1D, min.z()), 1, 0.0D, 0.0D);
                k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), new Vec3(min.x() + (max.x() - min.x()) * t, min.y() + 0.1D, max.z()), 1, 0.0D, 0.0D);
                k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), new Vec3(min.x(), min.y() + 0.1D, min.z() + (max.z() - min.z()) * t), 1, 0.0D, 0.0D);
                k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), new Vec3(max.x(), min.y() + 0.1D, min.z() + (max.z() - min.z()) * t), 1, 0.0D, 0.0D);
            }
        }
    }

    /**
     * Berm Wave at the wave's end. Raised: the crest rears up as a row of {@code width} soil clods rising across the path
     * over six ticks, then sets with a deep crunch and a chalk line along its foot. With {@code slam} a mob hitting the
     * berm throws soil chips and clod dust; with {@code crumble} the berm falls back to dust once.
     */
    static void bermWave(CueKit k) {
        Id block = k.id("block", DIRT);
        if (k.flag("slam")) {
            if (k.at(0)) {
                k.scatter(k.block(block), k.anchor(), k.count(10), 0.35D, 0.12D);
                k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.7F), k.anchor(), k.count(6), 0.3D, 0.05D);
                k.sound("minecraft:block.gravel.break", 0.8D, 0.7D);
            }
            return;
        }
        if (k.flag("crumble")) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.EXCAVATION_SOIL, 0.8F), k.anchor(), k.count(Math.min(24, k.integer("cells", 8) * 2)), 1.5D, 0.02D);
                k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.8D);
            }
            return;
        }
        Vec3 along = k.vector("along", new Vec3(1.0D, 0.0D, 0.0D));
        Vec3 across = new Vec3(-along.z(), 0.0D, along.x());
        int width = Math.max(1, k.integer("width", 5));
        double height = Math.max(1, k.integer("height", 2));
        Id texture = TradeArt.blockTexture(block);
        if (k.age() <= 6) {
            double risen = Shells.ease((k.age() + 1.0D) / 7.0D);
            for (int column = 0; column < width; column++) {
                double offset = column - (width - 1) / 2.0D;
                Vec3 at = k.anchor().add(across.x() * offset, -0.5D + height * risen * 0.5D, across.z() * offset);
                k.mesh(column, WorldMeshes.lathe(texture, at, new double[]{0.0D, CLOD_SIZE * 2.0D, CLOD_SIZE * 2.0D, 0.0D},
                                new double[]{CLOD_SIZE * 2.0D, CLOD_SIZE * 2.0D, -CLOD_SIZE * 2.0D, -CLOD_SIZE * 2.0D})
                        .segments(5).turn(column + k.age() * 0.4D).alpha(Math.min(1.0D, (7.0D - k.age()) / 3.0D)));
            }
        }
        if (k.at(0)) {
            k.scatter(k.block(block), k.anchor(), k.count(12), width * 0.4D, 0.1D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.rooted_dirt.place", 1.0D, 0.5D);
            k.sound("minecraft:block.gravel.break", 0.7D, 0.6D);
            for (int column = 0; column < width; column++) {
                double offset = column - (width - 1) / 2.0D;
                k.scatter(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F),
                        k.anchor().add(across.x() * offset - along.x() * 0.6D, -0.45D, across.z() * offset - along.z() * 0.6D), 1, 0.0D, 0.0D);
            }
        }
    }
}
