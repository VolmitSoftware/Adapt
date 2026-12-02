package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.Palette;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Progression moments drawn as rune rings and light in the skill's colour: a level up, an adaptation learned and a
 * first discovery.
 */
final class ProgressCues {
    private static final Id RUNES = Shells.texture("rune_band");
    private static final Id LIGHT = Shells.texture("light_rise");
    private static final Id STAR = Shells.texture("star");
    private static final int GOLD = 0xFFD86B;
    private static final int LEVEL_UP = 34;
    private static final int LEARN = 30;
    private static final int DISCOVER = 26;
    private static final Vec3 LEAN_A = new Vec3(0.45D, 1.0D, 0.2D);
    private static final Vec3 LEAN_B = new Vec3(-0.35D, 1.0D, -0.5D);

    private ProgressCues() {
    }

    static void register(CueSet cues) {
        cues.cue("level_up", LEVEL_UP, ProgressCues::levelUp);
        cues.cue("learn", LEARN, ProgressCues::learn);
        cues.cue("discover", DISCOVER, ProgressCues::discover);
    }

    /**
     * A rune ring opens on the ground round the player, a pillar of light climbs from it past the head, a second ring
     * lifts through the body, and a star opens above as they fade.
     */
    private static void levelUp(CueKit k) {
        int age = k.age();
        int tint = tint(k);
        Vec3 feet = k.anchor();
        double strength = Math.min(Shells.ease((age + 1.0D) / 5.0D), Shells.ease((LEVEL_UP - age) / 10.0D));
        double open = Shells.ease((age + 1.0D) / 8.0D);
        k.mesh(0, WorldMeshes.disc(RUNES, feet.add(0.0D, 0.04D, 0.0D), 0.55D + 0.25D * open, 0.8D + 0.45D * open).segments(40)
                .repeat(3.0D).turn(age * 0.05D).tint(tint).alpha(strength));
        double climb = Shells.ease((age - 2.0D) / 14.0D);
        k.mesh(1, WorldMeshes.band(LIGHT, feet, 0.72D, 0.0D, 0.2D + 2.4D * climb).segments(32).repeat(4.0D)
                .scroll(age * 0.01D, 0.0D).tint(tint).alpha(0.8D * strength));
        double lift = Shells.ease((age - 6.0D) / 18.0D);
        double liftFade = Math.min(Shells.ease((age - 5.0D) / 4.0D), Shells.ease((LEVEL_UP - 4.0D - age) / 8.0D));
        k.mesh(2, WorldMeshes.band(RUNES, feet.add(0.0D, 0.2D + 1.9D * lift, 0.0D), 0.62D, -0.14D, 0.14D).segments(32).repeat(2.0D)
                .turn(-age * 0.09D).tint(tint).alpha(liftFade));
        double star = Shells.ease((age - 16.0D) / 6.0D) * Shells.ease((LEVEL_UP - age) / 8.0D);
        k.mesh(3, WorldMeshes.sprite(STAR, feet.add(0.0D, 2.55D, 0.0D), 0.5D + 0.5D * star, 0.5D + 0.5D * star).turn(age * 0.04D)
                .tint(tint).alpha(star));
    }

    /**
     * Two leaning rune rings close in on the player's chest, turning against each other, and a star opens where they
     * meet.
     */
    private static void learn(CueKit k) {
        int age = k.age();
        int tint = tint(k);
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        double strength = Math.min(Shells.ease((age + 1.0D) / 5.0D), Shells.ease((LEARN - age) / 8.0D));
        double close = Shells.ease((age + 1.0D) / 18.0D);
        double radius = 1.7D - 1.05D * close;
        k.mesh(0, WorldMeshes.band(RUNES, chest, radius, -0.13D, 0.13D).axis(LEAN_A).segments(36).repeat(3.0D)
                .turn(age * 0.12D).tint(tint).alpha(strength));
        k.mesh(1, WorldMeshes.band(RUNES, chest, radius * 0.86D, -0.11D, 0.11D).axis(LEAN_B).segments(36).repeat(3.0D)
                .turn(-age * 0.15D).tint(tint).alpha(strength));
        double star = Shells.ease((age - 14.0D) / 5.0D) * Shells.ease((LEARN - age) / 8.0D);
        k.mesh(2, WorldMeshes.sprite(STAR, chest, 0.4D + 0.7D * star, 0.4D + 0.7D * star).turn(-age * 0.05D).tint(tint)
                .alpha(star));
    }

    /** A rune ring runs out along the ground from the player and a short curtain of light rises behind it. */
    private static void discover(CueKit k) {
        int age = k.age();
        int tint = tint(k);
        Vec3 feet = k.anchor();
        double out = Shells.ease((age + 1.0D) / 16.0D);
        double strength = Math.min(Shells.ease((age + 1.0D) / 4.0D), Shells.ease((DISCOVER - age) / 10.0D));
        double radius = 0.5D + 1.5D * out;
        k.mesh(0, WorldMeshes.disc(RUNES, feet.add(0.0D, 0.04D, 0.0D), radius, radius + 0.36D).segments(48)
                .repeat(Math.max(2.0D, Math.round(radius * 2.5D))).turn(age * 0.03D).tint(tint).alpha(strength));
        k.mesh(1, WorldMeshes.band(LIGHT, feet, radius * 0.9D, 0.0D, 0.9D).segments(40).repeat(Math.max(3.0D, Math.round(radius * 3.0D)))
                .tint(tint).alpha(0.6D * strength));
    }

    /** The colour of the cue's skill, by its {@code skill} argument, the skill of its {@code adaptation} or its owner, else gold. */
    private static int tint(CueKit k) {
        Id skill = k.id("skill", null);
        Id adaptation = k.id("adaptation", null);
        if (skill == null && adaptation != null && adaptation.path().indexOf('/') > 0) {
            skill = Id.of(adaptation.namespace(), adaptation.path().substring(0, adaptation.path().indexOf('/')));
        }
        if (skill == null) {
            skill = k.skill();
        }
        Rgb color = skill == null ? null : Palette.color(skill);
        return color == null ? GOLD : color.packed();
    }
}
