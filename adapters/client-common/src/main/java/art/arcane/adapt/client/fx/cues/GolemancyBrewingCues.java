package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Brewing: Brewmaster and Censer Walk. */
final class GolemancyBrewingCues {
    private static final int BREW_TICKS = 12;
    private static final int CENSER_TICKS = 14;
    private static final int PULSE_STEPS = 6;

    private GolemancyBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("brewmaster", BREW_TICKS, GolemancyBrewingCues::brewmaster);
        cues.cue("censer_walk", CENSER_TICKS, GolemancyBrewingCues::censerWalk);
    }

    /**
     * The Sorter dips an ingredient in: a copper-and-turquoise streak runs from its hands to the stand and a glass ring
     * opens on the rim. A set recipe and a finished batch draw in the potion's own colour, the batch as a swirl of that
     * colour rising off the stand.
     */
    static void brewmaster(CueKit k) {
        Rgb tint = k.color("tint", SkillMaterial.BREWING_GLASS);
        boolean finish = k.flag("finish");
        boolean set = k.flag("set");
        double out = Shells.ease((k.age() + 1.0D) / 6.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
        if (!set && !finish) {
            Vec3 hand = k.anchor().add(k.vector("hand", Vec3.ZERO));
            MotionArt.thrust(k, 0, hand, k.anchor(), 0.07D * k.nearCamera(hand), 0, BREW_TICKS, SkillMaterial.GOLEMANCY_RUNE.packed());
        }
        int ring = finish || set ? tint.packed() : SkillMaterial.BREWING_GLASS.packed();
        k.mesh(1, WorldMeshes.disc(GolemArt.RIPPLE, k.at(0.0D, -0.35D, 0.0D), 0.1D + 0.15D * out, 0.28D + 0.32D * out).segments(20)
                .repeat(2.0D).tint(ring).alpha(0.8D * fade * (1.0D - out * 0.4D)));
        if (finish) {
            double climb = Shells.ease((k.age() - 1.0D) / 8.0D);
            k.mesh(2, WorldMeshes.band(GolemArt.LIGHT, k.at(0.0D, -0.3D, 0.0D), 0.22D, 0.0D, 0.2D + 1.0D * climb).segments(16)
                    .repeat(3.0D).scroll(k.age() * 0.02D, 0.0D).tint(tint.packed()).alpha(0.7D * fade));
        }
        if (k.at(0)) {
            k.cone(k.brush("minecraft:splash", "minecraft:poof"), k.anchor(), Vec3.UP, 50.0D, finish ? 7 : 3, 0.05D, 0.15D);
            k.sound("minecraft:block.brewing_stand.brew", 0.6D, finish ? 1.4D : 1.0D);
        }
    }

    /**
     * A brew taken by a golem and the pulses that follow: a ring of the potion's colour spreads over the ground to the
     * aura's radius, thicker with every pulse, while a column of the same colour rises round the golem's frame. The soak
     * breaks like a splash bottle; each pulse is a quiet stand sound.
     */
    static void censerWalk(CueKit k) {
        Rgb tint = k.color("tint", SkillMaterial.BREWING_GLASS);
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int pulse = Math.min(PULSE_STEPS, Math.max(0, k.integer("pulse", 0)));
        boolean soak = k.flag("soak");
        double out = Shells.ease((k.age() + 1.0D) / 9.0D);
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 5.0D);
        double width = 0.2D + 0.06D * pulse;
        Vec3 floor = k.ground().add(0.0D, 0.03D, 0.0D);
        k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, floor, Math.max(0.1D, radius * out - width), radius * out).segments(32)
                .repeat(radius).tint(tint.packed()).alpha(0.65D * fade));
        k.mesh(1, WorldMeshes.band(GolemArt.LIGHT, floor, 0.55D, 0.0D, soak ? 1.6D * Shells.ease((k.age() + 1.0D) / 7.0D) : 0.9D)
                .segments(20).repeat(3.0D).scroll(k.age() * 0.02D, 0.0D).tint(tint.packed()).alpha(0.55D * fade));
        if (k.at(0)) {
            if (soak) {
                k.cone(k.brush("minecraft:splash", "minecraft:poof"), k.at(0.0D, 1.0D, 0.0D), Vec3.UP, 65.0D, 8, 0.08D, 0.22D);
                k.sound("minecraft:entity.splash_potion.break", 0.6D, 1.1D);
            } else {
                k.sound("minecraft:block.brewing_stand.brew", 0.3D, 1.1D);
            }
        }
    }
}
