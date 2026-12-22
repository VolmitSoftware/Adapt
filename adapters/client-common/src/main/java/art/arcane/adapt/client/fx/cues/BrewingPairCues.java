package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/** Brewing paired with another skill: brew run off weapons, soaked into ground and water, worn on fists and gear, and carried by shields. */
final class BrewingPairCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final Id VEIL = Shells.texture("veil");
    private static final Rgb INK = Rgb.of(0x16161D);
    private static final String BUBBLE = "adapt:brewing/bubble_pop";
    private static final String BUBBLE_FALLBACK = "minecraft:bubble_pop";
    private static final int MORTAR_LIFE = 30;
    private static final int MORTAR_STEP = 2;
    private static final int MORTAR_LAYERS = 12;
    private static final int MORTAR_SOUNDS = 4;
    private static final int BASH_LIFE = 12;
    private static final int BASH_SPREAD = 6;
    private static final int MENDED_CLOSE = 12;
    private static final double MENDED_OUTER = 2.4D;
    private static final double MENDED_INNER = 0.6D;
    private static final int ECHO_MARKS = 12;
    private static final int THAW_LIFE = 8;
    private static final int STILL_GREY = 0xB8B2A0;
    private static final Id GLASS = Id.minecraft("glass");
    private static final Id WARD_GLASS = Id.minecraft("light_blue_stained_glass");

    private BrewingPairCues() {
    }

    static void register(CueSet cues) {
        cues.timed("ink_spread", 160, BrewingPairCues::inkSpread);
        cues.cue("knuckle_sparks", 11, BrewingPairCues::knuckleSparks);
        cues.cue("fist_badge", 12, BrewingPairCues::fistBadge);
        cues.timed("poisoners_cloud", 200, BrewingPairCues::poisonersCloud);
        cues.timed("mist_drip", 200, BrewingPairCues::mistDrip);
        cues.cue("spring_pad", 1, BrewingPairCues::springPad);
        cues.cue("quicksilver", 20, BrewingPairCues::quicksilver);
        cues.cue("blast_vault", 14, BrewingPairCues::blastVault);
        cues.cue("hit_and_run", 16, BrewingPairCues::hitAndRun);
        cues.cue("mortar_flask", MORTAR_LIFE, BrewingPairCues::mortarFlask);
        cues.cue("glasswork_flask", 14, BrewingPairCues::glassworkFlask);
        cues.cue("tonic_spire", 40, BrewingPairCues::tonicSpire);
        cues.cue("bash_flask", BASH_LIFE, BrewingPairCues::bashFlask);
        cues.timed("bulwark_cloud", 200, BrewingPairCues::bulwarkCloud);
        cues.timed("guard_draught", 10, BrewingPairCues::guardDraught);
        cues.cue("mended_hour", 24, BrewingPairCues::mendedHour);
        cues.cue("echo_splash", 24, BrewingPairCues::echoSplash);
        cues.cue("stopwatch_flask", 40, BrewingPairCues::stopwatchFlask);
    }

    /** Ink spreads across the water's surface as far as the water goes, a foam line riding its edge, and holds. */
    static void inkSpread(CueKit k) {
        double radius = Math.max(0.4D, k.number("radius", 3.0D));
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double grow = 1.0D - Math.pow(1.0D - Math.min(1.0D, (k.age() + 1.0D) / 9.0D), 2.0D);
        double reach = 0.4D + (radius - 0.4D) * grow;
        double hold = Math.max(0.0D, Math.min(1.0D, (ticks - k.age()) / 20.0D));
        Vec3 surface = k.anchor().add(0.0D, 0.01D, 0.0D);
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, surface, 0.0D, reach).segments(32).turn(k.age() * 0.005D)
                .tint(INK.packed()).alpha(0.75D * hold));
        if (k.age() < 14) {
            double foam = 0.6D * (1.0D - k.age() / 14.0D);
            k.mesh(1, WorldMeshes.disc(EDGE_RING, surface.add(0.0D, 0.01D, 0.0D), Math.max(0.0D, reach - 0.12D), reach).segments(48)
                    .tint(BrewDrops.mix(SkillMaterial.SEABORNE_WATER, SkillMaterial.SEABORNE_FOAM, 0.5D)).alpha(foam));
        }
        for (int drop = 0; drop < 4; drop++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 90.0D * drop + 30.0D).multiply(0.03D);
            BrewDrops.fling(k, 2 + drop, INK.packed(), surface, out.add(0.0D, 0.18D, 0.0D), 0.05D, 0.08D, 0, surface.y(), 4,
                    0.85D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.squid.squirt", 0.7D, 0.9D);
        }
    }

    /** A coated punch: a linen ring opens on the hit and brew is thrown off the far side, splatting where it lands. */
    static void knuckleSparks(CueKit k) {
        Vec3 contact = k.anchor();
        Vec3 from = k.vector("from", contact.subtract(k.heading()));
        Vec3 away = CueKit.flat(contact.subtract(from));
        away = away.lengthSquared() < 1.0E-6D ? k.heading() : away.normalize();
        int colour = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        if (k.age() < 4) {
            double grow = k.age() / 3.0D;
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, contact, 0.15D + 0.3D * grow, -0.025D, 0.025D).segments(24).axis(away)
                    .tint(SkillMaterial.UNARMED_LINEN.packed()).alpha(0.6D * (1.0D - k.age() / 4.0D)));
        }
        double floor = BrewDrops.floorY(k, contact);
        for (int drop = 0; drop < 5; drop++) {
            Vec3 throwing = CueKit.turn(away, (drop - 2) * 14.0D).add(0.0D, 0.3D, 0.0D).normalize()
                    .multiply(0.12D + 0.02D * drop);
            BrewDrops.fling(k, 1 + drop, colour, contact, throwing, 0.035D + 0.005D * drop, 0.07D, drop % 2, floor, 6, 0.9D);
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.splash", 0.3D, 1.8D);
        }
    }

    /** The drinker breathes out a curl of the brew while a linen wrap on the free wrist tightens and flicks. */
    static void fistBadge(CueKit k) {
        int colour = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        boolean freeMain = "main".equals(k.args().text("free", "off"));
        Vec3 heading = k.heading();
        if (k.at(2)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.2D, 0.8D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.wool.hit", 0.4D, 1.1D);
        }
        boolean own = k.firstPersonActor();
        if (k.age() >= 2) {
            double t = (k.age() - 2.0D) / 10.0D;
            Vec3 mouth;
            Vec3 drift;
            if (own) {
                mouth = k.anchor().add(0.0D, 1.35D, 0.0D).add(heading.multiply(0.55D)).add(BrewDrops.hand(k, false).multiply(0.2D));
                drift = heading.multiply(0.45D);
            } else {
                mouth = k.anchor().add(0.0D, 1.45D, 0.0D).add(heading.multiply(0.25D));
                drift = heading.multiply(0.45D).add(0.0D, -0.12D, 0.0D);
            }
            Vec3 curl = CueKit.side(heading).multiply(0.05D);
            Vec3[] points = new Vec3[4];
            double[] widths = new double[4];
            for (int index = 0; index < 4; index++) {
                double u = index / 3.0D;
                Vec3 point = mouth.add(drift.multiply(Math.min(1.0D, t * 1.4D) * u)).add(curl.multiply(Math.sin(u * Math.PI) * t));
                points[index] = point.subtract(k.anchor());
                widths[index] = 0.1D - 0.07D * u;
            }
            double alpha = 0.45D * Math.max(0.0D, 1.0D - t);
            if (own) {
                alpha *= k.nearCamera(mouth);
            }
            k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, widths).tint(colour).alpha(alpha));
        }
        if (own || k.age() < 3) {
            return;
        }
        Vec3 side = BrewDrops.hand(k, freeMain);
        Vec3 wrist = k.anchor().add(0.0D, 0.75D, 0.0D).add(side.multiply(0.38D));
        double fade = Math.max(0.0D, (10.0D - k.age()) / 3.0D);
        double tighten = 1.15D - 0.15D * Math.min(1.0D, (k.age() - 3.0D) / 2.0D);
        int linen = SkillMaterial.UNARMED_LINEN.packed();
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, wrist, 0.06D * tighten, -0.025D, 0.025D).segments(12).tint(linen)
                .alpha(0.8D * Math.min(1.0D, fade)));
        if (k.age() >= 4 && k.age() <= 7) {
            double flick = 0.12D * Math.sin(Math.PI * (k.age() - 4.0D) / 3.0D);
            Vec3 loose = wrist.add(side.multiply(0.06D));
            k.mesh(2, WorldMeshes.card(MeshArt.BAND, loose, new double[]{0.025D, 0.025D}, new double[]{0.0D, 0.06D + flick})
                    .axis(side.add(0.0D, -0.4D, 0.0D)).across(heading).tint(linen).alpha(0.8D));
        }
    }

    /** The Poisoner's Rack cloud: a low cloud in the brew's colour that thins as it ages, bubbles breaking at its floor. */
    static void poisonersCloud(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        FieldLookCues.FieldVolume.Drawn drawn = FieldLookCues.FieldVolume.of(k).tint(color.packed())
                .shell(FieldLookCues.FieldVolume.SOFT, 0.5D).floor(FieldLookCues.FieldVolume.SOFT, 0.5D).cylinder(0.8D)
                .drift(FieldLookCues.FieldVolume.Drift.SMOKE, 2).fade(1.0D - 0.7D * Math.min(1.0D, (double) k.age() / ticks)).draw();
        if (k.every(20) && drawn.floor() != null && drawn.strength() > 0.0D) {
            double radius = Math.max(0.5D, k.number("radius", 3.0D)) * Math.sqrt(k.random().nextDouble());
            Vec3 at = drawn.floor().add(CueKit.turn(new Vec3(radius, 0.05D, 0.0D), k.random().nextDouble() * 360.0D));
            k.point(k.brush(BUBBLE, BUBBLE_FALLBACK).tint(color), at, Vec3.ZERO);
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.2D, 1.1D);
        }
    }

    /** The Springing Mist pad: a springy stain on the ground under a low cap that gives and springs back, edged in its colour. */
    static void springPad(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        int colour = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double fade = envelope(k, k.integer("ticks", 0));
        if (fade <= 0.0D) {
            return;
        }
        Vec3 floor = k.ground();
        double cap = 0.23D + 0.05D * Math.sin(k.age() * Math.PI * 2.0D / 30.0D);
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, floor, 0.0D, radius).segments(32).turn(GearMeshes.lay(floor)).tint(colour)
                .alpha(0.35D * fade));
        k.mesh(1, WorldMeshes.lathe(VEIL, floor, new double[]{radius, radius * 0.8D, radius * 0.45D, 0.0D},
                new double[]{0.0D, cap * 0.6D, cap * 0.92D, cap}).segments(32).tint(colour).alpha(0.2D * fade));
        k.mesh(2, Shells.ring(EDGE_RING, floor.add(0.0D, 0.01D, 0.0D), radius).tint(colour).alpha(0.6D * fade));
    }

    /** A faint disc of mist that follows a reached creature, brew dripping off its flank onto it. */
    static void mistDrip(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", k.lifetime()));
        double radius = Math.max(0.3D, k.number("radius", 2.0D));
        int colour = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double fade = envelope(k, ticks);
        Vec3 floor = k.ground();
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, floor, 0.0D, radius).segments(32).turn(GearMeshes.lay(floor)).tint(colour)
                .alpha(0.2D * fade));
        k.mesh(1, Shells.ring(EDGE_RING, floor.add(0.0D, 0.01D, 0.0D), radius).tint(colour).alpha(0.45D * fade));
        if (k.firstPersonActor()) {
            return;
        }
        double middle = Math.max(0.3D, k.number("height", 1.8D)) * 0.5D;
        int cycle = k.age() / 8;
        for (int round = Math.max(0, cycle - 1); round <= cycle; round++) {
            if (round * 8 > ticks - 10) {
                continue;
            }
            Random side = new Random(k.seed() + round);
            Vec3 flank = CueKit.turn(new Vec3(0.25D, 0.0D, 0.0D), side.nextDouble() * 360.0D);
            Vec3 from = k.anchor().add(flank).add(0.0D, middle, 0.0D);
            BrewDrops.fling(k, 2 + round % 2, colour, from, Vec3.ZERO, 0.05D, 0.06D, round * 8, floor.y(), 6, 0.7D);
        }
    }

    /** Quicksilver: a thin silver swirl in brew glass circles the feet while the brewed Speed runs; one soft chime as it starts. */
    static void quicksilver(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.6D);
        }
        int level = Math.max(1, k.integer("level", 1));
        int silver = BrewDrops.mix(SkillMaterial.BREWING_GLASS, SkillMaterial.AGILITY_AIR, 0.5D);
        double rise = Shells.ease((k.age() + 1.0D) / 4.0D);
        Vec3 feet = k.anchor().add(0.0D, 0.04D, 0.0D);
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, silver, feet, Vec3.UP, 0.3D + 0.05D * level, 0.22D, k.age() * 0.3D, 0.5D * rise);
        if (k.every(6)) {
            Vec3 mote = feet.add(CueKit.turn(new Vec3(0.3D, 0.05D, 0.0D), k.age() * 37.0D));
            k.point(k.brush("adapt:brewing/fume", "minecraft:effect").tint(SkillMaterial.BREWING_GLASS), mote, new Vec3(0.0D, 0.01D, 0.0D));
        }
    }

    /**
     * Blast Vault: the splash crowns up in its colour at the takeoff, a ring of air cuts out along the ground, and a short swirl
     * follows the vault's path for its first ticks.
     */
    static void blastVault(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        Vec3 launch = k.vector("launch", new Vec3(0.0D, 1.2D, 0.0D));
        Vec3 takeoff = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.8D, 1.0D);
            k.sound("minecraft:entity.wind_charge.wind_burst", 0.6D, 1.1D);
            k.ring(k.brush("adapt:brewing/fume", "minecraft:effect").tint(color), takeoff.add(0.0D, 0.1D, 0.0D), 1.2D, k.count(16), 0.05D, 0.02D);
        }
        GearMeshes.crown(k, 0, GearMeshes.SPLASH, color.packed(), takeoff, 0.3D, 1.4D, 0.6D, 0, 8);
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, SkillMaterial.AGILITY_AIR.packed(), takeoff.add(0.0D, 0.03D, 0.0D), 0.4D, 2.2D, 0, 10);
        if (k.age() < 10) {
            Vec3 along = flight(takeoff, launch, k.age());
            GearMeshes.swirl(k, 2, GearMeshes.SWIRL, BrewDrops.mix(color, SkillMaterial.AGILITY_AIR, 0.5D), along, CueKit.flat(launch).add(0.0D, 0.3D, 0.0D),
                    0.35D, 0.3D, k.age() * 0.4D, 0.6D * (1.0D - k.age() / 10.0D));
        }
    }

    private static double clamp(double share) {
        return Math.max(0.0D, Math.min(1.0D, share));
    }

    /** Where a body thrown at {@code launch} from {@code from} is after {@code ticks}, with vanilla drag and gravity. */
    private static Vec3 flight(Vec3 from, Vec3 launch, int ticks) {
        Vec3 at = from;
        Vec3 motion = launch;
        for (int tick = 0; tick < ticks; tick++) {
            at = at.add(motion);
            motion = new Vec3(motion.x() * 0.91D, (motion.y() - 0.08D) * 0.98D, motion.z() * 0.91D);
        }
        return at;
    }

    /**
     * Hit and Run: a quick silver streak runs from the creature hit to the player, the extra Air Dash charges show as pips
     * at the player's feet, and the first streak chimes as the moves recharge.
     */
    static void hitAndRun(CueKit k) {
        Vec3 from = k.anchor().add(0.0D, 0.9D, 0.0D);
        Vec3 to = k.vector("to", from.add(0.0D, 0.6D, 2.0D));
        int pips = Math.max(0, Math.min(3, k.integer("pips", 1)));
        if (k.flag("chime") && k.at(5)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.5D);
        }
        int silver = SkillMaterial.AGILITY_AIR.packed();
        GearMeshes.streak(k, 0, GearMeshes.STRAND, silver, from, to, 0.06D, 0, 7);
        double fade = Math.min(Shells.ease(clamp((k.age() - 4.0D) / 3.0D)), Shells.ease(clamp((k.lifetime() - k.age()) / 5.0D)));
        if (fade <= 0.0D) {
            return;
        }
        Vec3 feet = to.add(0.0D, -1.0D, 0.0D);
        for (int pip = 0; pip < pips; pip++) {
            Vec3 at = feet.add(CueKit.turn(new Vec3(0.35D, 0.08D, 0.0D), 120.0D * pip + k.age() * 6.0D));
            k.mesh(1 + pip, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D).tint(BrewDrops.mix(SkillMaterial.AGILITY_AIR, SkillMaterial.BREWING_GLASS, 0.3D))
                    .alpha(0.85D * fade));
        }
    }

    /**
     * Mortar Flask: the bottle bursts in brew glass at the top of the pour, then the poured block's face rises layer by
     * layer from the bottom with a mortar rim, a puff of the block's dust and a place sound at each new layer.
     */
    static void mortarFlask(CueKit k) {
        Id block = k.id("block", Id.minecraft("cobblestone"));
        int layers = Math.max(1, Math.min(MORTAR_LAYERS, k.integer("layers", 1)));
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        int cells = Math.max(1, k.integer("cells", layers));
        Vec3 floor = k.anchor();
        Vec3 top = floor.add(0.0D, layers, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.mud.place", 0.7D, 1.0D);
        }
        GearMeshes.crown(k, 0, GearMeshes.SPLASH, SkillMaterial.BREWING_GLASS.packed(), top, 0.2D, 0.9D, 0.5D, 0, 6);
        int risen = Math.min(layers, k.age() / MORTAR_STEP + 1);
        int lastLayerAt = (layers - 1) * MORTAR_STEP;
        double fade = Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((MORTAR_LIFE - k.age()) / 8.0D));
        Vec3 surface = floor.add(0.0D, risen - 0.02D, 0.0D);
        double width = Math.min(radius, 0.6D + Math.sqrt(cells / (double) layers / Math.PI));
        k.mesh(1, WorldMeshes.disc(TradeArt.blockTexture(block), surface, 0.0D, width).segments(32)
                .turn(GearMeshes.lay(floor)).alpha(0.8D * fade));
        k.mesh(2, WorldMeshes.band(MeshArt.BAND, surface, width, -0.04D, 0.04D).segments(32)
                .tint(SkillMaterial.ARCHITECT_MORTAR.packed()).alpha(0.7D * fade));
        if (k.age() % MORTAR_STEP == 0 && k.age() <= lastLayerAt) {
            int layer = k.age() / MORTAR_STEP;
            k.scatter(k.block(block), surface.add(0.0D, 0.1D, 0.0D), k.count(6), width * 0.6D, 0.02D);
            if (layer < MORTAR_SOUNDS) {
                k.sound(layer % 2 == 0 ? "minecraft:block.stone.place" : "minecraft:block.mud.place", 0.5D, 0.9D + 0.05D * layer);
            }
        }
    }

    /**
     * Glasswork Flask: a pane of the wall's glass rises in two quick rows across the throw with a chime; with
     * {@code shatter} the wall's glass bursts into shards of the same glass that skid out over the ground.
     */
    static void glassworkFlask(CueKit k) {
        Id glass = k.id("block", Id.minecraft("light_blue_stained_glass"));
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double half = Math.max(1, k.integer("width", 5)) / 2.0D;
        int height = Math.max(1, k.integer("height", 3));
        Vec3 across = k.flag("along_x") ? new Vec3(1.0D, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, 1.0D);
        Vec3 normal = new Vec3(across.z(), 0.0D, across.x());
        Vec3 base = k.anchor();
        if (k.flag("shatter")) {
            if (k.at(0)) {
                k.sound("minecraft:block.glass.break", 0.8D, 1.0D);
            }
            for (int row = 0; row < Math.min(height, 3); row++) {
                TradeArt.chipsOut(k, row, base.add(0.0D, row + 0.5D, 0.0D), null, glass,
                        TradeArt.Chips.scatter(k.count(6), 0.18D, 0.05D, base.y() + 0.02D).tint(color.packed()), k.age(), 14);
            }
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.glass.place", 0.8D, 1.0D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.6D, 1.2D);
        }
        double rise = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 4.0D));
        double fade = Shells.ease((14.0D - k.age()) / 8.0D);
        double tall = height * rise;
        k.mesh(0, WorldMeshes.card(TradeArt.blockTexture(glass), base, new double[]{half, half}, new double[]{tall, 0.0D})
                .axis(normal).across(across).alpha(0.5D * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, base.add(0.0D, tall, 0.0D), 0.08D, -0.03D, 0.03D)
                .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.6D * fade));
    }

    /**
     * Tonic Spire: a slow column of potion swirl in the bottles' colour rises from the stand, a chalk ring on the frame
     * marks its tier, a soft beacon hum plays as it pulses and a bottle that runs dry pings once.
     */
    static void tonicSpire(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        int tier = Math.max(1, Math.min(3, k.integer("tier", 1)));
        Vec3 stand = k.anchor();
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.ambient", 0.25D, 1.2D);
            if (k.integer("emptied", 0) > 0) {
                k.sound("minecraft:block.brewing_stand.brew", 0.6D, 1.2D);
            }
        }
        if (k.every(4)) {
            double up = (k.age() % 20) / 20.0D * 2.0D;
            Vec3 mote = stand.add(CueKit.turn(new Vec3(0.18D, 0.3D + up, 0.0D), k.age() * 23.0D));
            k.point(k.brush("adapt:brewing/fume", "minecraft:entity_effect").tint(color), mote, new Vec3(0.0D, 0.03D, 0.0D));
        }
        double fade = k.envelope(6, 10);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, stand.add(0.0D, -0.5D, 0.0D), 0.5D + tier, 0.0D, 0.04D).segments(32)
                .tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(0.35D * fade));
        GearMeshes.swirl(k, 1, GearMeshes.SWIRL, BrewDrops.mix(color, SkillMaterial.BREWING_GLASS, 0.4D), stand.add(0.0D, -0.2D, 0.0D),
                Vec3.UP, 0.3D, 1.6D, k.age() * 0.15D, 0.35D * fade);
    }

    /**
     * Bash Flask: the bottle bursts in glass shards of the brew's colour at the bash contact, and a flat ring of the brew
     * runs out at shield height round the creature to the burst radius over a slate rim on the ground.
     */
    static void bashFlask(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double radius = Math.max(0.5D, k.number("radius", 2.0D));
        double height = k.number("height", 1.15D);
        Vec3 contact = k.vector("contact", k.anchor().add(0.0D, 1.0D, 0.0D));
        Vec3 floor = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.7D, 0.6D);
            k.sound("minecraft:entity.splash_potion.break", 0.5D, 0.9D);
        }
        TradeArt.chipsOut(k, 0, contact, null, GLASS, TradeArt.Chips.scatter(k.count(6), 0.14D, 0.06D, floor.y())
                .tint(color.packed()), k.age(), BASH_LIFE);
        double spread = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / BASH_SPREAD));
        double fade = k.envelope(1, 6);
        double reach = 0.4D + (radius - 0.4D) * spread;
        k.mesh(10, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, height, 0.0D), reach, -0.04D, 0.04D).segments(32)
                .tint(color.packed()).alpha(0.75D * fade));
        k.mesh(11, WorldMeshes.band(MeshArt.BAND, floor, reach, 0.0D, 0.05D).segments(32)
                .tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.5D * fade));
    }

    /**
     * Bulwark Cloud: a thin dome of the brew's colour stands over the cloud on a slate rim for the dome's life. With
     * {@code stop}, a stopped projectile sparks on the edge: a blue glass flash across the shell and glass chips thrown out.
     */
    static void bulwarkCloud(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        if (k.flag("stop")) {
            Vec3 normal = k.vector("normal", Vec3.UP);
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 1.1D);
            }
            double flash = Math.max(0.0D, 1.0D - k.age() / 4.0D);
            if (flash > 0.0D) {
                k.mesh(0, WorldMeshes.disc(MeshArt.BAND, k.anchor(), 0.0D, 0.3D).axis(normal)
                        .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.7D * flash));
            }
            TradeArt.chipsOut(k, 1, k.anchor(), normal, WARD_GLASS, TradeArt.Chips.thrown(k.count(4), 0.1D).tint(color.packed()),
                    k.age(), k.lifetime());
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        double alpha = k.number("alpha", 0.35D);
        double fade = envelope(k, k.lifetime());
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.fill", 0.8D, 0.8D);
        }
        k.mesh(0, WorldMeshes.sphere(VEIL, k.anchor(), radius, 12, 0.0D, 0.5D).segments(32).tint(color.packed())
                .alpha(alpha * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, k.ground(), radius, 0.0D, 0.12D).segments(32)
                .tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.6D * fade));
    }

    /**
     * Guard Draught: a quick drink behind the raised shield. Beads of the brew's colour puff up between the shield and the
     * body, a glint shows on the shield rim, and the drink sounds fast.
     */
    static void guardDraught(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        boolean mainHand = "main".equals(k.args().text("hand", "off"));
        Vec3 shield = k.shieldPoint(mainHand);
        Vec3 behind = shield.add(CueKit.flat(shield.subtract(k.anchor())).multiply(-0.35D));
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.drink", 0.6D, 1.7D);
        }
        double fade = k.envelope(2, 3);
        for (int bead = 0; bead < 3; bead++) {
            double lift = 0.1D + 0.08D * (k.age() + bead);
            Vec3 at = behind.add(CueKit.turn(new Vec3(0.08D, lift, 0.0D), 120.0D * bead + 25.0D * k.age()));
            k.mesh(bead, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D + 0.01D * bead).segments(8).tint(color.packed())
                    .alpha(0.7D * fade * k.firstPersonFade(at)));
        }
        if (k.age() < 4) {
            Vec3 rim = shield.add(0.0D, 0.35D, 0.0D);
            k.mesh(3, WorldMeshes.sphere(MeshArt.BAND, rim, 0.04D).segments(8).tint(SkillMaterial.BREWING_GLASS.packed())
                    .alpha(0.9D * (1.0D - k.age() / 4.0D) * k.firstPersonFade(rim)));
        }
    }

    /**
     * Mended Hour: a sand ring closes inward round the healed creature while three grains turn backwards on it, and a
     * brass ring on the ground closes with it. The first one rings a low bell.
     */
    static void mendedHour(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double width = Math.max(0.4D, k.number("radius", 0.5D));
        double close = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / MENDED_CLOSE));
        double reach = width * (MENDED_OUTER - (MENDED_OUTER - MENDED_INNER) * close);
        double fade = k.envelope(3, 6);
        if (k.flag("first") && k.at(0)) {
            k.sound("minecraft:block.bell.resonate", 0.22D, 1.6D);
        }
        Vec3 chest = k.anchor().add(0.0D, height * 0.55D, 0.0D);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, chest, reach, -0.03D, 0.03D).segments(24)
                .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.7D * fade));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, 0.04D, 0.0D), reach * 1.15D, 0.0D, 0.04D).segments(24)
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.6D * fade));
        for (int grain = 0; grain < 3; grain++) {
            Vec3 at = chest.add(CueKit.turn(new Vec3(reach, 0.0D, 0.0D), 120.0D * grain - 28.0D * k.age()));
            k.mesh(2 + grain, WorldMeshes.sphere(MeshArt.BAND, at, 0.04D).segments(8)
                    .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.9D * fade));
        }
    }

    /**
     * Echo Splash: a brass ring marks the echo spot on the ground with twelve tick marks, and a sand hand sweeps one
     * turn round it. It ticks at the start and the half, and the last tick lands as the echo breaks.
     */
    static void echoSplash(CueKit k) {
        int ticks = Math.max(1, k.integer("ticks", 20));
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        double sweep = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        double fade = k.envelope(3, 5);
        Vec3 floor = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.5D, 1.2D);
        }
        if (k.at(ticks / 2)) {
            k.sound("minecraft:block.note_block.hat", 0.5D, 1.5D);
        }
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, floor, radius, 0.0D, 0.05D).segments(48)
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.65D * fade));
        for (int mark = 0; mark < ECHO_MARKS; mark++) {
            Vec3 at = floor.add(CueKit.turn(new Vec3(radius * 0.94D, 0.06D, 0.0D), 360.0D * mark / ECHO_MARKS));
            k.mesh(1 + mark, WorldMeshes.sphere(MeshArt.BAND, at, 0.07D).segments(8)
                    .tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.85D * fade));
        }
        Vec3 hub = floor.subtract(k.anchor()).add(0.0D, 0.07D, 0.0D);
        Vec3 tip = hub.add(CueKit.turn(new Vec3(radius * 0.9D, 0.0D, 0.0D), 360.0D * sweep));
        k.mesh(1 + ECHO_MARKS, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{hub, hub.add(tip.subtract(hub).multiply(0.5D)), tip},
                new double[]{0.04D, 0.07D, 0.04D}).tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.9D * fade));
    }

    /**
     * Stopwatch Flask: a frozen mob wears a grey-sand band at its middle and a brass ring with a still hand on the
     * ground for as long as it is held, amethyst on a boss; the thaw is a quick brass ring and a tick-tock.
     */
    static void stopwatchFlask(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double width = Math.max(0.4D, k.number("radius", 0.5D));
        boolean thaw = k.flag("thaw");
        if (thaw) {
            if (k.at(0)) {
                k.sound("minecraft:block.note_block.hat", 0.5D, 1.4D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.note_block.hat", 0.4D, 1.1D);
            }
            if (k.age() >= THAW_LIFE) {
                return;
            }
            double burst = Shells.ease((k.age() + 1.0D) / THAW_LIFE);
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, 0.05D, 0.0D), width * (1.2D + 1.4D * burst), 0.0D, 0.04D)
                    .segments(24).tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(0.7D * (1.0D - burst)));
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.respawn_anchor.deplete", 0.3D, 1.8D);
        }
        double fade = k.envelope(3, 5);
        double reach = width * 1.4D;
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, height * 0.5D, 0.0D), width * 0.85D, -height * 0.5D, height * 0.5D)
                .segments(16).tint(STILL_GREY).alpha(0.3D * fade));
        int ring = k.flag("boss") ? SkillMaterial.CHRONOS_AMETHYST.packed() : SkillMaterial.CHRONOS_BRASS.packed();
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, k.anchor().add(0.0D, 0.05D, 0.0D), reach, 0.0D, 0.04D).segments(24)
                .tint(ring).alpha(0.7D * fade));
        Vec3 hub = new Vec3(0.0D, 0.07D, 0.0D);
        Vec3 tip = hub.add(0.0D, 0.0D, -reach);
        k.mesh(2, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{hub, hub.add(tip.subtract(hub).multiply(0.5D)), tip},
                new double[]{0.03D, 0.06D, 0.03D}).tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.85D * fade));
    }

    /** Fades in over 6 ticks and, with {@code ticks} known, out over the last 10. */
    private static double envelope(CueKit k, int ticks) {
        double rise = Shells.ease((k.age() + 1.0D) / 6.0D);
        return ticks <= 0 ? rise : Math.min(rise, Shells.ease((ticks - k.age()) / 10.0D));
    }
}
