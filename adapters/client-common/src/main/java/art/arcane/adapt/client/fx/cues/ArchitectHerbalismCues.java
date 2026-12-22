package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Herbalism: Field Plan and Greenhouse. */
final class ArchitectHerbalismCues {
    static final int FIELD_TICKS = 28;
    static final int SOW_TICKS = 18;
    static final int GREENHOUSE_TICKS = 24;
    static final int SPARKLE_TICKS = 10;
    static final double SOIL_THICKNESS = 0.04D;
    static final double EDGE_THICKNESS = 0.03D;
    static final double EDGE_DEPTH = 0.08D;
    static final double GROUND_LIFT = 0.03D;
    static final double MAX_SPAN = 96.0D;

    private ArchitectHerbalismCues() {
    }

    static void register(CueSet cues) {
        cues.cue("field_plan", FIELD_TICKS, ArchitectHerbalismCues::fieldPlan);
        cues.cue("greenhouse", GREENHOUSE_TICKS, ArchitectHerbalismCues::greenhouse);
    }

    private static Transform flat(Vec3 size) {
        return new Transform(Vec3.ZERO, Quat.IDENTITY, size, Quat.IDENTITY);
    }

    /**
     * Field Plan over the field's middle. Setup (mode 0): a strip of turned soil sweeps across the field row by row
     * behind a chalk edge while seed specks fall in after it, and one crop planting sound plays as the last row lands.
     * Reap (mode 1): the chalk edge sweeps the same way leaving a pale green band, with pollen rising behind it and one
     * crop break sound at the start. A circle field sweeps as a growing disc instead of a strip.
     */
    static void fieldPlan(CueKit k) {
        double width = Math.min(MAX_SPAN, Math.max(1.0D, k.number("width", 9.0D)));
        double depth = Math.min(MAX_SPAN, Math.max(1.0D, k.number("depth", 9.0D)));
        boolean circle = k.flag("circle");
        boolean reap = k.integer("mode", 0) == 1;
        int crops = k.integer("count", 0);
        double share = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / SOW_TICKS));
        double fade = k.envelope(3, 8);
        int tint = reap ? SkillMaterial.HERBALISM_POLLEN.packed() : SkillMaterial.HERBALISM_ROOT.packed();
        Vec3 ground = k.anchor().add(0.0D, GROUND_LIFT, 0.0D);
        if (k.at(0)) {
            k.sound(reap ? "minecraft:block.crop.break" : "minecraft:item.hoe.till", 0.7D, reap ? 0.9D : 1.0D);
        }
        Vec3 front;
        if (circle) {
            double radius = Math.max(width, depth) / 2.0D * share;
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground, 0.0D, Math.max(0.05D, radius)).tint(tint).alpha(0.5D * fade));
            front = ground.add(radius, 0.0D, 0.0D);
            k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground.add(0.0D, EDGE_THICKNESS, 0.0D), Math.max(0.0D, radius - EDGE_DEPTH),
                    Math.max(0.05D, radius)).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.7D * fade));
        } else {
            double reach = depth * share;
            Vec3 middle = ground.add(0.0D, 0.0D, (reach - depth) / 2.0D);
            k.mesh(0, WorldMeshes.box(middle, flat(new Vec3(width, SOIL_THICKNESS, Math.max(0.05D, reach)))).tint(tint).alpha(0.5D * fade));
            front = ground.add(0.0D, 0.0D, reach - (depth / 2.0D));
            k.mesh(1, WorldMeshes.box(front.add(0.0D, EDGE_THICKNESS, 0.0D), flat(new Vec3(width, EDGE_THICKNESS, EDGE_DEPTH)))
                    .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.7D * fade));
        }
        if (k.age() <= SOW_TICKS && k.every(2)) {
            double spread = circle ? Math.max(width, depth) / 4.0D : width / 2.0D;
            k.scatter(k.dust(reap ? SkillMaterial.HERBALISM_POLLEN : SkillMaterial.HERBALISM_LEAF, 0.5F),
                    front.add(0.0D, 0.15D, 0.0D), k.count(reap ? 5 : 4), spread, reap ? 0.05D : 0.01D);
        }
        if (!reap && k.at(SOW_TICKS)) {
            k.sound("minecraft:item.crop.plant", 0.8D, 1.0D);
        }
        if (reap && k.at(SOW_TICKS) && crops > 0) {
            k.scatter(k.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), k.anchor().add(0.0D, 0.6D, 0.0D), k.count(10),
                    Math.max(width, depth) / 4.0D, 0.04D);
        }
    }

    /**
     * Greenhouse. Pulse (mode 0): a few soft green sparkles lift off one grown plant. Reap (mode 1): a pale glass green
     * band rises floor by floor through the room's footprint, crop crumbs scatter on each floor, and one crop break
     * sound plays at the start. Registered (mode 2): a chalk outline of the room's footprint fades in and out at its
     * base with one glass chime.
     */
    static void greenhouse(CueKit k) {
        int mode = k.integer("mode", 0);
        double width = Math.min(MAX_SPAN, Math.max(1.0D, k.number("width", 5.0D)));
        double depth = Math.min(MAX_SPAN, Math.max(1.0D, k.number("depth", 5.0D)));
        double height = Math.min(MAX_SPAN, Math.max(1.0D, k.number("height", 4.0D)));
        int crops = k.integer("count", 0);
        if (mode == 0) {
            if (k.age() < SPARKLE_TICKS && k.every(3)) {
                k.scatter(k.dust(SkillMaterial.HERBALISM_LEAF, 0.4F), k.anchor().add(0.0D, 0.2D, 0.0D), k.count(3), 0.25D, 0.03D);
            }
            return;
        }
        double fade = k.envelope(3, 8);
        Vec3 base = k.anchor().add(0.0D, GROUND_LIFT, 0.0D);
        if (mode == 2) {
            double halfW = width / 2.0D;
            double halfD = depth / 2.0D;
            int chalk = SkillMaterial.ARCHITECT_CHALK.packed();
            k.mesh(0, WorldMeshes.box(base.add(0.0D, 0.0D, -halfD), flat(new Vec3(width, EDGE_THICKNESS, EDGE_DEPTH))).tint(chalk).alpha(0.8D * fade));
            k.mesh(1, WorldMeshes.box(base.add(0.0D, 0.0D, halfD), flat(new Vec3(width, EDGE_THICKNESS, EDGE_DEPTH))).tint(chalk).alpha(0.8D * fade));
            k.mesh(2, WorldMeshes.box(base.add(-halfW, 0.0D, 0.0D), flat(new Vec3(EDGE_DEPTH, EDGE_THICKNESS, depth))).tint(chalk).alpha(0.8D * fade));
            k.mesh(3, WorldMeshes.box(base.add(halfW, 0.0D, 0.0D), flat(new Vec3(EDGE_DEPTH, EDGE_THICKNESS, depth))).tint(chalk).alpha(0.8D * fade));
            if (k.at(0)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.3D);
            }
            return;
        }
        double rise = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / (GREENHOUSE_TICKS - 6.0D)));
        double level = height * rise;
        Vec3 layer = base.add(0.0D, level, 0.0D);
        k.mesh(0, WorldMeshes.box(layer, flat(new Vec3(width, EDGE_THICKNESS, depth))).tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.35D * fade));
        k.mesh(1, WorldMeshes.box(layer, flat(new Vec3(width, EDGE_THICKNESS, EDGE_DEPTH))).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.6D * fade));
        if (k.at(0)) {
            k.sound("minecraft:block.crop.break", 0.8D, 0.9D);
        }
        if (k.every(3) && rise < 1.0D) {
            k.scatter(k.dust(SkillMaterial.HERBALISM_POLLEN, 0.5F), layer.add(0.0D, 0.1D, 0.0D), k.count(Math.min(12, 4 + crops / 20)),
                    Math.min(width, depth) / 3.0D, 0.03D);
        }
    }
}
