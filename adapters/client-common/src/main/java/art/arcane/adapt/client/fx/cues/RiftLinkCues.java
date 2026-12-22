package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Arrays;

/** Rift's coded cues for taglocks, tethers, links to golems and pets, and the void saves. */
final class RiftLinkCues {
    private static final double[] SPLIT_ANGLES = {11.0D, 48.0D, 117.0D, 189.0D, 211.0D, 302.0D};
    private static final int BRIMSTONE = 0xF07A2A;
    static final int SHIFT_BUBBLES = 7;
    static final double SHIFT_SIDE = 0.55D;
    static final double SHIFT_RISE = 0.45D;
    static final double SHIFT_BELOW_SURFACE = 0.3D;
    static final double BREACH_DROP_RADIUS = 0.6D;
    private static final double[] SHIFT_BUBBLE_SIZES = {0.07D, 0.05D, 0.11D, 0.06D, 0.09D, 0.05D, 0.08D};
    private static final double BREACH_DROP_UP = 0.17D;
    private static final double BREACH_DROP_OUT = 0.03D;
    private static final double BREACH_DROP_GRAVITY = 0.04D;
    private static final int BREACH_DROP_TICKS = 9;
    private static final int FADE_KNOTS = 7;

    private RiftLinkCues() {
    }

    static void register(CueSet cues) {
        cues.cue("remote_cargo", 1, RiftLinkCues::remoteCargo);
        cues.cue("retinue_rift", 6, RiftLinkCues::retinueRift);
        cues.cue("salvage_portkey", 1, RiftLinkCues::salvagePortkey);
        cues.cue("servant_gate", 6, RiftLinkCues::servantGate);
        cues.cue("shortcut_through_hell", 1, RiftLinkCues::shortcutThroughHell);
        cues.cue("slingshot_blink", 1, RiftLinkCues::slingshotBlink);
        cues.cue("splitting_arrival", 1, RiftLinkCues::splittingArrival);
        cues.cue("surface_shift", 16, RiftLinkCues::surfaceShift);
        cues.cue("surface_shift_breach", 12, RiftLinkCues::surfaceShiftBreach);
        cues.cue("taglock_bind", 3, RiftLinkCues::taglockBind);
        cues.cue("taglock_mark", 1, RiftLinkCues::taglockMark);
        cues.cue("taglock_shock", 3, RiftLinkCues::taglockShock);
        cues.cue("taglock_swap", 1, RiftLinkCues::taglockSwap);
        cues.cue("tear", 5, RiftLinkCues::tear);
        cues.cue("tether", 3, RiftLinkCues::tether);
        cues.cue("through_cut", 2, RiftLinkCues::throughCut);
        cues.cue("trail_pearl", 1, RiftLinkCues::trailPearl);
        cues.cue("void_escape", 2, RiftLinkCues::voidEscape);
        cues.cue("void_fade", 10, RiftLinkCues::voidFade);
        cues.cue("void_fade_reveal", 6, RiftLinkCues::voidFadeReveal);
        cues.cue("void_rations", 1, RiftLinkCues::voidRations);
        cues.cue("void_shell", 1, RiftLinkCues::voidShell);
        cues.cue("waystone", 40, RiftLinkCues::waystone);
    }

    /** The golem's chest hatch opens: its sound; the flying cargo is the read. */
    private static void remoteCargo(CueKit k) {
        k.sound("minecraft:block.ender_chest.open", 0.35D, 1.3D);
    }

    /** The golem steps through: an upright tear its height opens and pinches shut. */
    private static void retinueRift(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (6 - k.age()) / 3.0D;
        RiftArt.tear(k, k.at(0.0D, 1.35D, 0.0D), k.look(), 2.7D, 1.3D, open);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.5D, 0.7D);
        }
    }

    /** A sunken container opens to a remote view: a fold lifts off it. The server plays the container's own open sound. */
    static void salvagePortkey(CueKit k) {
        RiftFolds.SALVAGE_PORTKEY.play(k, k.anchor(), 0.4D);
    }

    /** The servant rises: a grave tear opens at its feet and closes. */
    private static void servantGate(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (6 - k.age()) / 3.0D;
        RiftArt.floorTear(k, k.at(0.0D, 0.05D, 0.0D), k.look(), 1.4D, 0.8D, open);
        if (k.at(0)) {
            k.sound("minecraft:particle.soul_escape", 0.7D, 1.0D);
        }
    }

    private static void shortcutThroughHell(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
        RiftFolds.SHORTCUT_THROUGH_HELL.play(k, feet, .96, BRIMSTONE);
        k.scatter(k.brush("adapt:brimstone"), feet, 2, 0.4D, 0.03D);
        k.sound("minecraft:item.firecharge.use", 0.4D, 1.4D);
    }

    /** The blink is slung: a speedline streak runs the path. */
    private static void slingshotBlink(CueKit k) {
        Vec3 path = RiftArt.path(k);
        if (path != null) {
            RiftArt.streak(k, k.anchor(), k.anchor().add(path));
        }
        k.sound("minecraft:item.crossbow.shoot", 0.55D, 1.3D);
    }

    /** The axe lands and the ground splits: six cracks of void run out to the smash radius and close up slowly. */
    private static void splittingArrival(CueKit k) {
        Vec3 base = k.at(0.0D, 0.04D, 0.0D);
        double radius = Math.max(1.0D, k.number("radius", 2.5D));
        for (int index = 0; index < SPLIT_ANGLES.length; index++) {
            double length = radius * (index % 2 == 0 ? 1.0D : 0.75D);
            double angle = Math.toRadians(SPLIT_ANGLES[index]);
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            RiftArt.crack(k, base.add(spoke.multiply(0.25D)), spoke, length - 0.25D, 0.32D, 30);
        }
        RiftFolds.SPLITTING_ARRIVAL.play(k, base, radius);
        k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.7D);
        k.sound("minecraft:block.deepslate.break", 0.7D, 0.7D);
    }

    /**
     * A drowning player is shifted up: a slit opens and closes in the water at the feet they left, and bubbles rise
     * from it beside the path, none closer than {@link #SHIFT_BELOW_SURFACE} under the surface the player reached.
     */
    static void surfaceShift(CueKit k) {
        Vec3 feet = k.anchor();
        Vec3 path = RiftArt.path(k);
        double top = (path == null ? 2.6D : path.y()) - SHIFT_BELOW_SURFACE;
        int age = k.age();
        if (age <= 6) {
            double open = age < 3 ? Shells.ease((age + 1.0D) / 3.0D) : Shells.ease((6.0D - age) / 3.0D);
            RiftArt.floorTear(k, feet.add(0.0D, 0.02D, 0.0D), k.heading(), 1.0D, 0.5D, open);
        }
        Vec3 side = k.handSide(true);
        Vec3 wobbleAxis = CueKit.side(side);
        int surfaced = (int) Math.ceil(Math.max(0.0D, top - 0.1D) / SHIFT_RISE);
        for (int bubble = 0; bubble < SHIFT_BUBBLES; bubble++) {
            int born = bubble * 2;
            int life = Math.min(surfaced, k.lifetime() - born);
            int own = age - born;
            if (own < 0 || own >= life) {
                continue;
            }
            double rise = 0.1D + SHIFT_RISE * own;
            if (rise > top) {
                continue;
            }
            double wobble = 0.04D * Math.sin(own * 1.3D + bubble);
            Vec3 at = feet.add(side.multiply(SHIFT_SIDE)).add(wobbleAxis.multiply(wobble)).add(0.0D, rise, 0.0D);
            int tint = bubble == 2 || bubble == 5 ? SkillMaterial.SEABORNE_WATER.packed() : SkillMaterial.SEABORNE_FOAM.packed();
            double alpha = 0.5D * Math.min(1.0D, (life - own) / 4.0D);
            k.mesh(1 + bubble, WorldMeshes.sphere(MeshArt.BAND, at, SHIFT_BUBBLE_SIZES[bubble], 6, 0.0D, 1.0D).segments(8)
                    .tint(tint).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.bubble_column.upwards_inside", 0.5D, 1.4D);
        }
    }

    /**
     * The player breaks the surface: a ring of foam spreads on the water round them, four drops jump from it and fall
     * back below the waist, and a flat slit closes on the water.
     */
    static void surfaceShiftBreach(CueKit k) {
        Vec3 water = k.anchor();
        int age = k.age();
        if (age <= 10) {
            double radius = 0.4D + 0.9D * age / 10.0D;
            double alpha = 0.7D * Math.min(1.0D, (11.0D - age) / 5.0D);
            k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, water.add(0.0D, 0.02D, 0.0D), radius - 0.1D, radius).segments(24)
                    .tint(SkillMaterial.SEABORNE_FOAM.packed()).alpha(alpha));
        }
        if (age < BREACH_DROP_TICKS) {
            boolean own = k.firstPersonActor();
            for (int drop = 0; drop < 4; drop++) {
                Vec3 out = ChronosArt.spoke(45.0D + drop * 90.0D);
                double height = BREACH_DROP_UP * age - 0.5D * BREACH_DROP_GRAVITY * age * age;
                if (height < 0.0D) {
                    continue;
                }
                Vec3 at = water.add(out.multiply(BREACH_DROP_RADIUS + BREACH_DROP_OUT * age)).add(0.0D, height, 0.0D);
                double alpha = 0.8D * Math.min(1.0D, (BREACH_DROP_TICKS - age) / 3.0D) * (own ? k.nearCamera(at) : 1.0D);
                k.mesh(1 + drop, WorldMeshes.sphere(MeshArt.BAND, at, 0.045D, 6, 0.0D, 1.0D).segments(8)
                        .tint(SkillMaterial.SEABORNE_WATER.packed()).alpha(alpha));
            }
        }
        if (age <= 5) {
            RiftArt.floorTear(k, water.add(0.0D, 0.03D, 0.0D), k.heading(), 0.8D, 0.3D, Shells.ease((5.0D - age) / 5.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.4D);
            k.sound("minecraft:entity.player.splash", 0.5D, 1.3D);
        }
    }

    private static void taglockBind(CueKit k) {
        if (k.at(0)) {
            RiftFolds.TAGLOCK_BIND.play(k, k.at(0.0D, 1.0D, 0.0D), 1.0);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.charge", 0.55D, 1.4D);
        }
    }

    private static void taglockMark(CueKit k) {
        RiftFolds.TAGLOCK_MARK.play(k, k.anchor(), 0.7D);
        k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
    }

    /** The taglocked creature lands with a shock: an impact and a shard wave out to the shock radius. */
    private static void taglockShock(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.1D, 0.0D);
        double radius = Math.max(0.5D, k.number("radius", 2.5D));
        if (k.at(0)) {
            k.point(k.brush(RiftArt.IMPACT), feet, Vec3.ZERO);
            k.sound("minecraft:entity.enderman.teleport", 0.75D, 1.35D);
        }
        if (k.at(1)) {
            RiftFolds.TAGLOCK_SHOCK.play(k, feet, radius * 0.5D);
            CueMotifs.wake(k, k.brush(RiftArt.SHARD), feet, radius * 0.5D, 3, radius * 0.1D, 0.04D);
        }
    }

    /** Places trade: a shell of void shards pops round each body. */
    private static void taglockSwap(CueKit k) {
        RiftArt.pop(k, k.at(0.0D, 1.0D, 0.0D), 0.5D, 1.1D, 0xC8A0FF);
        k.sound("minecraft:entity.enderman.teleport", 0.5D, 1.1D);
    }

    /** A small tear opens and pinches shut; the flying item it goes with is the read. */
    private static void tear(CueKit k) {
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : (5 - k.age()) / 3.0D;
        RiftArt.tear(k, k.at(0.0D, 0.5D, 0.0D), k.look(), 0.8D, 0.35D, open);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
        }
    }

    /**
     * A thread from the flying pearl to whoever it will move, following the target where this client sees it. Thrown
     * from the hand without a target, it is the launch sound only.
     */
    private static void tether(CueKit k) {
        Vec3 pearl = k.anchor();
        if (!k.attached()) {
            if (k.at(0)) {
                k.sound("minecraft:entity.ender_eye.launch", 0.65D, 1.25D);
            }
            return;
        }
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 end = target.add(0.0D, 0.9D, 0.0D);
        double length = end.distance(pearl);
        if (length < 0.2D) {
            return;
        }
        RiftArt.thread(k, pearl, end, Math.min(0.6D, length * 0.04D));
    }

    /** The blink passes through and cuts: a speedline slash across the body. */
    private static void throughCut(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 slash = new Vec3(0.7D, 0.5D, 0.2D);
        if (k.at(0)) {
            RiftArt.streak(k, at.subtract(slash), at.add(slash));
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.4D);
        }
        if (k.at(1)) {
            k.scatter(k.brush("adapt:blood_drop"), at, 3, 0.15D, 0.02D);
        }
    }

    /** The trail's scent rises off the ground where the pearl will land. */
    private static void trailPearl(CueKit k) {
        if (k.attached()) {
            TrailPearlTether.draw(k);
            return;
        }
        k.scatter(k.brush("adapt:scent"), k.at(0.0D, 0.6D, 0.0D), 4, 0.6D, 0.02D);
        k.sound("minecraft:entity.fox.sniff", 0.5D, 1.0D);
    }

    /** The void lets go: a dart runs up the body, then a shell of shards breaks off it with the sound of glass. */
    private static void voidEscape(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 0.8D);
            RiftArt.streak(k, k.anchor(), k.at(0.0D, 1.9D, 0.0D));
        }
        if (k.at(1)) {
            k.sound("minecraft:block.glass.break", 0.35D, 1.6D);
            RiftArt.pop(k, chest, 0.35D, 1.0D, 0xFFFFFF);
            RiftArt.fling(k, chest, Vec3.UP, 80.0D, 4, 0.08D, 0.15D);
        }
    }

    /**
     * The player melds out of sight where they landed: two low smoke ribbons curl outward from the feet in opposite
     * directions, dark at the root and paler at the tip. Silent, so nobody hears where they went.
     */
    static void voidFade(CueKit k) {
        Vec3 feet = k.at(0.0D, 0.05D, 0.0D);
        double strength = k.envelope(2, 6);
        double curl = k.age() * 6.0D;
        for (int ribbon = 0; ribbon < 2; ribbon++) {
            double start = curl + ribbon * 180.0D;
            Vec3[] points = new Vec3[FADE_KNOTS];
            double[] widths = new double[FADE_KNOTS];
            for (int knot = 0; knot < FADE_KNOTS; knot++) {
                double t = knot / (FADE_KNOTS - 1.0D);
                points[knot] = ChronosArt.spoke(start + 70.0D * t).multiply(0.6D * t).add(0.0D, 0.25D * t * t, 0.0D);
                widths[knot] = 0.06D - 0.05D * t;
            }
            int middle = FADE_KNOTS / 2;
            k.mesh(ribbon * 2, WorldMeshes.ribbon(MeshArt.BAND, feet, Arrays.copyOfRange(points, 0, middle + 1),
                    Arrays.copyOfRange(widths, 0, middle + 1)).tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(0.6D * strength));
            k.mesh(ribbon * 2 + 1, WorldMeshes.ribbon(MeshArt.BAND, feet, Arrays.copyOfRange(points, middle, FADE_KNOTS),
                    Arrays.copyOfRange(widths, middle, FADE_KNOTS)).tint(SkillMaterial.STEALTH_WOOL.packed()).alpha(0.45D * strength));
        }
    }

    /** A melded player strikes and steps out: a small fold closes flat under their feet with a crit crack. */
    static void voidFadeReveal(CueKit k) {
        if (k.age() <= 5) {
            RiftArt.floorTear(k, k.at(0.0D, 0.03D, 0.0D), k.heading(), 0.7D, 0.3D, Shells.ease((5.0D - k.age()) / 5.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.0D);
        }
    }

    /** A pet is fed from the void: the eat sound; the flying food is the read. */
    private static void voidRations(CueKit k) {
        k.sound("minecraft:entity.generic.eat", 0.5D, 1.1D);
    }

    /** Rift Resistance is granted: its sound; the effect icon is the read. */
    private static void voidShell(CueKit k) {
        k.sound("minecraft:item.armor.equip_iron", 0.5D, 1.2D);
    }

    /** A loose thread tips down toward the waystone. */
    private static void waystone(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.25D, 1.2D);
        }
        double strength = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        double bob = Math.sin(k.age() * 0.12D) * 0.05D;
        MeshArt.taper(k, 0, 0xBD92FF, 0.075, 0.86 * strength,
                new Vec3(-0.19, bob + 0.28, -0.1), new Vec3(-0.05, 0.16, 0.07),
                new Vec3(0.04, -0.08, 0.1), new Vec3(0.13 + bob, -0.24, 0.02),
                new Vec3(0.08 + bob, -0.41, -0.05));
        if (k.every(10)) {
            k.point(k.brush(RiftArt.MOTE, "minecraft:portal"), k.anchor().add(k.gauss(0.1D), 0.0D, k.gauss(0.1D)),
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
    }
}
