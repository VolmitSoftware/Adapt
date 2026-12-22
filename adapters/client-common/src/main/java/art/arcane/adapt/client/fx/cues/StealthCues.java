package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Random;

/** A trace at the point of departure. Nothing follows the hidden player. */
public final class StealthCues {
    /** How far above the ground a smoke body's anchor may sit and still stand as a dome. */
    static final double GROUNDED = 0.6D;
    static final int GROWTH_TICKS = 8;
    static final int SMOKE_SHELL = mix(SkillMaterial.STEALTH_SMOKE, SkillMaterial.STEALTH_WOOL, 0.8D);
    static final int SMOKE_FLOOR = mix(SkillMaterial.STEALTH_SMOKE, SkillMaterial.STEALTH_WOOL, 0.25D);
    private static final int TONGUE_KNOTS = 8;
    private static final double TONGUE_WIDTH = 0.35D;
    private static final int HAZE_EVERY = 10;
    static final int WOUND_TICKS = 18;
    private static final int CLOD_EVERY = 8;
    private static final int CLOD_LIFE = 14;
    private static final int DROP_EVERY = 8;
    private static final Id MAGMA = Id.minecraft("magma_block");
    private static final int CLOD_SLOT = 2;
    private static final int DROP_SLOT = 6;
    private static final int GLOW_SLOT = 8;
    /** The light shade a block's own texture is drawn under in a dust cloud. */
    static final int DUST_SHADE = 0xD8D2C8;
    private static final double COS_DRIVE = Math.cos(Math.toRadians(35.0D));
    private static final double SIN_DRIVE = Math.sin(Math.toRadians(35.0D));

    /** How a wound breathes smoke: pulled out along the blow, or driven down by it before it rises. */
    enum Exhale {
        PULLED, DRIVEN
    }

    private StealthCues() {
    }

    public static void register(CueSet cues) {
        // The swap starts and ends at chest height. Never trace the path between the two bodies.
        once(cues, "swap", k -> {
            smoke(k, k.at(0, -0.78D, 0), 2);
            k.sound("minecraft:block.wool.step", 0.32D, 0.72D);
        });
        once(cues, "swap_land", k -> k.sound("minecraft:block.wool.step", 0.2D, 1.08D));
        once(cues, "shadow_step", k -> {
            smoke(k, k.at(0, -0.76D, 0), 1);
            k.sound("minecraft:entity.illusioner.mirror_move", 0.16D, 0.88D);
        });
        once(cues, "veil_enter", k -> smoke(k, k.at(0, -0.74D, 0), 1));
        once(cues, "veil_break", k -> smoke(k, k.at(0, -0.45D, 0), 2));
        once(cues, "decoy_split", k -> smoke(k, k.at(0, 0.14D, 0), 1));
        cues.cue("decoy_dissolve", 4, StealthCues::dissolve);
        cues.cue("assassinate", WOUND_TICKS, k -> {
            exhale(k, k.vector("direction", Vec3.ZERO), 1.0D, Exhale.PULLED);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.strong", 0.6D, 0.75D);
                k.sound("minecraft:block.wool.break", 0.45D, 0.6D);
            }
        });
        once(cues, "silent_pack_bite", k -> {
            k.scatter(k.brush("minecraft:crit"), k.anchor(), 2, 0.08D, 0.04D);
            k.sound("minecraft:entity.player.attack.crit", 0.42D, 0.72D);
        });
        cues.cue("pellet_land", 8, StealthCues::pelletLand);
        cues.timed("smoke_cloud", 100, StealthCues::smokeCloud);
        // Only the projectile leaves a trail.
        cues.cue("smoke_trail", 1, k -> {
            if (k.every(5)) {
                smoke(k, k.anchor(), 1);
            }
        });
        // Recovery cues originate on the recipient. A link to the source would give them away.
        quiet(cues, "umbral_recovery", "umbral_blood", "crouched_ember", "growth", "held_breath");
        StealthDetailCues.register(cues);
        StealthPairCues.register(cues);
        StealthAgilityCues.register(cues);
        StealthAxesCues.register(cues);
        StealthArchitectCues.register(cues);
        StealthBlockingCues.register(cues);
        StealthBrewingCues.register(cues);
        StealthGolemancyCues.register(cues);
        StealthHerbalismCues.register(cues);
        StealthHunterCues.register(cues);
    }

    static void once(CueSet cues, String name, CueSet.Drawing draw) {
        cues.cue(name, 1, k -> {
            if (k.at(0)) {
                draw.draw(k);
            }
        });
    }

    /** Keep older servers' ambient cues recognized, including attached cues. */
    static void quiet(CueSet cues, String... names) {
        for (String name : names) {
            cues.cue(name, 1, k -> {});
        }
    }

    static void dissolve(CueKit k) {
        if (k.at(0)) {
            smoke(k, k.at(-0.1D, -0.48D, 0), 2);
            k.sound("minecraft:block.wool.break", 0.22D, 0.75D);
        } else if (k.at(3)) {
            smoke(k, k.at(0.12D, 0.26D, 0), 1);
        }
    }

    /**
     * The Stealth smoke body of a field named {@code adapt:stealth/smoke_field}: a soft shell (a dome when the anchor
     * sits within {@link #GROUNDED} of the ground, else a sphere centred on it), three cloud lumps, a dark floor disc,
     * two smoke tongues curling out along the rim and a haze puff every 10 ticks. It swells from 0.3 to full size over
     * ticks 0 to 8 and fades over the last 10. Lumps and shell use the field volume's surfaces (200 and up), the
     * tongues surfaces 0 and 1. A {@code potion} colour tints the smoke and drips from its underside, a {@code block}
     * turns it into dust of that block with clods settling, and {@code ember} (or {@code soul}) lights its lower part
     * over a cooling crust. Returns the volume's state for looks that add to it.
     */
    static FieldLookCues.FieldVolume.Drawn smokeBody(CueKit k) {
        Vec3 ground = k.groundAt(k.anchor());
        boolean dome = ground != null && k.anchor().y() - ground.y() <= GROUNDED;
        double grow = smokeGrowth(k.age());
        Id block = k.id("block", null);
        Rgb potion = k.color("potion", null);
        int ticks = k.integer("ticks", 0);
        double life = ticks <= 0 ? 0.0D : Math.min(1.0D, k.age() / (double) ticks);
        int shell = potion == null ? SMOKE_SHELL : StealthArt.mix(Rgb.of(SMOKE_SHELL), potion, 0.3D);
        FieldLookCues.FieldVolume volume = FieldLookCues.FieldVolume.of(k).dome(dome).grow(grow);
        if (block != null) {
            Id dust = TradeArt.blockTexture(block);
            volume.tint(DUST_SHADE).shell(dust, 0.45D).floor(dust, DUST_SHADE, 0.4D).floorReach(0.6D + 0.4D * life);
        } else {
            volume.tint(shell).shell(FieldLookCues.FieldVolume.SOFT, 0.5D).floor(FieldLookCues.FieldVolume.SOFT,
                    potion == null ? SMOKE_FLOOR : potion.packed(), potion == null ? 0.3D : 0.4D);
        }
        FieldLookCues.FieldVolume.Drawn body = volume.drift(FieldLookCues.FieldVolume.Drift.CLOUD, 3).draw();
        double radius = FieldLookCues.radius(k) * grow;
        if (body.strength() <= 0.0D || body.floor() == null) {
            return body;
        }
        int tongueTint = block == null ? shell : DUST_SHADE;
        Id tongueTexture = block == null ? MeshArt.BAND : TradeArt.blockTexture(block);
        for (int tongue = 0; tongue < 2; tongue++) {
            double degrees = k.age() + tongue * 180.0D;
            Vec3 root = body.floor();
            Vec3 out = ChronosArt.spoke(degrees);
            Vec3[] points = new Vec3[TONGUE_KNOTS];
            double[] widths = new double[TONGUE_KNOTS];
            for (int knot = 0; knot < TONGUE_KNOTS; knot++) {
                double t = knot / (TONGUE_KNOTS - 1.0D);
                Vec3 along = ChronosArt.spoke(degrees + 25.0D * t);
                points[knot] = out.multiply(radius).add(along.multiply(radius * 0.5D * t))
                        .add(0.0D, 0.1D + 0.2D * t, 0.0D);
                widths[knot] = TONGUE_WIDTH * Math.sin(Math.PI * Math.max(0.1D, t));
            }
            double near = k.nearCamera(root.add(points[TONGUE_KNOTS / 2]));
            k.mesh(tongue, WorldMeshes.ribbon(tongueTexture, root, points, widths).tint(tongueTint)
                    .alpha(0.4D * body.strength() * near));
        }
        if (k.every(HAZE_EVERY)) {
            haze(k, body.floor().add(ChronosArt.spoke(k.random().nextDouble() * 360.0D).multiply(radius)), 0.3D, 0.4D, 1);
        }
        if (block != null) {
            clods(k, body, block, radius, ticks);
        }
        if (potion != null) {
            drips(k, body, potion.packed(), radius, dome);
        }
        if (k.flag("ember") || k.flag("soul")) {
            embers(k, body, radius, dome, life);
        }
        return body;
    }

    /** Clods of the thrown block dropping from the cloud's underside every 8 ticks, until its last 10 ticks. */
    private static void clods(CueKit k, FieldLookCues.FieldVolume.Drawn body, Id block, double radius, int ticks) {
        int newest = k.age() / CLOD_EVERY;
        for (int batch = Math.max(0, newest - 1); batch <= newest; batch++) {
            int start = batch * CLOD_EVERY;
            if (ticks > 0 && start > ticks - 10) {
                continue;
            }
            Random seeded = new Random(k.seed() + batch * 31L);
            Vec3 from = body.floor().add(ChronosArt.spoke(seeded.nextDouble() * 360.0D)
                    .multiply(radius * 0.6D * seeded.nextDouble())).add(0.0D, Math.max(0.4D, radius * 0.4D), 0.0D);
            int slot = CLOD_SLOT + (batch % 2) * 2;
            TradeArt.chipsOut(k, slot, from, null, block, TradeArt.Chips.settle(2, 0.02D, 0.0D, body.floor().y())
                    .size(0.08D, 0.08D), k.age() - start, CLOD_LIFE);
        }
    }

    /** Beads of the potion forming on the cloud's lower shell and falling to splat on its floor. */
    private static void drips(CueKit k, FieldLookCues.FieldVolume.Drawn body, int colour, double radius, boolean dome) {
        if (body.inside()) {
            return;
        }
        int newest = k.age() / DROP_EVERY;
        for (int bead = Math.max(0, newest - 1); bead <= newest; bead++) {
            int start = bead * DROP_EVERY;
            Random seeded = new Random(k.seed() + bead * 17L);
            Vec3 spot = ChronosArt.spoke(seeded.nextDouble() * 360.0D).multiply(radius * 0.7D * seeded.nextDouble());
            double underside = dome ? radius * 0.5D : Math.max(0.3D, k.anchor().y() - body.floor().y() - radius * 0.3D);
            Vec3 from = body.floor().add(spot).add(0.0D, underside, 0.0D);
            StealthArt.drip(k, DROP_SLOT + bead % 2, colour, from, 0.05D, 0.15D, start, body.floor().y(), DROP_EVERY,
                    0.8D * body.strength());
            if (k.age() == start + StealthArt.landing(underside)) {
                k.sound(Id.minecraft("block.bubble_column.bubble_pop"), body.floor().add(spot), 0.3D, 1.2D);
            }
        }
    }

    /** The lower part of the cloud lit by fire and a crust on its floor cooling over the cloud's life. */
    private static void embers(CueKit k, FieldLookCues.FieldVolume.Drawn body, double radius, boolean dome, double life) {
        if (body.inside()) {
            return;
        }
        boolean soul = k.flag("soul");
        int hot = (soul ? SkillMaterial.NETHER_SOUL : SkillMaterial.NETHER_EMBER).packed();
        int cold = SkillMaterial.NETHER_CRUST.packed();
        WorldMeshes.Mesh glow = dome
                ? WorldMeshes.sphere(FieldLookCues.FieldVolume.SOFT, k.anchor(), radius * 1.01D, 6, 0.3D, 0.5D)
                : WorldMeshes.sphere(FieldLookCues.FieldVolume.SOFT, k.anchor(), radius * 1.01D, 6, 0.6D, 1.0D);
        k.mesh(GLOW_SLOT, glow.segments(32).tint(hot).alpha(0.5D * body.strength()));
        double below = Math.abs(k.anchor().y() - body.floor().y());
        double reach = dome ? radius : below >= radius ? 0.0D : Math.sqrt(radius * radius - below * below);
        if (reach > 0.05D) {
            k.mesh(GLOW_SLOT + 1, WorldMeshes.disc(TradeArt.blockTexture(MAGMA), body.floor().add(0.0D, 0.01D, 0.0D), 0.0D, reach)
                    .segments(24).repeat(Shells.tiles(reach)).tint(StealthArt.mix(hot, cold, life)).alpha(0.7D * body.strength()));
        }
    }

    /**
     * A wound breathing smoke along {@code direction} (level; the camera's way to the anchor when unsent): three dark
     * tongues and black wool bits that fall and rest on the ground. {@link Exhale#PULLED} draws them out along the blow;
     * {@link Exhale#DRIVEN} forces them down for 3 ticks, then they stall, rise and thin while only the wool falls.
     */
    static void exhale(CueKit k, Vec3 direction, double scale, Exhale motion) {
        Vec3 way = StealthArt.away(k, direction);
        Vec3 wound = k.anchor();
        int age = k.age();
        boolean driven = motion == Exhale.DRIVEN;
        Vec3 fall = driven ? way.multiply(COS_DRIVE).add(0.0D, -SIN_DRIVE, 0.0D) : way.add(0.0D, 0.3D, 0.0D);
        for (int index = 0; index < 3; index++) {
            Vec3 along = CueKit.turn(way, (index - 1) * 20.0D);
            double reach;
            double lift;
            double after;
            if (driven) {
                along = along.multiply(COS_DRIVE).add(0.0D, -SIN_DRIVE, 0.0D);
                reach = 0.3D * scale * Shells.ease(Math.min(1.0D, (age + 1.0D) / 5.0D));
                after = Math.max(0.0D, (age - 5.0D) / 11.0D);
                lift = 0.25D * scale * after + reach * SIN_DRIVE * after;
            } else {
                reach = 0.4D * scale * Shells.ease(Math.min(1.0D, (age + 1.0D) / 4.0D));
                after = Math.max(0.0D, (age - 4.0D) / 6.0D);
                lift = 0.1D * scale * after;
            }
            double width = (0.12D + 0.03D * index) * scale * (driven ? 1.0D + 0.5D * after : 1.0D);
            int tint = StealthArt.mix(StealthArt.SMOKE_DARK, StealthArt.SMOKE, index / 2.0D);
            StealthArt.tongue(k, index, wound, along, reach, lift, width, tint, 0.7D * (1.0D - Math.min(1.0D, after)));
        }
        StealthArt.pieces(k, 3, wound, fall, StealthArt.BLACK_WOOL, driven ? 5 : 4, 0.1D, 0.05D, k.ground().y(), age,
                WOUND_TICKS);
        if (k.at(0)) {
            smoke(k, wound, 1);
        }
    }

    /**
     * A pellet bursting: on the ground a flat smoke ring (of the thrown block's dust when one is sent) spreads to 0.6 of
     * the cloud's radius and fades; four haze puffs leave the impact whatever it struck, with the landing sound.
     */
    static void pelletLand(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 3.5D));
        Vec3 floor = k.groundAt(k.anchor());
        boolean grounded = floor != null && k.anchor().y() - floor.y() <= GROUNDED;
        Id block = k.id("block", null);
        if (k.at(0)) {
            Id sound = k.id("sound", null);
            if (sound != null) {
                k.sound(sound, k.anchor(), 0.5D, 0.8D);
            } else {
                k.sound("minecraft:block.fire.extinguish", 0.5D, 0.65D);
            }
            CueKit.Brush puff = k.brush("adapt:stealth/haze", "minecraft:large_smoke");
            for (int index = 0; index < 4; index++) {
                Vec3 out = ChronosArt.spoke(index * 90.0D + k.random().nextDouble() * 40.0D);
                k.point(puff, k.anchor().add(0.0D, 0.1D, 0.0D), out.multiply(0.04D).add(0.0D, 0.01D, 0.0D));
            }
        }
        if (grounded && k.age() < 8) {
            double outer = 0.6D * radius * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
            Id texture = block == null ? StealthArt.VEIL : TradeArt.blockTexture(block);
            k.mesh(0, WorldMeshes.disc(texture, floor, outer * 0.75D, outer).segments(32)
                    .tint(block == null ? SMOKE_SHELL : DUST_SHADE).alpha(0.5D * (1.0D - k.age() / 8.0D)));
        }
    }

    /** How much of its full radius the smoke body has at {@code age}: 0.3 at the burst, full from tick 8. */
    static double smokeGrowth(int age) {
        return 0.3D + 0.7D * Shells.ease(age / (double) GROWTH_TICKS);
    }

    private static int mix(Rgb from, Rgb to, double share) {
        return new Rgb((int) Math.round(from.red() + (to.red() - from.red()) * share),
                (int) Math.round(from.green() + (to.green() - from.green()) * share),
                (int) Math.round(from.blue() + (to.blue() - from.blue()) * share)).packed();
    }

    static void smoke(CueKit k, Vec3 origin, int count) {
        CueKit.Brush puff = k.brush("adapt:stealth/smoke", "minecraft:smoke");
        int total = Math.min(count, k.count(count));
        for (int i = 0; i < total; i++) {
            Vec3 at = origin.add(k.gauss(0.09D), k.gauss(0.06D), k.gauss(0.09D));
            k.point(puff, at, new Vec3(k.gauss(0.006D), 0.013D + k.random().nextDouble() * 0.012D, k.gauss(0.006D)));
        }
    }

    /** One small bank of rising smoke. A larger area spreads the same puffs further apart. */
    static void haze(CueKit k, Vec3 origin, double reach, double height, int count) {
        CueKit.Brush puff = k.brush("adapt:stealth/haze", "minecraft:large_smoke").tint(k.color("tint", null));
        int total = Math.min(count, k.count(count));
        double drift = k.gauss(0.009D);
        for (int i = 0; i < total; i++) {
            Vec3 at = origin.add(k.gauss(reach * 0.36D), k.random().nextDouble() * height, k.gauss(reach * 0.36D));
            k.point(puff, at, new Vec3(drift + k.gauss(0.004D), 0.009D + k.random().nextDouble() * 0.012D, k.gauss(0.007D)));
        }
    }

    static void smokeCloud(CueKit k) {
        if (k.age() >= k.lifetime()) {
            return;
        }
        boolean overlay = k.flag("overlay");
        if (!k.every(overlay ? 12 : 6)) {
            return;
        }
        double radius = Math.max(0.4D, k.number("radius", 3.5D));
        double height = k.number("height", 0D);
        int count = overlay || k.lifetime() - k.age() < 12 ? 1 : 3;
        haze(k, k.anchor(), radius, height > 0D ? height : Math.min(1.3D, radius * 0.45D), count);
        if (k.at(0) && !overlay && k.args().has("block")) {
            k.scatter(k.block(k.id("block", null)), k.at(0, 0.12D, 0), 2, 0.2D, 0.035D);
        }
    }
}
