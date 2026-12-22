package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The cues of Herbalism's abilities with Brewing: a ring of the harmful effect's colour turning over round the torso and
 * shifting to its opposite when the gut ferments it, and a flower bed's mist spreading out over the ground as it grows
 * and swelling on every pulse. Steeped Meal's own cue takes its tint from {@link #effectTint}.
 */
final class HerbalismBrewingCues {
    private static final double TORSO = 1.0D;
    private static final double BODY_RADIUS = 0.45D;
    private static final int SHIFT_TICKS = 8;
    private static final int SPREAD_TICKS = 12;
    private static final double MIST_LIFT = 0.45D;
    private static final double MIST_ALPHA = 0.16D;

    private HerbalismBrewingCues() {
    }

    static void register(CueSet cues) {
        cues.timed("fermented_gut", 40, HerbalismBrewingCues::fermentedGut);
        cues.timed("physic_garden", 28, HerbalismBrewingCues::physicGarden);
    }

    /** The vanilla colour of a potion effect; brewing vapour for an effect with none and for no effect at all. */
    static Rgb effectTint(@Nullable Id effect) {
        if (effect == null) {
            return SkillMaterial.BREWING_VAPOUR;
        }
        return switch (effect.path()) {
            case "speed" -> Rgb.of(0x33EBFF);
            case "slowness" -> Rgb.of(0x8BAFE0);
            case "haste" -> Rgb.of(0xD9C043);
            case "mining_fatigue" -> Rgb.of(0x4A4217);
            case "strength" -> Rgb.of(0xFFC700);
            case "weakness" -> Rgb.of(0x484D48);
            case "poison" -> Rgb.of(0x87A363);
            case "regeneration" -> Rgb.of(0xCD5CAB);
            case "resistance" -> Rgb.of(0x9146F0);
            case "fire_resistance" -> Rgb.of(0xFF9900);
            case "water_breathing" -> Rgb.of(0x98DAC0);
            case "night_vision" -> Rgb.of(0xC2FF66);
            case "blindness", "darkness" -> Rgb.of(0x292721);
            case "nausea" -> Rgb.of(0x551D4A);
            case "hunger" -> Rgb.of(0x587653);
            case "wither" -> Rgb.of(0x352A27);
            case "levitation" -> Rgb.of(0xCEFFFF);
            case "slow_falling" -> Rgb.of(0xF3CFB9);
            case "absorption" -> Rgb.of(0x2552A5);
            case "health_boost" -> Rgb.of(0xF87D23);
            default -> SkillMaterial.BREWING_VAPOUR;
        };
    }

    private static Rgb mix(Rgb from, Rgb to, double share) {
        double t = Math.max(0.0D, Math.min(1.0D, share));
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * t),
                (int) Math.round(from.green() + (to.green() - from.green()) * t),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * t));
    }

    /**
     * Waiting: two bands of the harmful effect's colour turn at different heights round the torso. Flipping: they
     * change to the opposite colour over a few ticks, climb and thin out, and a ring of it opens on the ground.
     */
    private static void fermentedGut(CueKit k) {
        boolean flip = k.flag("flip");
        Rgb harm = effectTint(k.id("from", null));
        Rgb good = k.id("to", null) == null ? harm : effectTint(k.id("to", null));
        Rgb tint = flip ? mix(harm, good, (k.age() + 1.0D) / SHIFT_TICKS) : harm;
        Vec3 body = k.anchor().add(0.0D, TORSO, 0.0D);
        double fade = k.envelope(3, 6) * k.firstPersonFade(body);
        double climb = flip ? Shells.ease((k.age() + 1.0D) / Math.max(1, k.lifetime())) * 0.5D : 0.0D;
        double turn = k.age() * 0.35D;
        for (int band = 0; band < 2; band++) {
            double height = -0.25D + 0.5D * band + 0.12D * Math.sin(turn + band * Math.PI) + climb;
            k.mesh(band, WorldMeshes.band(MeshArt.BAND, body.add(0.0D, height, 0.0D), BODY_RADIUS + 0.04D * band, 0.0D, 0.1D)
                    .tint(tint.packed()).alpha((flip ? 0.55D : 0.4D) * fade * (1.0D - climb)));
        }
        if (k.every(2) && fade > 0.0D) {
            double angle = Math.toDegrees(turn);
            for (int mote = 0; mote < 2; mote++) {
                Vec3 round = HerbalismArt.round(angle + mote * 180.0D).multiply(BODY_RADIUS);
                k.point(k.dust(tint, 0.8F), body.add(round).add(0.0D, -0.3D + 0.6D * mote + climb, 0.0D),
                        new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
        if (flip) {
            double open = Shells.ease((k.age() + 1.0D) / Math.max(1, k.lifetime()));
            Vec3 floor = k.groundAt(k.anchor());
            if (floor != null) {
                k.mesh(2, WorldMeshes.disc(MeshArt.BAND, floor, 0.3D + 0.6D * open, 0.4D + 0.6D * open)
                        .tint(good.packed()).alpha(0.4D * fade));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.brewing_stand.brew", 0.5D, 1.1D);
            }
            if (k.at(2)) {
                k.sound("minecraft:entity.player.burp", 0.6D, 1.0D);
            }
        }
    }

    /**
     * Growing: a ring of leaf green spreads over the ground out to the bed's rim as petals lift off it. Every pulse
     * after: a faint mist of the potion's colour hangs just above the flowers and swells while it hums.
     */
    private static void physicGarden(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Rgb tint = k.color("tint", SkillMaterial.BREWING_VAPOUR);
        boolean pulse = k.flag("pulse");
        Vec3 ground = k.ground();
        double fade = k.envelope(3, 8);
        double swell = pulse ? 0.75D + 0.25D * Math.sin(Math.PI * Math.min(1.0D, (k.age() + 1.0D) / k.lifetime())) : 1.0D;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground.add(0.0D, MIST_LIFT, 0.0D), 0.0D, radius * 0.92D * swell)
                .tint(tint.packed()).alpha(MIST_ALPHA * fade));
        if (!pulse && k.age() < SPREAD_TICKS + 4) {
            double spread = Shells.ease((k.age() + 1.0D) / SPREAD_TICKS);
            double rim = radius * spread;
            k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground, Math.max(0.0D, rim - 0.4D), rim)
                    .tint(SkillMaterial.HERBALISM_LEAF.packed()).alpha(0.45D * fade));
            if (k.every(2)) {
                for (int petal = 0; petal < 3; petal++) {
                    Vec3 at = ground.add(HerbalismArt.round(k.random().nextDouble() * 360.0D).multiply(rim));
                    k.point(k.brush("adapt:leaf_fall", "minecraft:cherry_leaves").tint(tint), at.add(0.0D, 0.1D, 0.0D),
                            new Vec3(0.0D, 0.03D, 0.0D));
                }
            }
        }
        if (k.at(0)) {
            if (pulse) {
                k.sound("minecraft:block.beehive.work", 0.2D, 0.9D);
            } else {
                k.sound("minecraft:block.flowering_azalea.place", 0.9D, 1.0D);
            }
        }
    }
}
