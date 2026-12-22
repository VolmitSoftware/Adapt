package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Brewing abilities: Rush Tonic's swirl of the refilled brew round the pickaxe head, Blackdamp's low
 * brew cloud settling into a blasted hole, and Philter Skin's ring of brew colour at the chest when an effect is
 * refused. Stone carries the action, the brew's own colour the result.
 */
final class PickaxeBrewingCues {
    static final int RUSH_TICKS = 12;
    static final int BLACKDAMP_TICKS = 200;
    static final int PHILTER_TICKS = 12;
    private static final Id VEIL = Shells.texture("veil");
    private static final double SWIRL_RADIUS = 0.22D;
    private static final double SWIRL_SPAN = 2.4D;
    private static final double SWIRL_TURN = 0.45D;
    private static final double CLOUD_HEIGHT = 0.9D;
    private static final int CLOUD_FADE_IN = 6;
    private static final int CLOUD_FADE_OUT = 10;
    private static final double RING_RADIUS = 0.45D;
    private static final double RING_GROWTH = 0.25D;

    private PickaxeBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rush_tonic", RUSH_TICKS, PickaxeBrewingCues::rushTonic);
        cues.cue("blackdamp", BLACKDAMP_TICKS, PickaxeBrewingCues::blackdamp);
        cues.cue("philter_skin", PHILTER_TICKS, PickaxeBrewingCues::philterSkin);
    }

    /**
     * A thin band of the refilled brew's colour turns once round the pickaxe head and two stone-grey droplets of it
     * fall from the head; {@code count} more than one adds a third. One very low brew bubble.
     */
    static void rushTonic(CueKit k) {
        Vec3 head = k.anchor();
        int colour = k.color("potion", SkillMaterial.BREWING_GLASS).packed();
        double life = Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((RUSH_TICKS - k.age()) / 6.0D));
        double near = k.nearCamera(head);
        double from = k.age() * SWIRL_TURN;
        k.mesh(0, WorldMeshes.arcBand(MeshArt.BAND, head, SWIRL_RADIUS, -0.02D, 0.02D, from, from + SWIRL_SPAN)
                .tint(colour).alpha(0.7D * life * near));
        double floor = BrewDrops.floorY(k, head);
        int drops = k.integer("count", 1) > 1 ? 3 : 2;
        for (int i = 0; i < drops; i++) {
            Vec3 velocity = CueKit.turn(new Vec3(0.03D, 0.02D, 0.0D), 120.0D * i);
            BrewDrops.fling(k, 1 + i, i == 0 ? SkillMaterial.PICKAXE_STONE.packed() : colour, head, velocity, 0.03D, 0.07D,
                    2 * i, floor, 6, 0.85D * near);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.15D, 1.4D);
        }
    }

    /**
     * A low cloud of the brew's colour ({@code mix} blends in a second brew) spreads from the floor of the blasted hole
     * out to {@code radius} in six ticks, holds for {@code ticks} and thins away over the last ten.
     */
    static void blackdamp(CueKit k) {
        int ticks = Math.max(CLOUD_FADE_IN + CLOUD_FADE_OUT, Math.min(BLACKDAMP_TICKS, k.integer("ticks", BLACKDAMP_TICKS)));
        if (k.age() >= ticks) {
            return;
        }
        Rgb potion = k.color("potion", SkillMaterial.BREWING_VAPOUR);
        Rgb mix = k.color("mix", potion);
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 floor = new Vec3(k.anchor().x(), BrewDrops.floorY(k, k.anchor()) + 0.02D, k.anchor().z());
        double spread = Shells.ease((k.age() + 1.0D) / CLOUD_FADE_IN);
        double fade = Shells.ease((ticks - k.age()) / (double) CLOUD_FADE_OUT);
        double sway = 0.04D * Math.sin(k.age() * 0.2D);
        k.mesh(0, WorldMeshes.disc(VEIL, floor, 0.0D, radius * spread).segments(32).axis(Vec3.UP)
                .tint(potion.packed()).alpha(0.45D * fade));
        k.mesh(1, WorldMeshes.band(VEIL, floor, radius * spread, 0.0D, CLOUD_HEIGHT + sway).segments(32)
                .tint(BrewDrops.mix(potion, mix, 0.5D)).alpha(0.3D * fade));
        k.mesh(2, WorldMeshes.disc(VEIL, floor.add(0.0D, CLOUD_HEIGHT * 0.5D + sway, 0.0D), 0.0D, radius * spread * 0.8D)
                .segments(32).axis(Vec3.UP).tint(mix.packed()).alpha(0.25D * fade));
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.9D, 0.9D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.2D, 0.8D);
        }
    }

    /** A ring of the paying brew's colour opens round the chest at {@code height} and fades; one glass chime. */
    static void philterSkin(CueKit k) {
        Vec3 chest = k.anchor().add(0.0D, k.number("height", 1.25D), 0.0D);
        Rgb colour = k.color("potion", SkillMaterial.BREWING_GLASS);
        double open = Shells.ease((k.age() + 1.0D) / 4.0D);
        double fade = Shells.ease((PHILTER_TICKS - k.age()) / 6.0D);
        double radius = RING_RADIUS + RING_GROWTH * open;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, chest, radius - 0.05D, radius + 0.05D).segments(24).axis(Vec3.UP)
                .tint(colour.packed()).alpha(0.75D * Math.min(open, fade) * k.nearCamera(chest)));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.5D);
        }
    }
}
