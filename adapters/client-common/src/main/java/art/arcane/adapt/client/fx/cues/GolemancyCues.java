package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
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
    private static final int BONE = 0xE8E0C8;
    private static final int GLEAN = 0xC8F07A;
    private static final int DIRT = 0x9A7A52;
    private static final int RIFT = 0xB070F0;
    private static final Vec3 LEAN_A = new Vec3(0.42D, 1.0D, 0.0D);
    private static final Vec3 LEAN_B = new Vec3(0.0D, 1.0D, -0.42D);

    private GolemancyCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("pin_snow", 8, GolemancyCues::pinSnow);
        cues.cue("node_place", 8, GolemancyCues::nodePlace);
        cues.cue("animus_crack", 1, GolemancyCues::animusCrack);
        cues.cue("bell", 1, GolemancyCues::bell);
        cues.cue("bind", 60, GolemancyCues::bind);
        cues.cue("blade_trail", 1, GolemancyCues::bladeTrail);
        cues.cue("bone_legion", 10, GolemancyCues::boneLegion);
        cues.cue("chop", 1, GolemancyCues::chop);
        cues.cue("colossus", 1, GolemancyCues::colossus);
        cues.released("command", 8, GolemancyCues::command);
        cues.cue("frost_shard", 20, GolemancyCues::frostShard);
        cues.cue("frost_shatter", 16, GolemancyCues::frostShatter);
        cues.cue("guard_stance", 9, GolemancyCues::guardStance);
        cues.timed("heavy_crit", 6, GolemancyCues::heavyCrit);
        cues.cue("kennel", 12, GolemancyCues::kennel);
        cues.cue("mend", 1, GolemancyCues::mend);
        cues.cue("page_fold", 8, GolemancyCues::pageFold);
        cues.cue("scrap", 1, GolemancyCues::scrap);
        cues.cue("shadow_step", 1, GolemancyCues::shadowStep);
        cues.timed("shield_flash", 6, GolemancyCues::shieldFlash);
        cues.timed("sink", 14, GolemancyCues::sink);
        cues.cue("squash", 1, GolemancyCues::squash);
        cues.cue("stasis", 8, GolemancyCues::stasis);
        cues.cue("thread", 14, GolemancyCues::thread);
        cues.cue("void_ripple", 8, GolemancyCues::voidRipple);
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

    /**
     * Two rune rings lean round the golem and turn against each other, closing on its chest while a star of animus
     * grows there; a rope of animus runs to it from the binder.
     */
    private static void bind(CueKit k) {
        int age = k.age();
        int ticks = Math.max(1, k.integer("ticks", 60));
        double t = Math.min(1.0D, (double) age / ticks);
        double start = k.number("height", 1.4D);
        double height = start + (k.number("end", start) - start) * Ease.IN_OUT_SINE.apply(t);
        double fade = k.attached() ? Shells.ease((age + 1.0D) / 6.0D) : GolemArt.envelope(age, k.lifetime(), 6.0D, 8.0D);
        Vec3 chest = k.at(0, height * 0.55D, 0);
        double radius = Math.max(0.5D, height * 0.46D) * (1.0D - 0.35D * t) * (0.6D + 0.4D * fade);
        k.mesh(0, GolemArt.runeRing(chest, LEAN_A, radius, 0.34D, age * 0.12D, GolemArt.ANIMUS, fade));
        k.mesh(1, GolemArt.runeRing(chest, LEAN_B, radius * 0.86D, 0.3D, -age * 0.16D, GolemArt.ANIMUS, fade));
        k.mesh(2, GolemArt.mark(GolemArt.STAR, chest, 0.25D + 0.55D * t, age * 0.05D, GolemArt.ANIMUS, fade * (0.45D + 0.55D * t)));
        Vec3 from = k.entity("from");
        if (from != null) {
            Vec3 hand = from.add(0.0D, 1.1D, 0.0D);
            Vec3 toward = chest.subtract(hand);
            if (toward.length() > 1.5D) {
                GolemArt.rope(k::mesh, 3, 8, hand.add(toward.normalize().multiply(0.8D)), chest, -0.2D,
                        Shells.ease((age + 1.0D) / 10.0D), 0.022D, age * 0.2D, GolemArt.ANIMUS, 0.8D * fade);
            }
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

    /** A bone-white rune ring sinks into the servant's ribcage, narrowing as it goes, with a rattle. */
    private static void boneLegion(CueKit k) {
        double t = Shells.ease((k.age() + 1.0D) / k.lifetime());
        k.mesh(0, GolemArt.runeRing(k.at(0, 0.8D - 0.7D * t, 0), Vec3.UP, 0.5D - 0.3D * t, 0.2D, k.age() * 0.3D, BONE,
                GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 4.0D)));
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

    /** A rune ring on the ground closes on the golem that took the signal. */
    private static void command(CueKit k) {
        double close = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double outer = 1.3D - 0.7D * close;
        k.mesh(0, GolemArt.runeDisc(k.at(0, 0.05D, 0), Vec3.UP, outer - 0.28D, outer, k.age() * 0.08D, GolemArt.ANIMUS,
                GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 3.0D)));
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
        if (k.at(0)) {
            k.cone(splinter(k), point, rebound, 50.0D, 9, 0.12D, 0.32D);
            k.cone(k.block(Id.minecraft("packed_ice")), point, normal, 70.0D, 5, 0.04D, 0.14D);
        }
        if (k.args().vector("normal", null) != null) {
            double spread = Shells.ease((k.age() + 1.0D) / 4.0D);
            k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, k.anchor().add(normal.multiply(0.03D)), 0.0D, 0.15D + 0.25D * spread)
                    .axis(normal).segments(16).tint(FROST.packed()).alpha(0.9D * GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 8.0D)));
        }
        if (!k.at(0)) {
            return;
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
        k.mesh(0, GolemArt.edgeDisc(k.at(0, 0.05D, 0), Vec3.UP, 0.35D + 0.6D * Shells.ease((k.age() + 1.0D) / 6.0D), 0.25D,
                GRIT.packed(), 1.0D - Shells.ease(k.age() / (k.lifetime() - 1.0D))));
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.step", 0.6D, 0.7D);
            k.sound("minecraft:item.shield.block", 0.4D, 0.8D);
        }
        if (k.age() % 2 != 0 || k.age() > 6) {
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

    /** A line of light snaps out round the big target's middle, where the server places the cue, with a heavy crit. */
    static void heavyCrit(CueKit k) {
        double out = Shells.ease((k.age() + 1.0D) / k.lifetime());
        k.mesh(0, GolemArt.edgeDisc(k.anchor(), Vec3.UP, 0.4D + 0.55D * out, 0.22D, 0xFFFFFF, 1.0D - out));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.7D, 0.7D);
        }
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

    /**
     * The shield face lights in an arc toward the threat at the guard's chest, where the server places the cue: a band of
     * light flares across the front, widens a little and fades over the cue's ticks.
     */
    static void shieldFlash(CueKit k) {
        Vec3 heading = k.heading();
        double t = (k.age() + 1.0D) / k.lifetime();
        double facing = Math.atan2(-heading.z(), heading.x());
        double half = Math.toRadians(45.0D + 15.0D * Shells.ease(t));
        double flare = Math.min(1.0D, (k.age() + 1.0D) / 2.0D);
        k.mesh(0, WorldMeshes.arcBand(GolemArt.LIGHT, k.anchor(), 0.6D + 0.1D * Shells.ease(t), -0.35D, 0.35D, facing - half, facing + half)
                .ends(0.3D, 0.3D).segments(16).tint(SHIELD.packed()).alpha(flare * (1.0D - Shells.ease(t))));
        if (k.at(0)) {
            k.arc(k.dust(SHIELD, 1.0F), k.anchor(), heading, 0.65D, 100.0D, 8, 0.0D, 0.0D);
            k.sound("minecraft:item.shield.block", 0.6D, 1.4D);
        }
    }

    /** Two rings in the earth draw in and down round the golem, with clods kicked loose. */
    private static void sink(CueKit k) {
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 4.0D);
        for (int ring = 0; ring < 2; ring++) {
            double t = ((k.age() + ring * 7.0D) % 14.0D) / 14.0D;
            k.mesh(ring, GolemArt.edgeDisc(k.at(0, 0.06D - 0.25D * t, 0), Vec3.UP, 1.25D - 0.95D * t, 0.3D, DIRT,
                    fade * Math.sin(Math.PI * t)));
        }
        if (k.every(5)) {
            k.scatter(k.brush("adapt:dirt_clod"), k.at(0, 0.1D, 0), 2, 0.6D, 0.04D);
        }
        if (k.every(6)) {
            k.sound("minecraft:block.gravel.break", 0.5D, 0.6D);
        }
    }

    /** The golem takes the springboard landing, as sound only; the launch draws at the player. */
    private static void squash(CueKit k) {
        k.sound("minecraft:block.slime_block.fall", 0.7D, 1.0D);
    }

    /** A statue shuts or bursts: an edge ring runs out over the ground from its footprint and fades. The server plays the sounds. */
    private static void stasis(CueKit k) {
        double t = (k.age() + 1.0D) / k.lifetime();
        double out = 1.0D - (1.0D - t) * (1.0D - t);
        k.mesh(0, GolemArt.edgeDisc(k.at(0, 0.05D, 0), Vec3.UP, 0.5D + 0.8D * out, 0.2D, GRIT.packed(), 1.0D - Shells.ease(t)));
    }

    /** A small rift pinches shut on the thing with a pop. */
    private static void voidRipple(CueKit k) {
        double shut = Shells.ease((k.age() + 1.0D) / k.lifetime());
        k.mesh(0, WorldMeshes.disc(GolemArt.RIPPLE, k.at(0, 0.6D, 0), 0.0D, 0.55D * (1.0D - shut) + 0.02D).axis(k.heading())
                .segments(20).turn(k.age() * 0.3D).tint(RIFT).alpha(GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 3.0D)));
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.4D);
        }
    }

    /** A copper golem works the grindstone, as sound only. */
    private static void whet(CueKit k) {
        k.sound("minecraft:block.grindstone.use", 0.5D, 1.2D);
    }

    /** A cuff of frost closes round the target's feet. */
    private static void pinSnow(CueKit k) {
        double close = Shells.ease((k.age() + 1.0D) / 5.0D);
        k.mesh(0, GolemArt.edgeDisc(k.at(0, -0.45D, 0), Vec3.UP, 0.75D - 0.35D * close, 0.2D, FROST.packed(),
                GolemArt.envelope(k.age(), k.lifetime(), 2.0D, 3.0D)));
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:snowflake"), k.at(0, -0.3D, 0), 3, 0.3D, 0.01D);
            k.sound("minecraft:block.powder_snow.place", 0.6D, 1.2D);
        }
    }

    /** A rune ring lying on the clicked face closes onto the node, then the node locks with a pop of sparks. */
    static void nodePlace(CueKit k) {
        Vec3 normal = k.vector("normal", Vec3.UP);
        Vec3 face = k.anchor().subtract(normal.multiply(0.06D));
        double close = Shells.ease((k.age() + 1.0D) / 5.0D);
        double outer = 0.7D - 0.3D * close;
        k.mesh(0, GolemArt.runeDisc(face, normal, outer - 0.2D, outer, k.age() * 0.1D, 0xFFFFFF,
                GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 3.0D)));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.place", 0.6D, 1.4D);
        }
        if (k.at(5)) {
            k.cone(k.brush("adapt:gear_spark", "minecraft:crit"), face, normal, 60.0D, 4, 0.03D, 0.06D);
            k.sound("minecraft:block.chain.place", 0.4D, 1.8D);
        }
    }

    /** A halo settles from over the animal's head onto its back as the kennel tends it. */
    private static void kennel(CueKit k) {
        double settle = Shells.ease((k.age() + 1.0D) / k.lifetime());
        k.mesh(0, GolemArt.runeRing(k.at(0, 0.3D - 0.3D * settle, 0), Vec3.UP, 0.42D - 0.1D * settle, 0.16D, k.age() * 0.1D,
                CARE.packed(), GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 4.0D)));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
        }
    }

    /** What the golem gathered runs to its owner along a lifted rope and lights on the chest. */
    private static void thread(CueKit k) {
        Vec3 from = k.entity("from");
        int run = 9;
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 4.0D);
        if (from != null) {
            GolemArt.rope(k::mesh, 0, 8, from.add(0.0D, 0.6D, 0.0D), k.anchor(), 0.35D, Shells.ease((k.age() + 1.0D) / run), 0.03D,
                    k.age() * 0.25D, GLEAN, fade);
        }
        double flash = Shells.ease((k.age() - run + 1.0D) / 2.0D);
        k.mesh(8, GolemArt.mark(GolemArt.STAR, k.anchor(), 0.2D + 0.4D * flash, k.age() * 0.1D, GLEAN, flash * fade));
        if (k.at(from == null ? 0 : run)) {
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
