package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.AnimusAssembly;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Golemancy's coded cues, sized for tiny golems: small gestures at the job site. */
public final class GolemancyCues {
    private static final Rgb FROST = Rgb.of(0xE6F7FF);
    private static final Rgb SHIELD = Rgb.of(0x7FD6FF);
    /** The white of a lightning arc on copper. */
    private static final int ARC = 0xF2FFFF;
    /** The bruised green and the cold grey-blue a poisoned or hamstrung cut is edged with. */
    private static final int POISON = 0x5A9A28;
    private static final int SLOW = 0x7890AA;
    private static final double BLADE_TILT = Math.toRadians(35.0D);
    private static final double BLADE_LENGTH = 0.7D;
    private static final double GUARD_PLATE_SHARE = 0.28D;
    private static final int TONGUE_KNOTS = 6;
    private static final Id SHADE = Shells.texture("veil");
    private static final double RESTING = 1.0E-4D;
    private static final Rgb CARE = Rgb.of(0xFF9FB8);
    private static final Rgb GRIT = Rgb.of(0xC4B9A4);
    private static final int BONE = 0xE8E0C8;
    private static final int GLEAN = 0xC8F07A;
    private static final int DIRT = 0x9A7A52;
    private static final int RIFT = 0xB070F0;

    private GolemancyCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("pin_snow", 8, GolemancyCues::pinSnow);
        cues.cue("node_place", 8, GolemancyCues::nodePlace);
        cues.cue("animus_crack", 1, GolemancyCues::animusCrack);
        cues.cue("bell", 1, GolemancyCues::bell);
        cues.cue("bind", 60, GolemancyCues::bind);
        cues.cue("blade_trail", 10, GolemancyCues::bladeTrail);
        cues.cue("bone_legion", 10, GolemancyCues::boneLegion);
        cues.cue("chop", 7, GolemancyCues::chop);
        cues.cue("colossus", 1, GolemancyCues::colossus);
        cues.cue("command", 8, GolemancyCues::command);
        cues.cue("frost_shard", 20, GolemancyCues::frostShard);
        cues.cue("frost_shatter", 16, GolemancyCues::frostShatter);
        cues.cue("guard_stance", 11, GolemancyCues::guardStance);
        cues.timed("heavy_crit", 6, GolemancyCues::heavyCrit);
        cues.cue("kennel", 12, GolemancyCues::kennel);
        cues.cue("mend", 1, GolemancyCues::mend);
        cues.cue("page_fold", 8, GolemancyCues::pageFold);
        cues.cue("shadow_step", 14, GolemancyCues::shadowStep);
        cues.timed("sentry_hide", 20, GolemancyCues::sentryHide);
        cues.cue("copper_overdrive", 8, GolemancyCues::copperOverdrive);
        cues.hard("copper_arc", 5, GolemancyCues::copperArc);
        cues.cue("last_stand", 8, GolemancyCues::lastStand);
        cues.timed("last_stand_hold", 100, GolemancyCues::lastStandHold);
        cues.timed("shield_flash", 6, GolemancyCues::shieldFlash);
        cues.timed("sink", 14, GolemancyCues::sink);
        cues.cue("squash", 1, GolemancyCues::squash);
        cues.cue("stasis", 8, GolemancyCues::stasis);
        cues.cue("thread", 14, GolemancyCues::thread);
        cues.cue("void_ripple", 8, GolemancyCues::voidRipple);
        cues.cue("whet", 1, GolemancyCues::whet);
        cues.cue("harvest", 9, GolemancyCues::harvest);
        GolemancyHitCues.register(cues);
        GolemancyPairCues.register(cues);
        GolemancyAgilityCues.register(cues);
        GolemancyArchitectCues.register(cues);
        GolemancyAxesCues.register(cues);
        GolemancyBrewingCues.register(cues);
        GolemancyCraftingCues.register(cues);
        GolemancyChronosCues.register(cues);
        GolemancyDiscoveryCues.register(cues);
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

    /** Hinged plates close around the golem while the binder feeds animus into its chest. */
    private static void bind(CueKit k) {
        int age = k.age();
        int ticks = Math.max(1, k.integer("ticks", 60));
        double t = Math.min(1.0D, (double) age / ticks);
        double start = k.number("height", 1.4D);
        double height = start + (k.number("end", start) - start) * Ease.IN_OUT_SINE.apply(t);
        double fade = k.attached() ? Shells.ease((age + 1.0D) / 6.0D) : GolemArt.envelope(age, k.lifetime(), 6.0D, 8.0D);
        Vec3 chest = k.at(0, height * 0.55D, 0);
        for (int part = 0; part < AnimusAssembly.PARTS; part++) {
            k.mesh(12 + part, WorldMeshes.piece(k.anchor(), AnimusAssembly.shape(part),
                    AnimusAssembly.pose(part, height, t, fade, 0)).tint(AnimusAssembly.tint(part)).alpha(fade));
        }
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

    /**
     * One steel nick cuts across the struck mob along the golem's upward swing, rising from low on the far side to
     * high on the near side, edged with a thin stripe per blade skill the hit carried; a bleed sheds two drops of blood
     * that fall to the ground and shrink there.
     */
    static void bladeTrail(CueKit k) {
        int age = k.age();
        Vec3 heading = GolemArt.heading(k.number("yaw", 0.0D));
        Vec3 side = CueKit.side(heading);
        Vec3 stroke = Vec3.UP.multiply(Math.cos(BLADE_TILT)).add(heading.multiply(-Math.sin(BLADE_TILT))).normalize();
        Vec3 contact = k.anchor();
        Vec3 low = contact.subtract(stroke.multiply(BLADE_LENGTH * 0.5D));
        double grow = Math.min(1.0D, (age + 1.0D) / 2.0D);
        double fade = (age <= 2 ? 1.0D : Math.max(0.0D, 1.0D - (age - 2.0D) / 7.0D)) * k.nearCamera(contact);
        k.mesh(0, WorldMeshes.card(MeshArt.BAND, low, new double[]{0.025D, 0.025D}, new double[]{BLADE_LENGTH * grow, 0.0D})
                .axis(stroke).across(side).tint(SkillMaterial.SWORDS_STEEL.packed()).alpha(0.9D * fade));
        List<Integer> stripes = new ArrayList<>(3);
        if (k.flag("bleed")) {
            stripes.add(SkillMaterial.TRAGOUL_BLOOD.packed());
        }
        if (k.flag("poison")) {
            stripes.add(POISON);
        }
        if (k.flag("slow")) {
            stripes.add(SLOW);
        }
        for (int index = 0; index < stripes.size(); index++) {
            Vec3 beside = low.add(side.multiply(0.035D * (index + 1)));
            k.mesh(1 + index, WorldMeshes.card(MeshArt.BAND, beside, new double[]{0.0075D, 0.0075D},
                    new double[]{BLADE_LENGTH * grow, 0.0D}).axis(stroke).across(side).tint(stripes.get(index)).alpha(0.9D * fade));
        }
        if (k.flag("bleed")) {
            Vec3 floor = k.groundAt(contact);
            double bottom = floor == null ? contact.y() - 1.0D : floor.y();
            for (int drop = 0; drop < 2; drop++) {
                Vec3 start = contact.add(side.multiply(drop == 0 ? -0.08D : 0.1D)).add(0.0D, -0.05D * drop, 0.0D);
                int t = Math.max(0, age - drop);
                double y = Math.max(bottom + 0.04D, start.y() - 0.04D * t * t);
                double size = y <= bottom + 0.04D ? 0.04D * Math.max(0.0D, 1.0D - (age - landing(start.y(), bottom) - drop) / 4.0D) : 0.04D;
                if (size > 0.0D) {
                    k.mesh(4 + drop, WorldMeshes.sphere(MeshArt.BAND, new Vec3(start.x(), y, start.z()), size)
                            .tint(SkillMaterial.TRAGOUL_BLOOD.packed()));
                }
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.2D);
        }
    }

    /** The tick a drop let go at {@code from} reaches {@code floor}, falling 0.04 t squared. */
    private static int landing(double from, double floor) {
        return (int) Math.ceil(Math.sqrt(Math.max(0.0D, from - floor - 0.04D) / 0.04D));
    }

    /** Three ivory ribs settle into the servant. */
    private static void boneLegion(CueKit k) {
        double t = Shells.ease((k.age() + 1.0D) / k.lifetime());
        for (int i = 0; i < 3; i++) {
            double bend = .18 + .23 * (1 - t);
            Vec3 at = k.at(0, .95 - .13 * i - .24 * t, 0);
            k.mesh(i, AnimusThreads.join(at, BONE, 1 - t * t, .052, new Vec3(-bend, .12, .07),
                    new Vec3(-bend * .42, 0, .27), new Vec3(bend * .52, -.03, .25), new Vec3(bend, .08, .11)));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.skeleton.ambient", 0.6D, 0.6D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.bone_block.place", 0.5D, 0.9D);
        }
    }

    /** Oak slivers tumble away from the cut. The job supplies the block sound. */
    private static void chop(CueKit k) {
        double t = k.progress();
        for (int i = 0; i < 3; i++) {
            Vec3 chip = k.at((i - 1.2) * (0.14 + 0.46 * t), 0.08 + (0.45 + i * 0.27) * t - t * t,
                    (i == 1 ? -1 : 1) * (0.16 + t * 0.27));
            Vec3 axis = new Vec3(Math.sin(i + 5 * t), Math.cos(i + 5 * t), 0.1);
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, chip, new Vec3[]{axis.multiply(-0.09), Vec3.ZERO,
                    axis.multiply(0.08)}, new double[]{0.007, 0.053, 0.018}).tint(i == 1 ? 0xB47D4D : 0xF0C585)
                    .alpha(1 - t * t));
        }
    }

    /** Rock chips kick up under the stomp while the ground shock rolls out. */
    private static void colossus(CueKit k) {
        k.cone(k.brush("adapt:rock_chip"), k.at(0, 0.1D, 0), Vec3.UP, 70.0D, 8, 0.15D, 0.3D);
        k.sound("minecraft:entity.iron_golem.attack", 0.8D, 0.6D);
        k.sound("minecraft:entity.generic.explode", 0.25D, 1.4D);
    }

    /** A tug at the ankle acknowledges the signal. */
    private static void command(CueKit k) {
        double close = Shells.ease((k.age() + 1.0D) / k.lifetime());
        Vec3 from = k.heading().multiply(.93 * (1 - close));
        k.mesh(0, AnimusThreads.join(k.at(0, .08, 0), GolemArt.ANIMUS, 1 - close, .057,
                from, from.multiply(.47).add(0, .14, 0), new Vec3(.1, .24 * close, 0), new Vec3(.15, .5 * close, 0)));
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
     * The guardian plants its feet: ground dust kicks back from under them and three low copper grates edged in
     * turquoise rise in a spaced arc toward the threat, the middle one first, to knee or waist height, hold, then sink
     * back into the ground. The grate's openings and the gaps between plates keep the threat in view.
     */
    static void guardStance(CueKit k) {
        int age = k.age();
        double yaw = Math.toRadians(k.number("yaw", 0.0D));
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 threat = new Vec3(Math.cos(yaw), 0.0D, Math.sin(yaw));
        Vec3 feet = k.ground();
        if (k.at(0)) {
            Id ground = k.id("ground", null);
            CueKit.Brush dust = ground == null ? k.brush("minecraft:poof") : k.block(ground);
            Vec3 across = CueKit.side(threat).multiply(0.3D);
            for (int foot = -1; foot <= 1; foot += 2) {
                k.cone(dust, feet.add(across.multiply(foot)), threat.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 30.0D, 3, 0.05D, 0.1D);
            }
            k.sound("minecraft:entity.iron_golem.step", 0.6D, 0.7D);
            k.sound("minecraft:block.copper.place", 0.6D, 0.8D);
        }
        Id grate = TradeArt.blockTexture(k.id("grate", Id.minecraft("copper_grate")));
        double radius = 0.45D + 0.2D * height;
        double tall = GUARD_PLATE_SHARE * height;
        for (int plate = 0; plate < 3; plate++) {
            int offset = plate == 0 ? 0 : 1;
            int local = age - offset;
            if (local < 0) {
                continue;
            }
            double rise = Shells.ease((local + 1.0D) / 3.0D);
            double sink = Shells.ease((age - 6.0D) / 4.0D);
            double shown = rise * (1.0D - sink);
            if (shown <= 0.0D) {
                continue;
            }
            Vec3 out = CueKit.turn(threat, plate == 0 ? 0.0D : plate == 1 ? 40.0D : -40.0D);
            Vec3 along = CueKit.side(out);
            Vec3 base = feet.add(out.multiply(radius)).add(0.0D, -tall * (1.0D - shown), 0.0D);
            double alpha = 1.0D - sink;
            k.mesh(plate * 2, WorldMeshes.card(grate, base, new double[]{0.2D, 0.2D}, new double[]{tall, 0.0D}).axis(Vec3.UP)
                    .across(along).alpha(0.7D * alpha));
            k.mesh(plate * 2 + 1, WorldMeshes.card(MeshArt.BAND, base.add(0.0D, tall, 0.0D), new double[]{0.015D, 0.015D},
                    new double[]{0.2D, -0.2D}).axis(along).across(Vec3.UP).tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(0.8D * alpha));
        }
    }

    /** Lightning takes the copper golem: a white arc with a turquoise glow behind it runs from its rod to its feet. */
    static void copperOverdrive(CueKit k) {
        int age = k.age();
        if (age > 5) {
            return;
        }
        double height = Math.max(0.5D, k.number("height", 1.0D));
        Random jitter = new Random(k.seed());
        Vec3[] points = new Vec3[5];
        double[] core = new double[points.length];
        double[] glow = new double[points.length];
        for (int index = 0; index < points.length; index++) {
            double share = index / (points.length - 1.0D);
            double sway = index == 0 || index == points.length - 1 ? 0.0D : (jitter.nextDouble() * 2.0D - 1.0D) * 0.12D;
            double turn = jitter.nextDouble() * Math.PI * 2.0D;
            points[index] = new Vec3(Math.cos(turn) * sway, (height + 0.1D) * (1.0D - share), Math.sin(turn) * sway);
            core[index] = 0.04D;
            glow[index] = 0.09D;
        }
        double strength = Math.min(1.0D, (age + 1.0D)) * Math.min(1.0D, (6.0D - age) / 4.0D);
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, glow).tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(0.5D * strength));
        k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), points, core).tint(ARC).alpha(strength));
        if (k.at(0)) {
            k.sound("minecraft:block.copper.place", 0.7D, 0.8D);
            k.sound("minecraft:entity.lightning_bolt.impact", 0.2D, 1.8D);
        }
    }

    /** A single short spark jumps from the copper golem's rod to one shoulder: in for a tick, out over three. */
    static void copperArc(CueKit k) {
        int age = k.age();
        if (age > 3) {
            return;
        }
        double height = Math.max(0.5D, k.number("height", 1.0D));
        double side = k.number("side", 1.0D) < 0.0D ? -1.0D : 1.0D;
        Vec3 across = CueKit.side(CueKit.flat(k.heading())).multiply(side);
        Vec3 rod = new Vec3(0.0D, height + 0.05D, 0.0D);
        Vec3 shoulder = across.multiply(0.3D).add(0.0D, height * 0.75D, 0.0D);
        Random jitter = new Random(k.seed());
        Vec3 middle = rod.add(shoulder).multiply(0.5D).add((jitter.nextDouble() - 0.5D) * 0.1D, 0.04D, (jitter.nextDouble() - 0.5D) * 0.1D);
        double alpha = age == 0 ? 0.7D : 0.7D * (4.0D - age) / 4.0D;
        k.mesh(0, WorldMeshes.ribbon(MeshArt.BAND, k.anchor(), new Vec3[]{rod, middle, shoulder}, new double[]{0.03D, 0.035D, 0.02D})
                .tint(ARC).alpha(alpha));
        if (k.at(0)) {
            k.sound("minecraft:block.copper.step", 0.15D, 1.6D);
        }
    }

    /** Last Stand takes: a copper band cinches round the golem's chest. */
    static void lastStand(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double close = Shells.ease((k.age() + 1.0D) / 5.0D);
        double radius = 0.9D - (0.9D - cinched(height)) * close;
        k.mesh(0, WorldMeshes.band(GolemArt.RUNES, k.at(0.0D, height * 0.55D, 0.0D), radius, -0.075D, 0.075D).segments(32)
                .repeat(Math.max(2.0D, Math.round(radius * 4.0D))).tint(SkillMaterial.GOLEMANCY_COPPER.packed()).alpha(0.9D));
        if (k.at(0)) {
            k.sound("minecraft:entity.iron_golem.repair", 0.8D, 0.8D);
            k.sound("minecraft:block.copper.place", 0.5D, 0.7D);
        }
    }

    /** While Last Stand holds, the copper band stays cinched on the chest round a slowly swelling turquoise core. */
    static void lastStandHold(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        double radius = cinched(height);
        Vec3 chest = k.at(0.0D, height * 0.55D, 0.0D);
        double in = Shells.ease((age + 1.0D) / 3.0D);
        k.mesh(0, WorldMeshes.band(GolemArt.RUNES, chest, radius, -0.075D, 0.075D).segments(32)
                .repeat(Math.max(2.0D, Math.round(radius * 4.0D))).tint(SkillMaterial.GOLEMANCY_COPPER.packed()).alpha(0.9D * in));
        double swell = 0.7D + 0.1D * Math.sin(Math.PI * 2.0D * age / 40.0D);
        Vec3 front = chest.add(CueKit.flat(k.heading()).multiply(radius + 0.02D));
        k.mesh(1, GolemArt.mark(GolemArt.STAR, front, 0.2D, 0.0D, SkillMaterial.GOLEMANCY_RUNE.packed(), swell * in));
    }

    private static double cinched(double height) {
        return 0.2D + 0.15D * height;
    }

    /** A heavy blow cuts a broad notch across the impact. */
    static void heavyCrit(CueKit k) {
        double out = Shells.ease((k.age() + 1.0D) / k.lifetime());
        Vec3 side = CueKit.side(k.heading());
        double reach = .5 * k.number("width", .6) + .45;
        double grow = reach / .75;
        double length = reach * (.39 + .61 * out);
        k.mesh(0, WorldMeshes.card(MeshArt.BAND, k.anchor(), new double[]{.003 * grow, .106 * grow, .025 * grow, .002 * grow},
                new double[]{length, .28 * length, -.46 * length, -length}).axis(side).across(k.heading())
                .tint(0xFFF5D5).alpha(1 - out));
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

    /**
     * The guardian steps out of shadow behind the mob: a dark pool under it shrinks away as it steps clear, and three
     * low smoke tongues peel off its shoulders and back and sink to the ground as they thin.
     */
    static void shadowStep(CueKit k) {
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 floor = k.ground();
        double pool = 1.0D - Shells.ease((age + 1.0D) / 10.0D);
        if (pool > 0.0D) {
            k.mesh(0, WorldMeshes.disc(SHADE, floor, 0.0D, Math.max(0.02D, pool)).segments(24)
                    .tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(0.6D));
        }
        double t = Math.min(1.0D, (age + 1.0D) / 12.0D);
        for (int tongue = 0; tongue < 3; tongue++) {
            Vec3 out = CueKit.turn(CueKit.flat(k.heading()), 90.0D + 90.0D * tongue);
            Vec3 root = floor.add(0.0D, height * 0.8D, 0.0D).add(out.multiply(0.35D));
            smokeTongue(k, 1 + tongue, root, out, 0.6D * t, -(height * 0.8D - 0.1D) * t * t, 0.45D * (1.0D - t));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wool.place", 0.5D, 0.8D);
            k.sound("minecraft:entity.iron_golem.step", 0.6D, 0.9D);
        }
    }

    /**
     * Only the owner sees their guardian slip back into hiding: a dark pool spreads under it while low smoke rises
     * round its legs and curls in, then everything sinks and thins as the body fades from view.
     */
    static void sentryHide(CueKit k) {
        Vec3 golem = k.entity("golem");
        if (golem == null) {
            return;
        }
        int age = k.age();
        double height = Math.max(0.5D, k.number("height", 2.7D));
        Vec3 floor = k.groundAt(golem);
        Vec3 feet = floor == null ? golem : floor;
        double close = Shells.ease((age + 1.0D) / 8.0D);
        double after = Shells.ease((age - 8.0D) / 6.0D);
        double pool = 0.9D * close * (1.0D - 0.6D * after);
        k.mesh(0, WorldMeshes.disc(SHADE, feet, 0.0D, Math.max(0.02D, pool)).segments(24)
                .tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(0.5D * (1.0D - after)));
        for (int tongue = 0; tongue < 3; tongue++) {
            Vec3 out = CueKit.turn(new Vec3(1.0D, 0.0D, 0.0D), 120.0D * tongue + 20.0D);
            Vec3 root = feet.add(out.multiply(0.6D));
            double rise = height * 0.35D * close * (1.0D - after);
            smokeTongue(k, 1 + tongue, root, out.multiply(-1.0D), 0.3D * close, rise, 0.4D * (1.0D - after));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wool.step", 0.3D, 0.8D);
        }
    }

    /** A thinning smoke tongue from {@code root}, reaching {@code reach} along {@code out} and {@code rise} up or down. */
    private static void smokeTongue(CueKit k, int slot, Vec3 root, Vec3 out, double reach, double rise, double alpha) {
        if (alpha <= 0.0D) {
            return;
        }
        Vec3[] points = new Vec3[TONGUE_KNOTS];
        double[] widths = new double[TONGUE_KNOTS];
        for (int knot = 0; knot < TONGUE_KNOTS; knot++) {
            double s = knot / (TONGUE_KNOTS - 1.0D);
            points[knot] = out.multiply(reach * s).add(0.0D, rise * s * s, 0.0D);
            widths[knot] = 0.22D * Math.sin(Math.PI * Math.max(0.1D, s)) * (1.0D - 0.5D * s);
        }
        k.mesh(slot, WorldMeshes.ribbon(MeshArt.BAND, root, points, widths).tint(SkillMaterial.STEALTH_WOOL.packed())
                .alpha(alpha * k.nearCamera(root)));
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

    /** Two scoops of earth slide under the golem in turn. */
    private static void sink(CueKit k) {
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 3.0D, 4.0D);
        for (int i = 0; i < 2; i++) {
            double t = ((k.age() + i * 7.0) % 14.0) / 14.0;
            double lean = (i == 0 ? 1 : -1) * (1.1 - .72 * t);
            k.mesh(i, AnimusThreads.join(k.anchor(), DIRT, fade * Math.sin(Math.PI * t), .11,
                    new Vec3(lean, .04, -.34), new Vec3(.84 * lean, .31 * (1 - t), .08),
                    new Vec3(.54 * lean, .07, .26), new Vec3(.41 * lean, -.09, .32)));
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

    /** The folded seams buckle at the feet of the statue. */
    private static void stasis(CueKit k) {
        double t = (k.age() + 1.0D) / k.lifetime();
        double out = 1.0D - (1.0D - t) * (1.0D - t);
        for (int i = 0; i < 3; i++) {
            double x = (i - 1.1) * (.26 + .49 * out);
            k.mesh(i, AnimusThreads.join(k.at(x, .07, 0), GRIT.packed(), 1 - t, .074, new Vec3(-.15, 0, .24),
                    new Vec3(.02, .04, 0), new Vec3(.16, .29 * (1 - out), -.11), new Vec3(.1, .42 * (1 - out), -.32)));
        }
    }

    /** A small rift pinches shut on the thing with a pop. */
    private static void voidRipple(CueKit k) {
        double shut = Shells.ease((k.age() + 1.0D) / k.lifetime());
        double gap = .46 * (1 - shut);
        k.mesh(0, AnimusThreads.join(k.at(0, .6, 0), RIFT, 1 - shut, .18, new Vec3(-gap, .47, .12),
                new Vec3(gap, .17, -.12), new Vec3(-gap, -.15, .15), new Vec3(gap, -.4, .04)));
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.4D);
        }
    }

    /** A copper golem works the grindstone, as sound only. */
    private static void whet(CueKit k) {
        k.sound("minecraft:block.grindstone.use", 0.5D, 1.2D);
    }

    /** Ice teeth reach up to pin the target. */
    private static void pinSnow(CueKit k) {
        double close = Shells.ease((k.age() + 1.0D) / 5.0D);
        for (int i = 0; i < 3; i++) {
            double drift = (i - 1) * (.56 - .31 * close);
            k.mesh(i, AnimusThreads.join(k.at(drift, -.52, .14), FROST.packed(), MeshArt.fade(k.age(), 8), .087,
                    Vec3.ZERO, new Vec3(.05, .1, .1), new Vec3(.06, .19, .07), new Vec3(-drift, (.45 - i * .09) * close, .04)));
        }
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:snowflake"), k.at(0, -0.3D, 0), 3, 0.3D, 0.01D);
            k.sound("minecraft:block.powder_snow.place", 0.6D, 1.2D);
        }
    }

    /** Two jaws close against the clicked face and lock. */
    static void nodePlace(CueKit k) {
        Vec3 normal = k.vector("normal", Vec3.UP);
        Vec3 face = k.anchor().subtract(normal.multiply(0.06D));
        double close = Shells.ease((k.age() + 1.0D) / 5.0D);
        double outer = 0.7D - 0.3D * close;
        AnimusThreads.clasp(k, face, normal, outer, GolemArt.envelope(k.age(), k.lifetime(), 1, 3));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.place", 0.6D, 1.4D);
        }
        if (k.at(5)) {
            k.cone(k.brush("adapt:gear_spark", "minecraft:crit"), face, normal, 60.0D, 4, 0.03D, 0.06D);
            k.sound("minecraft:block.chain.place", 0.4D, 1.8D);
        }
    }

    /** One gentle stroke runs down the animal’s back. */
    private static void kennel(CueKit k) {
        double settle = Shells.ease((k.age() + 1.0D) / k.lifetime());
        Vec3 back = k.heading().multiply(-1);
        k.mesh(0, AnimusThreads.join(k.at(0, .26 - .2 * settle, 0), CARE.packed(), 1 - settle, .056,
                back.multiply(-.26), new Vec3(0, .13, 0), back.multiply(.24).add(0, .1, 0),
                back.multiply(.47).add(0, .26 * settle, 0)));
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

    /** Two husks twist off the stem, one catching the air a little later. */
    private static void harvest(CueKit k) {
        for (int i = 0; i < 2; i++) {
            double t = Shells.ease((k.age() + 1 - i * 2) / 7.0);
            int sign = i == 0 ? 1 : -1;
            Vec3 tip = k.at(sign * (0.05 + t * 0.24), 0.14 + t * (0.81 - t), i * 0.13);
            Vec3[] husk = {new Vec3(-sign * 0.04, -0.075, 0), Vec3.ZERO, new Vec3(sign * 0.095, 0.055 - t * 0.1, 0)};
            k.mesh(i, WorldMeshes.ribbon(MeshArt.BAND, tip, husk, new double[]{0.002, 0.081, 0.003})
                    .tint(i == 0 ? 0xF9DC86 : 0xADD86B).alpha(1 - t * t));
        }
    }
}
