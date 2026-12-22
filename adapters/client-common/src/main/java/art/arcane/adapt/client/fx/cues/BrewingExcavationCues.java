package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/** Brewing paired with Excavation: soft ground turned to quickmud, a crater dissolving inward, and brew-laced clods bursting. */
final class BrewingExcavationCues {
    private static final Id DIRT = Id.minecraft("dirt");
    private static final Id MUD_STEP = Id.minecraft("block.mud.step");
    private static final Id HONEY_SLIDE = Id.minecraft("block.honey_block.slide");
    private static final Id GRAVEL_BREAK = Id.minecraft("block.gravel.break");
    private static final Id SAND_BREAK = Id.minecraft("block.sand.break");
    private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
    private static final int MAX_SIDE = 7;
    private static final int FADE_IN = 4;
    private static final int FADE_OUT = 10;
    private static final int SINK_TICKS = 12;
    private static final int FLIGHTS = 3;
    private static final int MAX_CHIPS = 6;
    private static final int BLOCKS_PER_CHIP = 24;
    private static final int BURST_TICKS = 6;

    private BrewingExcavationCues() {
    }

    static void register(CueSet cues) {
        cues.timed("quickmud", 200, BrewingExcavationCues::quickmud);
        cues.cue("sappers_flask", 24, BrewingExcavationCues::sappersFlask);
        cues.cue("mudslinger", 10, BrewingExcavationCues::mudslinger);
    }

    /**
     * Quickmud: the patch's own ground darkens toward wet soil with a sheen of the brew, every cell its own card just
     * above the surface, and bubbles of the brew rise and pop now and then with a squelch.
     */
    static void quickmud(CueKit k) {
        int side = Math.max(1, Math.min(MAX_SIDE, k.integer("size", 3)));
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        Rgb brew = k.color("color", SkillMaterial.BREWING_GLASS);
        Id ground = k.id("block", DIRT);
        int wet = BrewDrops.mix(SkillMaterial.EXCAVATION_SOIL, brew, 0.25D);
        double alpha = 0.75D * Math.min(Math.min(1.0D, (k.age() + 1.0D) / FADE_IN), Math.max(0.0D, (ticks - k.age()) / (double) FADE_OUT));
        Id texture = TradeArt.blockTexture(ground);
        Vec3 north = new Vec3(0.0D, 0.0D, -1.0D);
        Vec3 east = new Vec3(1.0D, 0.0D, 0.0D);
        int half = side / 2;
        int index = 0;
        for (int dx = -half; dx <= half; dx++) {
            for (int dz = -half; dz <= half; dz++) {
                Vec3 centre = k.anchor().add(dx, 0.015D, dz);
                k.mesh(index++, WorldMeshes.card(texture, centre, new double[]{0.5D, 0.5D}, new double[]{0.5D, -0.5D})
                        .axis(north).across(east).tint(wet).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.sound(MUD_STEP, k.anchor(), 0.7D, 0.8D);
        }
        if (k.age() > ticks - FADE_OUT || !k.every(10)) {
            return;
        }
        Random spot = new Random(k.seed() + k.age());
        for (int bubble = 0; bubble < 1 + side / 3; bubble++) {
            Vec3 at = k.anchor().add((spot.nextDouble() - 0.5D) * side, 0.05D, (spot.nextDouble() - 0.5D) * side);
            k.point(k.dust(brew, 0.5F), at, new Vec3(0.0D, 0.03D, 0.0D));
            k.scatter(k.block(ground), at, 2, 0.15D, 0.03D);
        }
        if (k.every(20)) {
            k.sound(k.age() % 40 == 0 ? HONEY_SLIDE : MUD_STEP, k.anchor(), 0.45D, 0.85D);
        }
    }

    /**
     * Sapper's Flask: the ground sinks from the rim inward as a ring of the dug block closing on the centre and dropping
     * into the bowl, chips rolling in with each step and a few of the block flying back to the thrower.
     */
    static void sappersFlask(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        Id block = k.id("block", DIRT);
        Id texture = TradeArt.blockTexture(block);
        Vec3 top = k.anchor().add(0.0D, 0.5D, 0.0D);
        double sink = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / SINK_TICKS));
        double inner = radius * (1.0D - sink);
        double alpha = k.age() < SINK_TICKS ? 0.9D : Math.max(0.0D, 0.9D * (k.lifetime() - k.age()) / (double) (k.lifetime() - SINK_TICKS));
        k.mesh(0, WorldMeshes.disc(texture, top.add(0.0D, -sink * radius * 0.6D, 0.0D), inner, radius).segments(20)
                .tint(SkillMaterial.EXCAVATION_SOIL.packed()).alpha(alpha));
        if (k.age() < SINK_TICKS && k.every(3)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            Vec3 rim = top.add(Math.cos(angle) * Math.max(0.3D, inner), 0.0D, Math.sin(angle) * Math.max(0.3D, inner));
            int chips = Math.min(MAX_CHIPS, 2 + k.integer("count", 0) / BLOCKS_PER_CHIP);
            k.scatter(k.block(block), rim, chips, 0.2D, 0.04D);
            k.sound(k.age() % 2 == 0 ? GRAVEL_BREAK : SAND_BREAK, rim, 0.6D, 0.8D + 0.05D * k.age() / 3.0D);
        }
        Vec3 to = k.vector("to", null);
        for (int flight = 0; flight < FLIGHTS && to != null; flight++) {
            if (k.at(SINK_TICKS / 2 + flight * 2)) {
                ItemFlight.launch(k, block, top, to, 10, 0.8D, 1.0D);
            }
        }
    }

    /** Mudslinger: a vanilla-size splash ring in the brew's colour opens where the clod burst, droplets thrown off its edge. */
    static void mudslinger(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double open = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / BURST_TICKS));
        double alpha = k.age() < BURST_TICKS ? 0.85D : Math.max(0.0D, 0.85D * (k.lifetime() - k.age()) / (double) (k.lifetime() - BURST_TICKS));
        double outer = Math.max(0.2D, radius * open);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, k.anchor().add(0.0D, 0.1D, 0.0D), outer * 0.82D, outer).segments(20)
                .tint(color.packed()).alpha(alpha));
        if (k.at(0)) {
            k.sound(SPLASH_BREAK, k.anchor(), 0.35D, 1.1D);
            k.scatter(k.block(DIRT), k.anchor().add(0.0D, 0.3D, 0.0D), 3, 0.2D, 0.05D);
        }
        if (k.age() < BURST_TICKS && k.every(2)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            Vec3 edge = k.anchor().add(Math.cos(angle) * outer, 0.15D, Math.sin(angle) * outer);
            k.point(k.dust(color, 0.5F), edge, new Vec3(0.0D, 0.02D, 0.0D));
        }
    }
}
