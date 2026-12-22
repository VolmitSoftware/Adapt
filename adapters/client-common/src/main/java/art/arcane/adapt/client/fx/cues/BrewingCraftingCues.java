package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Brewing led by the crafting bench: potions poured into gear, finished bottles packed together, and a flask laid out as a grid. */
final class BrewingCraftingCues {
    private static final int INFUSE_LIFE = 14;
    private static final int VIALS_LIFE = 12;
    private static final int MOSAIC_LIFE = 30;
    private static final int RING_TICKS = 12;
    private static final int LOUD_CELLS = 3;
    private static final Vec3[] BOTTLES = {new Vec3(0.31D, 0.0D, 0.0D), new Vec3(-0.16D, 0.0D, 0.27D), new Vec3(-0.16D, 0.0D, -0.27D)};

    private BrewingCraftingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("infused_gear", INFUSE_LIFE, BrewingCraftingCues::infusedGear);
        cues.cue("compact_vials", VIALS_LIFE, BrewingCraftingCues::compactVials);
        cues.cue("mosaic_flask", MOSAIC_LIFE, BrewingCraftingCues::mosaicFlask);
    }

    /**
     * Infusing: a small bottle tips over the hand and pours beads of the brew onto a warm iron seam that takes the
     * potion's colour. Running out: a thin vapour ring lifts off the wearer and fades.
     */
    static void infusedGear(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        Vec3 at = k.anchor();
        if ("spent".equals(k.args().text("kind", "infuse"))) {
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.3D, 0.8D);
            }
            double rise = Math.min(1.0D, k.age() / (double) INFUSE_LIFE);
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, 0.9D + 0.5D * rise, 0.0D), 0.35D + 0.2D * rise, -0.03D, 0.03D)
                    .segments(24).tint(BrewDrops.mix(potion, SkillMaterial.BREWING_VAPOUR, 0.5D))
                    .alpha(0.5D * k.envelope(3, 8) * k.firstPersonFade(at.add(0.0D, 1.2D, 0.0D))));
            return;
        }
        double fade = k.firstPersonFade(at);
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.fill", 0.6D, 1.1D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.smithing_table.use", 0.4D, 1.3D);
        }
        double tip = Math.min(1.0D, k.age() / 5.0D);
        Vec3 neck = at.add(0.0D, 0.35D, 0.0D);
        k.mesh(0, WorldMeshes.lathe(MeshArt.BAND, neck, new double[]{0.0D, 0.07D, 0.07D, 0.03D, 0.03D},
                        new double[]{0.0D, 0.0D, 0.12D, 0.16D, 0.22D})
                .axis(new Vec3(Math.sin(tip * 2.0D), Math.cos(tip * 2.0D), 0.0D)).tint(SkillMaterial.BREWING_GLASS.packed())
                .alpha(0.6D * k.envelope(2, 5) * fade));
        double floor = at.y() - 0.05D;
        for (int bead = 0; bead < 3; bead++) {
            BrewDrops.fling(k, 1 + bead, potion.packed(), neck.add(0.05D, 0.05D, 0.0D), new Vec3(0.01D * (bead - 1), 0.02D, 0.0D),
                    0.03D, 0.08D, 3 + bead * 2, floor, 4, 0.8D * fade);
        }
        double seam = k.envelope(6, 6);
        k.mesh(5, WorldMeshes.band(MeshArt.BAND, at, 0.22D, -0.02D, 0.02D).segments(20)
                .tint(BrewDrops.mix(SkillMaterial.CRAFTING_WARM_IRON, potion, Math.min(1.0D, Math.max(0.0D, (k.age() - 5) / 5.0D))))
                .alpha(0.7D * seam * fade));
    }

    /** A finished batch packs together: one bead rises from each bottle neck and they meet over the stand. */
    static void compactVials(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        int bottles = Math.max(1, Math.min(BOTTLES.length, k.integer("bottles", BOTTLES.length)));
        Vec3 stand = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.3D, 1.5D);
        }
        if (k.at(8)) {
            k.sound("minecraft:ui.stonecutter.select_recipe", 0.35D, 1.4D);
        }
        double meet = Math.min(1.0D, k.age() / 8.0D);
        double fade = k.envelope(2, 4);
        Vec3 top = stand.add(0.0D, 0.55D, 0.0D);
        for (int index = 0; index < bottles; index++) {
            Vec3 neck = stand.add(BOTTLES[index]).add(0.0D, 0.15D, 0.0D);
            Vec3 bead = neck.add(top.subtract(neck).multiply(meet));
            k.mesh(index, WorldMeshes.sphere(MeshArt.BAND, bead, 0.05D, 6, 0.0D, 1.0D).segments(8).tint(potion.packed())
                    .alpha(0.8D * fade));
        }
        k.mesh(3, WorldMeshes.band(MeshArt.BAND, top, 0.08D + 0.04D * k.integer("stack", 4) / 16.0D, -0.015D, 0.015D)
                .segments(16).tint(SkillMaterial.CRAFTING_WARM_IRON.packed()).alpha(0.6D * Math.max(0.0D, meet - 0.5D) * 2.0D * fade));
    }

    /**
     * The flask breaks as a grid of splashes: each cell lays its own ring and stain in its potion's colour on the
     * ground, a tick after the one before, from the centre outward. A lingering cell's stain stays a little longer.
     */
    static void mosaicFlask(CueKit k) {
        String[] cells = k.args().text("cells", "").split(";");
        int step = Math.max(0, k.integer("step", 1));
        double spacing = k.number("spacing", 3.0D);
        Vec3 heading = k.vector("forward", new Vec3(0.0D, 0.0D, 1.0D));
        double ring = Math.max(1.0D, spacing * 0.5D);
        if (k.age() < RING_TICKS) {
            Vec3 floor = k.groundAt(k.anchor());
            Vec3 at = floor == null ? k.anchor() : floor;
            double fade = 1.0D - (double) k.age() / RING_TICKS;
            double reach = spacing * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / RING_TICKS));
            k.mesh(200, WorldMeshes.band(MeshArt.BAND, at, 0.3D + reach, 0.0D, 0.08D * fade).segments(36)
                    .tint(SkillMaterial.BREWING_GLASS.packed()).alpha(0.5D * fade));
        }
        for (int index = 0; index < cells.length && index * 3 + 2 < 200; index++) {
            String[] fields = cells[index].split(",");
            if (fields.length < 4) {
                continue;
            }
            double x;
            double z;
            int colour;
            boolean lingering;
            try {
                x = Double.parseDouble(fields[0]);
                z = Double.parseDouble(fields[1]);
                colour = Integer.parseInt(fields[2]);
                lingering = "1".equals(fields[3]);
            } catch (NumberFormatException malformed) {
                continue;
            }
            int start = index * step;
            int t = k.age() - start;
            if (t < 0) {
                continue;
            }
            Vec3 point = k.anchor().add(x, 0.0D, z);
            Vec3 floor = k.groundAt(point);
            Vec3 at = floor == null ? point : floor;
            if (t == 0) {
                k.sound("minecraft:entity.splash_potion.break", index < LOUD_CELLS ? 0.9D : 0.35D, 0.95D + 0.02D * index);
            }
            double grow = Shells.ease(Math.min(1.0D, (t + 1.0D) / 5.0D));
            double out = Math.max(0.0D, 1.0D - (double) t / RING_TICKS);
            k.mesh(index * 3, WorldMeshes.band(MeshArt.BAND, at, 0.3D + (ring - 0.3D) * grow, 0.0D, 0.12D * out).segments(28)
                    .tint(colour).alpha(0.7D * out));
            int stainTicks = lingering ? MOSAIC_LIFE : RING_TICKS + 6;
            double stain = Math.max(0.0D, 1.0D - (double) t / stainTicks);
            k.mesh(index * 3 + 1, WorldMeshes.disc(GearMeshes.SPLAT, at, 0.0D, 0.6D * grow).segments(16)
                    .turn(GearMeshes.lay(at) + Math.atan2(heading.x(), heading.z())).tint(colour).alpha(0.55D * stain));
            if (t < 6) {
                Vec3 lift = new Vec3(0.0D, 0.18D, 0.0D);
                BrewDrops.fling(k, index * 3 + 2, colour, at.add(0.0D, 0.1D, 0.0D), lift, 0.05D, 0.1D, start, at.y(), 4,
                        0.8D);
            }
        }
    }
}
