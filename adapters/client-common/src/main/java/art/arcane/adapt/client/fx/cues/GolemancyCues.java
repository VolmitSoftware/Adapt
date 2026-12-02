package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Golemancy's coded cues, sized for tiny golems: one short read per ability, sound alone for golem work. */
public final class GolemancyCues {
    private static final Rgb FROST = Rgb.of(0xE6F7FF);
    private static final Rgb SHIELD = Rgb.of(0x7FD6FF);
    private static final double RESTING = 1.0E-4D;
    private static final Rgb CARE = Rgb.of(0xFF9FB8);
    private static final Rgb GRIT = Rgb.of(0xC4B9A4);

    private GolemancyCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("pin_snow", 3, GolemancyCues::pinSnow);
        cues.cue("node_place", 6, GolemancyCues::nodePlace);
        cues.cue("animus_crack", 1, GolemancyCues::animusCrack);
        cues.cue("bell", 1, GolemancyCues::bell);
        cues.cue("bind", 60, GolemancyCues::bind);
        cues.cue("blade_trail", 1, GolemancyCues::bladeTrail);
        cues.cue("bone_legion", 6, GolemancyCues::boneLegion);
        cues.cue("chop", 1, GolemancyCues::chop);
        cues.cue("colossus", 1, GolemancyCues::colossus);
        cues.cue("command", 3, GolemancyCues::command);
        cues.cue("frost_shard", 20, GolemancyCues::frostShard);
        cues.cue("frost_shatter", 1, GolemancyCues::frostShatter);
        cues.cue("guard_stance", 7, GolemancyCues::guardStance);
        cues.cue("heavy_crit", 1, GolemancyCues::heavyCrit);
        cues.cue("kennel", 10, GolemancyCues::kennel);
        cues.cue("mend", 1, GolemancyCues::mend);
        cues.cue("page_fold", 8, GolemancyCues::pageFold);
        cues.cue("scrap", 1, GolemancyCues::scrap);
        cues.cue("shadow_step", 1, GolemancyCues::shadowStep);
        cues.cue("shield_flash", 1, GolemancyCues::shieldFlash);
        cues.cue("sink", 12, GolemancyCues::sink);
        cues.cue("squash", 1, GolemancyCues::squash);
        cues.cue("stasis", 1, GolemancyCues::stasis);
        cues.cue("thread", 12, GolemancyCues::thread);
        cues.cue("void_ripple", 1, GolemancyCues::voidRipple);
        cues.cue("wake", 1, GolemancyCues::wake);
        cues.cue("whet", 1, GolemancyCues::whet);
        cues.cue("work", 1, GolemancyCues::work);
        GolemancyHitCues.register(cues);
        GolemancyPairCues.register(cues);
    }

    /** The wreck cracks open: bone shards spit out with a soul's sigh. */
    private static void animusCrack(CueKit k) {
        k.cone(k.brush("adapt:bone_shard"), k.at(0, 0.3D, 0), Vec3.UP, 75.0D, 8, 0.1D, 0.25D);
        k.sound("minecraft:block.bone_block.break", 0.7D, 0.7D);
        k.sound("minecraft:particle.soul_escape", 0.8D, 1.0D);
    }

    /** The primed bell, as sound only: the cue sits at the player's head. */
    private static void bell(CueKit k) {
        k.sound("minecraft:block.bell.use", 0.8D, 1.2D);
    }

    /** Threads of animus wind round the golem and draw toward its core while the binding channels. */
    private static void bind(CueKit k) {
        double tighten = k.attached() ? Math.max(0.2D, 0.6D - 0.005D * k.age()) : 0.6D - 0.4D * k.progress();
        if (k.every(4)) {
            k.spiral(k.brush("adapt:animus"), k.anchor(), Vec3.UP, tighten, 0.9D, 1.5D, 6, k.age() * 24.0D, 0.0D, -0.01D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.chain.place", 0.5D, 1.4D);
        }
    }

    /** A tinted blade arc cuts across the struck mob. */
    private static void bladeTrail(CueKit k) {
        Rgb tint = k.color("color", Rgb.of(0xB01818));
        double degrees = k.number("yaw", 0.0D);
        Vec3 facing = new Vec3(-Math.sin(Math.toRadians(degrees)), 0.0D, Math.cos(Math.toRadians(degrees)));
        k.arc(k.dust(tint, 1.0F), k.anchor(), facing, 0.6D, 90.0D, 6, 0.03D, 0.0D);
    }

    /** Bones circle down into the servant's ribcage with a rattle. */
    private static void boneLegion(CueKit k) {
        k.spiral(k.brush("adapt:bone_shard"), k.at(0, 0.8D - 0.15D * k.age(), 0), Vec3.UP, 0.5D, 0.05D, 0.3D, 4, k.age() * 40.0D, -0.02D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.skeleton.ambient", 0.6D, 0.6D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.bone_block.place", 0.5D, 0.9D);
        }
    }

    /** A lumber golem's chop, as sound only. */
    private static void chop(CueKit k) {
        k.sound("minecraft:item.axe.strip", 0.5D, 1.4D);
    }

    /** Rock chips kick up under the stomp while the ground shock rolls out. */
    private static void colossus(CueKit k) {
        k.cone(k.brush("adapt:rock_chip"), k.at(0, 0.1D, 0), Vec3.UP, 70.0D, 8, 0.15D, 0.3D);
        k.sound("minecraft:entity.iron_golem.attack", 0.8D, 0.6D);
        k.sound("minecraft:entity.generic.explode", 0.25D, 1.4D);
    }

    /** A ping ring closes on the golem that took the signal. */
    private static void command(CueKit k) {
        k.ring(k.brush("adapt:animus"), k.at(0, 0.1D, 0), 1.2D - 0.35D * k.age(), 10, 0.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bit", 0.6D, 1.6D);
        }
    }

    /** Ice crumbs break off the shard in flight and fall away behind it, over a thin line of rime. */
    private static void frostShard(CueKit k) {
        if (k.motion().lengthSquared() < RESTING) {
            return;
        }
        Vec3 back = k.motion().multiply(-0.15D);
        int crumbs = k.count(1, k.envelope(3, 0));
        for (int i = 0; i < crumbs; i++) {
            k.point(splinter(k), k.anchor().add(k.gauss(0.05D), k.gauss(0.05D), k.gauss(0.05D)),
                    back.add(k.gauss(0.02D), k.gauss(0.02D), k.gauss(0.02D)));
        }
        if (k.every(2)) {
            k.point(k.dust(FROST, 0.5F), k.anchor(), Vec3.ZERO);
        }
    }

    /**
     * The shard bursts on what it hit: ice splinters rebound off the struck face, chips of ice drop from it, and on a
     * block a patch of rime spreads over the face.
     */
    static void frostShatter(CueKit k) {
        Vec3 flight = k.vector("direction", Vec3.ZERO);
        Vec3 normal = k.vector("normal", struckFace(flight));
        Vec3 rebound = flight.lengthSquared() < 1.0E-6D ? normal
                : flight.normalize().subtract(normal.multiply(2.0D * flight.normalize().dot(normal))).add(normal);
        Vec3 point = k.anchor().add(normal.multiply(0.08D));
        k.cone(splinter(k), point, rebound, 50.0D, 9, 0.12D, 0.32D);
        k.cone(k.block(Id.minecraft("packed_ice")), point, normal, 70.0D, 5, 0.04D, 0.14D);
        if (k.args().vector("normal", null) != null) {
            k.disc(k.dust(FROST, 0.7F), k.anchor().add(normal.multiply(0.04D)), normal, 0.35D, 8, 0.02D, 0.0D);
        }
        k.sound("minecraft:block.glass.break", 0.4D, 1.7D);
        k.sound("minecraft:block.powder_snow.break", 0.5D, 1.3D);
    }

    /** A guess at the face a shot flying along {@code flight} struck, for a hit that names none: the axis it mostly flew against. */
    private static Vec3 struckFace(Vec3 flight) {
        double x = Math.abs(flight.x());
        double y = Math.abs(flight.y());
        double z = Math.abs(flight.z());
        if (x < 1.0E-6D && y < 1.0E-6D && z < 1.0E-6D) {
            return Vec3.UP;
        }
        if (y >= x && y >= z) {
            return new Vec3(0.0D, -Math.signum(flight.y()), 0.0D);
        }
        return x >= z ? new Vec3(-Math.signum(flight.x()), 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, -Math.signum(flight.z()));
    }

    private static CueKit.Brush splinter(CueKit k) {
        return k.brush("adapt:frost_splinter", "minecraft:snowflake");
    }

    /**
     * The guardian plants its feet: dust jumps from under them and a wall of ward plates unfolds toward the threat, from
     * the middle out, rising to its trunk, standing there and shrinking away.
     */
    private static void guardStance(CueKit k) {
        double yaw = Math.toRadians(k.number("yaw", 0.0D));
        double height = k.number("height", 1.0D);
        if (k.at(0)) {
            k.ring(k.brush("adapt:dustwave").tint(GRIT), k.at(0, 0.05D, 0), 0.45D, 6, 0.0D, 0.0D);
            k.sound("minecraft:entity.iron_golem.step", 0.6D, 0.7D);
            k.sound("minecraft:item.shield.block", 0.4D, 0.8D);
        }
        if (k.age() % 2 != 0) {
            return;
        }
        int step = k.age() / 2;
        CueKit.Brush plate = k.brush("adapt:ward_plate", "minecraft:enchant").tint(SHIELD);
        double radius = 0.45D + 0.2D * height;
        for (int side = step == 0 ? 1 : -1; side <= 1; side += 2) {
            double angle = yaw + side * step * Math.toRadians(100.0D / 6.0D);
            Vec3 spoke = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            k.point(plate, k.at(0, 0.2D * height, 0).add(spoke.multiply(radius)), new Vec3(0.0D, 0.035D * height, 0.0D));
        }
    }

    /** An impact ring sets on the big target with a heavy crit. */
    private static void heavyCrit(CueKit k) {
        k.ring(k.brush("adapt:impact_ring"), k.at(0, 1.0D, 0), 0.6D, 6, 0.0D, 0.0D);
        k.sound("minecraft:entity.player.attack.crit", 0.7D, 0.7D);
    }

    /** Rivet sparks pop as the patch is pressed on. */
    private static void mend(CueKit k) {
        k.cone(k.brush("adapt:gear_spark"), k.at(0, 0.6D, 0), Vec3.UP, 60.0D, 6, 0.05D, 0.12D);
        k.sound("minecraft:block.chain.place", 0.5D, 1.6D);
    }

    /** The book folds into the rune, as sound only: the cue sits at the player's head. */
    private static void pageFold(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.7D, 1.1D);
        }
        if (k.at(7)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.6D);
        }
    }

    /** A scrapper golem takes gear apart, as sound only. */
    private static void scrap(CueKit k) {
        k.sound("minecraft:entity.item.break", 0.6D, 0.8D);
    }

    /** A sentry steps out of the shade, as sound only; the ambush beat draws on the victim. */
    private static void shadowStep(CueKit k) {
        k.sound("minecraft:entity.enderman.teleport", 0.3D, 1.8D);
    }

    /** The shield face lights in an arc toward the threat. */
    private static void shieldFlash(CueKit k) {
        k.arc(k.dust(SHIELD, 1.0F), k.at(0, 0.8D, 0), k.heading(), 0.65D, 100.0D, 8, 0.0D, 0.0D);
        k.sound("minecraft:item.shield.block", 0.6D, 1.4D);
    }

    /** The ground funnels down round the golem in shrinking clod rings. */
    private static void sink(CueKit k) {
        if (k.every(4)) {
            double t = k.age() / 11.0D;
            k.spiral(k.brush("adapt:dirt_clod"), k.at(0, 0.1D - 0.4D * t, 0), Vec3.UP, 1.2D - 1.0D * t, 0.01D, 0.0D, 8, k.age() * 25.0D, -0.03D, -0.04D);
        }
        if (k.every(6)) {
            k.sound("minecraft:block.gravel.break", 0.5D, 0.6D);
        }
    }

    /** The golem takes the springboard landing, as sound only; the launch draws at the player. */
    private static void squash(CueKit k) {
        k.sound("minecraft:block.slime_block.fall", 0.7D, 1.0D);
    }

    /** The statue sets with a dust ring. */
    private static void stasis(CueKit k) {
        k.ring(k.brush("adapt:dustwave"), k.at(0, 0.05D, 0), 0.6D, 10, 0.0D, 0.0D);
        k.sound("minecraft:block.beacon.deactivate", 0.5D, 1.6D);
    }

    /** A small rift pinches shut on the thing with a pop. */
    private static void voidRipple(CueKit k) {
        k.disc(k.brush("adapt:pocket_rift"), k.at(0, 0.6D, 0), k.heading(), 0.5D, 8, -0.04D, 0.0D);
        k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.4D);
    }

    /** The statue skin cracks off the golem in a burst of stone chips. */
    private static void wake(CueKit k) {
        k.sphere(k.brush("adapt:rock_chip"), k.at(0, 0.4D, 0), 0.3D, 10, 0.12D, false);
        k.sound("minecraft:block.stone.break", 0.6D, 1.0D);
        k.sound("minecraft:block.beacon.activate", 0.4D, 1.8D);
    }

    /** A copper golem works the grindstone, as sound only. */
    private static void whet(CueKit k) {
        k.sound("minecraft:block.grindstone.use", 0.5D, 1.2D);
    }

    /** Snow cuffs close round the target's feet. */
    private static void pinSnow(CueKit k) {
        k.ring(k.brush("minecraft:snowflake"), k.at(0, -0.45D, 0), 0.6D - 0.15D * k.age(), 8, -0.03D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.powder_snow.place", 0.6D, 1.2D);
        }
    }

    /** A rune ring lying on the clicked face closes onto the node, then the node locks with a pop of sparks. */
    static void nodePlace(CueKit k) {
        Vec3 normal = k.vector("normal", Vec3.UP);
        Vec3 face = k.anchor().subtract(normal.multiply(0.06D));
        if (k.at(0)) {
            k.disc(k.brush("adapt:rune_glyph"), face, normal, 0.62D, 8, -0.035D, 0.0D);
            k.sound("minecraft:block.amethyst_block.place", 0.6D, 1.4D);
        }
        if (k.at(5)) {
            k.disc(k.brush("adapt:gear_spark", "minecraft:crit"), face, normal, 0.12D, 5, 0.05D, 0.03D);
            k.sound("minecraft:block.chain.place", 0.4D, 1.8D);
        }
    }

    /** A halo settles from over the animal's head onto its back as the kennel tends it. */
    private static void kennel(CueKit k) {
        if (k.every(4)) {
            double step = k.age() / 4.0D;
            k.ring(k.brush("adapt:ore_glint", "minecraft:wax_off").tint(CARE), k.at(0, 0.25D - 0.22D * step, 0), 0.42D - 0.05D * step,
                    6 - (int) step, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
        }
    }

    /** What the golem gathered runs to its owner in a lifted strand and closes on the chest. */
    private static void thread(CueKit k) {
        CueKit.Brush bead = k.brush(k.id("particle", Id.adapt("xp_glint")), Id.minecraft("wax_off"));
        Vec3 from = k.entity("from");
        if (from != null) {
            GolemancyPairCues.strand(k, bead, bead, from.add(0.0D, 0.6D, 0.0D), k.anchor(), 9, 0.35D);
        }
        if (k.at(from == null ? 0 : 9)) {
            k.ring(bead, k.anchor(), 0.3D, 5, 0.0D, 0.0D);
            k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.4D);
        }
    }

    /** The tool lands: a glint at the strike and chips thrown back from it toward the golem. */
    private static void work(CueKit k) {
        Vec3 reach = CueKit.flat(k.vector("direction", Vec3.ZERO));
        Vec3 back = reach.lengthSquared() < 1.0E-6D ? Vec3.UP : reach.normalize().multiply(-1.0D).add(0.0D, 0.6D, 0.0D);
        Vec3 strike = k.at(0, 0.3D, 0);
        k.point(k.brush("adapt:ore_glint", "minecraft:wax_off").tint(GRIT), strike, Vec3.ZERO);
        k.cone(k.brush("adapt:rock_chip", "minecraft:white_ash").tint(GRIT), strike, back, 28.0D, 5, 0.1D, 0.22D);
    }
}
