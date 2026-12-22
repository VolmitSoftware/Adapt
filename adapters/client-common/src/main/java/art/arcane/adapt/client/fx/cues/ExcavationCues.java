package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.SurfaceProfile;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Excavation's coded cues: clod hits, ground shocks, sonar shells and short sound beats for the quiet procs. */
public final class ExcavationCues {
    private static final Rgb ORE = Rgb.of(0xE8C44A);
    /** The texture multiplier {@link TradeArt#heave} draws soil under, for a column of the same soil. */
    private static final int SOIL_SHADE = 0xB4B4B4;
    static final int CUSHION_TICKS = 12;
    /** Absorbed damage at which a cushioned landing heaves its largest mound. */
    static final double CUSHION_FULL = 10.0D;
    static final double PING_REACH = 2.5D;
    static final int PING_DECAL_TICKS = 8;
    static final int PING_FACES_PER_STEP = 2;
    static final int PING_KNOCK_EVERY = 4;
    static final double PING_WALL_RADIUS = 0.22D;
    static final double PING_END_RADIUS = 0.3D;
    /** The dug cell's floor under its centre, lifted off the face. */
    static final double RUNE_FLOOR = 0.48D;
    static final double RUNE_COLLAR = 0.42D;
    static final int HANG_RELEASE = 6;
    static final double HANG_GAP = 6.0D;
    static final double HANG_CLEARANCE = 0.1D;
    static final int HANG_RISE = 4;
    static final int TEAR_TICKS = 10;
    static final int BALLAST_TICKS = 12;
    static final int AMBUSH_TICKS = 12;
    static final int CURSE_TICKS = 14;
    private static final int[][] FACES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

    private ExcavationCues() {
    }

    public static void register(CueSet cues) {
        cues.cue("burning_clod", 2, (CueKit k) -> once(k, "minecraft:item.firecharge.use", 0.5D, 1.2D));
        cues.cue("rune_surface", 10, ExcavationCues::runeSurface);
        cues.cue("ambush_launch", AMBUSH_TICKS, ExcavationCues::ambushLaunch);
        cues.cue("ashen_cushion", 2, (CueKit k) -> cushion(k, "minecraft:block.soul_sand.fall"));
        cues.cue("magma_lick", 2, (CueKit k) -> cushion(k, "minecraft:block.fire.extinguish"));
        cues.cue("soft_cushion", CUSHION_TICKS, ExcavationCues::softCushion);
        cues.cue("bone_payout", 2, ExcavationCues::bonePayout);
        cues.cue("curse_surface", CURSE_TICKS, (CueKit k) -> curseSurface(k, rock()));
        cues.cue("burrow", 10, ExcavationCues::burrow);
        cues.cue("clod_impact", 10, ExcavationCues::clodImpact);
        cues.cue("dirt_ballast", BALLAST_TICKS, ExcavationCues::dirtBallast);
        cues.cue("dirt_smear", 2, (CueKit k) -> once(k, "minecraft:block.mud.place", 0.5D, 1.4D));
        cues.cue("earth_pillar", 12, ExcavationCues::earthPillar);
        cues.cue("ender_ripple", 2, (CueKit k) -> once(k, "minecraft:block.ender_chest.close", 0.3D, 1.6D));
        cues.cue("furrow", 2, (CueKit k) -> once(k, "minecraft:item.hoe.till", 0.5D, 0.9D));
        cues.cue("grave_rise", 17, ExcavationCues::graveRise);
        cues.cue("ground_listener", 2, (CueKit k) -> once(k, "minecraft:entity.warden.heartbeat", 0.5D, 1.4D));
        cues.timed("hanging_launch", 30, ExcavationCues::hangingLaunch);
        cues.timed("hanging_glint", 7, ExcavationCues::hangingGlint);
        cues.cue("haste_tier", 5, ExcavationCues::hasteTier);
        cues.timed("landshaper_slam", 16, ExcavationCues::landshaperSlam);
        cues.cue("mud_coat", 2, (CueKit k) -> once(k, "minecraft:block.mud.hit", 0.6D, 1.0D));
        cues.cue("mud_fleck", 2, (CueKit k) -> once(k, "minecraft:block.mud.break", 0.5D, 1.1D));
        cues.cue("omni_mode", 2, ExcavationCues::omniMode);
        cues.cue("pit_snare", 10, ExcavationCues::pitSnare);
        cues.cue("seismic_ping", 40, (CueKit k) -> seismicPing(k, rock()));
        cues.cue("shaft_spring", 3, ExcavationCues::shaftSpring);
        cues.cue("sinkhole", TEAR_TICKS, ExcavationCues::sinkhole);
        SpelunkerSonar.register(cues);
        cues.cue("treasure", 7, ExcavationCues::treasure);
        ExcavationHitCues.register(cues);
        ExcavationClimbCues.register(cues);
        ExcavationBuildCues.register(cues);
        ExcavationAxesCues.register(cues);
        ExcavationBlockingCues.register(cues);
        ExcavationChronosCues.register(cues);
        ExcavationCraftingCues.register(cues);
        ExcavationGolemancyCues.register(cues);
        ExcavationBrewingCues.register(cues);
    }

    /** The cells of the client's world that are solid rock; none outside a world. */
    private static SpelunkerSonar.Rock rock() {
        ClientLevel level = Minecraft.getInstance() == null ? null : Minecraft.getInstance().level;
        if (level == null) {
            return (int x, int y, int z) -> false;
        }
        BlockPos.MutableBlockPos cell = new BlockPos.MutableBlockPos();
        return (int x, int y, int z) -> level.getBlockState(cell.set(x, y, z)).canOcclude();
    }

    /** One sound on the first tick and nothing drawn. */
    static void once(CueKit k, String sound, double volume, double pitch) {
        if (k.at(0)) {
            k.sound(sound, volume, pitch);
        }
    }

    private static CueKit.Brush soil(CueKit k) {
        Id block = k.id("block", null);
        return block != null ? k.block(block) : k.brush("adapt:dirt_clod");
    }

    static Id ground(CueKit k) {
        return k.id("block", Id.minecraft("dirt"));
    }

    /**
     * An Earth Mover hit from hiding: a low tongue of dark smoke rolls off the mob from where it was struck down to the
     * ground and out away from the striker. Earth Mover's own cue draws the soil on the same hit.
     */
    static void ambushLaunch(CueKit k) {
        Vec3 contact = k.contact();
        Vec3 floor = k.ground();
        Vec3 toward = CueKit.flat(contact.subtract(k.anchor()));
        Vec3 away = toward.lengthSquared() < 1.0E-6D ? k.heading() : toward.normalize().multiply(-1.0D);
        if (k.at(1)) {
            CueKit.Brush smoke = k.brush("minecraft:smoke");
            k.point(smoke, contact, away.multiply(0.02D));
            k.point(smoke, contact, new Vec3(0.0D, -0.01D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.6D, 0.9D);
        }
        if (k.during(1, AMBUSH_TICKS - 2)) {
            double drift = 0.01D * k.age();
            double drop = Math.max(0.0D, contact.y() - floor.y());
            Vec3 base = k.anchor();
            Vec3 start = contact.subtract(base);
            Vec3 low = new Vec3(start.x(), floor.y() - base.y() + drop * 0.45D, start.z()).add(away.multiply(0.05D + drift));
            Vec3 foot = new Vec3(start.x(), floor.y() - base.y() + 0.08D, start.z()).add(away.multiply(0.2D + drift));
            Vec3 roll = new Vec3(start.x(), floor.y() - base.y() + 0.05D, start.z()).add(away.multiply(0.4D + drift * 1.5D));
            Vec3 tip = new Vec3(start.x(), floor.y() - base.y() + 0.04D, start.z()).add(away.multiply(0.6D + drift * 2.0D));
            double alpha = 0.45D * Math.min(Math.min(1.0D, k.age() / 2.0D), (AMBUSH_TICKS - 1.0D - k.age()) / 5.0D);
            k.mesh(0, WorldMeshes.ribbon(GearMeshes.VEIL, base, new Vec3[]{start, low, foot, roll, tip},
                    new double[]{0.18D, 0.22D, 0.27D, 0.31D, 0.35D}).tint(SkillMaterial.STEALTH_SMOKE.packed()).alpha(Math.max(0.0D, alpha)));
        }
    }

    /** Share of the largest cushion a landing that absorbed argument {@code prevented} gets, 0 to 1. */
    static double absorbed(CueKit k) {
        return Math.max(0.0D, Math.min(1.0D, k.number("prevented", 0.0D) / CUSHION_FULL));
    }

    /** A cushioned landing: the ground's own sound, muffled further on a full negation. */
    private static void cushion(CueKit k, String sound) {
        if (k.at(0)) {
            k.sound(sound, 0.5D, 0.7D);
            Id thud = k.id("thud", null);
            if (thud != null) {
                k.sound(thud, k.anchor(), 0.6D, 0.6D);
            }
        }
    }

    /** Chips a cushioned landing throws: more the more it absorbed. */
    static int cushionChips(double absorbed) {
        return 3 + (int) Math.round(4.0D * absorbed);
    }

    /** A soft landing: a low mound of the landed block heaves out round the feet and a few chips of it hop and settle. */
    static void softCushion(CueKit k) {
        cushion(k, "minecraft:block.rooted_dirt.step");
        double s = absorbed(k);
        Id block = ground(k);
        Vec3 floor = k.ground();
        TradeArt.heaveRun(k, 0, floor, 0.3D, 0.6D + 0.9D * s, 0.08D + 0.1D * s, 0, 10, block);
        TradeArt.chipsOut(k, 1, floor.add(0.0D, 0.05D, 0.0D), null, block,
                TradeArt.Chips.settle(cushionChips(s), 0.06D, 0.12D, floor.y()), k.age(), 10);
    }

    /** Bone shards pop from the corpse with the payout. */
    private static void bonePayout(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("adapt:bone_shard"), k.at(0, 0.2D, 0), Vec3.UP, 40.0D, 5, 0.15D, 0.25D);
            k.sound("minecraft:block.bone_block.fall", 0.5D, 1.2D);
        }
    }

    /** Where a cleanse stain lies in a dug cell, and which way its face looks. */
    record Stain(Vec3 at, Vec3 normal, boolean floor) {
    }

    /**
     * The surface a cleanse stains in the dug cell centred on the anchor: its floor when the block under it is solid,
     * else the back wall beyond it along {@code into}; null when neither is there.
     */
    static Stain stain(Vec3 center, Vec3 into, SpelunkerSonar.Rock rock) {
        int x = (int) Math.floor(center.x());
        int y = (int) Math.floor(center.y());
        int z = (int) Math.floor(center.z());
        if (rock.solid(x, y - 1, z)) {
            return new Stain(center.add(0.0D, -RUNE_FLOOR, 0.0D), Vec3.UP, true);
        }
        Vec3 back = ExcavationDigCues.face(into);
        if (back.y() == 0.0D && rock.solid(x + (int) back.x(), y, z + (int) back.z())) {
            return new Stain(center.add(back.multiply(RUNE_FLOOR)), back.multiply(-1.0D), false);
        }
        return null;
    }

    /**
     * The cleansing dig: violet ink soaks into the floor of the dug cell (or its back wall with no floor) and a little
     * loose soil slumps over it from the edge.
     */
    static void curseSurface(CueKit k, SpelunkerSonar.Rock rock) {
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 0.7D);
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.8D);
        }
        Stain stain = stain(k.anchor(), k.vector("into", Vec3.ZERO), rock);
        if (stain == null) {
            return;
        }
        Id block = ground(k);
        double radius = 0.15D + 0.23D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        double alpha = k.age() < 6 ? 1.0D : Math.max(0.0D, (CURSE_TICKS - k.age()) / (double) (CURSE_TICKS - 6));
        double turn = GearMeshes.lay(stain.at());
        Vec3 on = stain.at().add(stain.normal().multiply(0.02D));
        k.mesh(0, WorldMeshes.disc(GearMeshes.SPLAT, on, radius * 0.75D, radius).axis(stain.normal()).segments(32).turn(turn)
                .tint(SkillMaterial.ENCHANTING_DARK_INK.packed()).alpha(0.85D * alpha));
        k.mesh(1, WorldMeshes.disc(GearMeshes.SPLAT, on.add(stain.normal().multiply(0.004D)), 0.0D, radius * 0.8D)
                .axis(stain.normal()).segments(32).turn(turn + 0.7D).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.8D * alpha));
        if (stain.floor()) {
            if (k.during(3, 10)) {
                double share = (k.age() - 3 + 1.0D) / 8.0D;
                double strength = k.age() < 8 ? 1.0D : (12.0D - k.age()) / 4.0D;
                TradeArt.heave(k, 2, stain.at(), RUNE_COLLAR, 0.15D, 0.06D * Math.sin(Math.min(1.0D, share) * Math.PI),
                        Math.max(0.0D, strength), block);
            }
        } else {
            Vec3 lip = stain.at().add(0.0D, 0.45D, 0.0D).add(stain.normal().multiply(0.06D));
            double floor = ExcavationArt.floor(k, stain.at(), stain.at().add(0.0D, -1.0D, 0.0D)).y();
            TradeArt.chipsOut(k, 2, lip, stain.normal(), block, TradeArt.Chips.settle(3, 0.03D, 0.0D, floor), k.age(), CURSE_TICKS);
        }
        if (k.at(2) || k.at(5)) {
            k.point(k.brush("adapt:shade_seep", "minecraft:squid_ink"), on.add(stain.normal().multiply(0.15D)),
                    stain.normal().multiply(-0.02D));
        }
    }

    /** The shaft mouth opens with one crown of its own soil. */
    private static void burrow(CueKit k) {
        TradeArt.heaveRun(k, 0, k.anchor(), 0.3D, 0.9D, 0.25D, 0, 9, ground(k));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.8D);
        }
    }

    /** The clod bursts in its own block and an impact ring snaps out. */
    private static void clodImpact(CueKit k) {
        TradeArt.chipsOut(k, 0, k.anchor(), null, ground(k), TradeArt.Chips.scatter(7, 0.09D, 0.1D, k.anchor().y() - 0.05D), k.age(), 10);
        if (k.at(0)) {
            k.point(k.brush("adapt:impact_ring"), k.anchor(), Vec3.ZERO);
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 1.0D);
            k.sound("minecraft:entity.player.attack.knockback", 0.4D, 0.8D);
        }
    }

    /** How far open a tear is at {@code age}: open over ticks 0 to 3, shut by {@code closed}. */
    static double tearOpen(int age, int closed) {
        if (age >= closed) {
            return 0.0D;
        }
        return Math.min(Shells.ease((age + 1.0D) / 4.0D), Shells.ease((closed - age) / 4.0D));
    }

    /** Dirt clods spilled by a departure: four, plus one for every 16 dirt spent up to eight. */
    static int ballastChips(int spent) {
        return 4 + Math.min(4, Math.max(0, spent) / 16);
    }

    /**
     * The life-saving blink. Where the player was, an upright tear opens and spits the spent dirt out as clods that
     * fall and rest; where they land (flag {@code arrive}), a flat fold closes at the feet in the landing soil.
     */
    static void dirtBallast(CueKit k) {
        if (k.flag("arrive")) {
            Vec3 floor = k.ground();
            RiftArt.floorTear(k, floor, k.heading(), 1.0D, 0.5D, Math.max(0.0D, 1.0D - (k.age() + 1.0D) / 8.0D));
            TradeArt.heaveRun(k, 0, floor, 0.2D, 0.7D, 0.12D, 0, 9, ground(k));
            if (k.at(0)) {
                k.sound("minecraft:block.rooted_dirt.step", 0.5D, 0.8D);
            }
            return;
        }
        Vec3 toward = CueKit.flat(k.vector("to", k.anchor().add(k.heading())).subtract(k.anchor()));
        Vec3 facing = toward.lengthSquared() < 1.0E-6D ? k.heading() : toward.normalize();
        Vec3 mouth = k.at(0.0D, 0.8D, 0.0D);
        double floorY = k.ground().y();
        RiftArt.tear(k, mouth, facing, 1.6D, 0.7D, tearOpen(k.age(), TEAR_TICKS));
        TradeArt.chipsOut(k, 0, mouth, facing.add(0.0D, 0.3D, 0.0D), Id.minecraft("dirt"),
                TradeArt.Chips.settle(ballastChips(k.integer("spent", 0)), 0.12D, 0.15D, floorY), k.age(), BALLAST_TICKS);
        ExcavationArt.pieces(k, 10, FxPiece.FRAGMENT, mouth, facing.add(0.0D, 0.3D, 0.0D),
                TradeArt.Chips.settle(2, 0.1D, 0.12D, floorY).size(0.16D, 0.18D), 0.18D,
                SkillMaterial.EXCAVATION_SOIL.packed(), 6, BALLAST_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.7D, 0.9D);
            k.sound("minecraft:block.gravel.fall", 0.6D, 0.8D);
        }
    }

    /** Cracks open under the thrown mob and a burst of earth is flung the way it is pushed. */
    private static void earthPillar(CueKit k) {
        Vec3 push = k.vector("push", Vec3.ZERO);
        Vec3 away = push.lengthSquared() > 1.0E-6D ? CueKit.flat(push).normalize() : new Vec3(1.0D, 0.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
            k.sound("minecraft:entity.evoker_fangs.attack", 0.4D, 0.7D);
        }
        TradeArt.fracture(k, 0, k.anchor(), 0.4D + 0.6D * Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((12.0D - k.age()) / 5.0D));
        if (k.at(2)) {
            k.cone(soil(k), k.at(0, 0.6D, 0), away.add(0, 0.9D, 0), 35.0D, 6, 0.15D, 0.28D);
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.6D);
        }
    }

    /** The soil cracks open and earth heaves three times as the grave mob claws out, with bone flecks for flag {@code bone}. */
    static void graveRise(CueKit k) {
        TradeArt.fracture(k, 0, k.anchor(), 0.4D + 0.4D * Shells.ease((k.age() + 1.0D) / 4.0D), Shells.ease((17.0D - k.age()) / 5.0D));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.6D);
        }
        if (k.at(4) || k.at(10) || k.at(16)) {
            Vec3 claw = CueKit.turn(new Vec3(0.3D, 0, 0), k.age() * 77.0D);
            Vec3 from = k.at(claw.x(), 0.1D, claw.z());
            k.cone(k.brush("adapt:dirt_clod"), from, claw.add(0, 1.0D, 0), 25.0D, 3, 0.1D, 0.2D);
            if (k.flag("bone")) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:white_ash").tint(SkillMaterial.TRAGOUL_IVORY), from,
                        claw.add(0, 1.0D, 0), 25.0D, 1, 0.1D, 0.18D);
            }
        }
        if (k.at(6)) {
            k.sound("minecraft:entity.zombie.ambient", 0.4D, 0.6D);
        }
    }

    /** The floor under a hanging mob's feet, searched {@link #HANG_GAP} blocks down; null past it. */
    static Vec3 hangFloor(CueKit k, Vec3 feet) {
        Vec3 near = k.groundAt(feet);
        if (near != null && near.y() <= feet.y() + 1.0E-3D) {
            return near;
        }
        Vec3 deep = k.groundAt(feet.add(0.0D, -CueKit.GROUND_REACH, 0.0D));
        return deep != null && deep.y() <= feet.y() && feet.y() - deep.y() <= HANG_GAP ? deep : null;
    }

    /** Height of the column under a hanging mob at {@code age} of a {@code ticks}-long hang, {@code full} at most. */
    static double hangHeight(int age, int ticks, double full) {
        double rise = Shells.ease(Math.min(1.0D, (age + 1.0D) / HANG_RISE));
        int release = ticks - HANG_RELEASE;
        double sink = age < release ? 1.0D : 1.0D - Shells.ease(Math.min(1.0D, (age - release + 1.0D) / HANG_RELEASE));
        return Math.max(0.0D, full * Math.min(rise, sink));
    }

    /**
     * Hanging Launch: one column of the ground's own soil surges up under the hanging mob and holds it, then crumbles
     * from the top into clods as the hang ends. Past a {@link #HANG_GAP}-block gap no column stands, only the clods.
     */
    static void hangingLaunch(CueKit k) {
        int ticks = Math.max(HANG_RELEASE + 1, k.lifetime());
        Id block = ground(k);
        Vec3 feet = k.anchor();
        Vec3 floor = hangFloor(k, feet);
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.7D);
        }
        int release = ticks - HANG_RELEASE;
        if (k.at(release)) {
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.9D);
        }
        double full = floor == null ? 0.0D : feet.y() - floor.y() - HANG_CLEARANCE;
        Vec3 base = floor == null ? feet : floor;
        if (full > 0.05D) {
            double height = hangHeight(k.age(), ticks, full);
            double fade = Math.min(1.0D, (ticks - k.age()) / 3.0D);
            if (height > 0.02D) {
                k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(block), base, new double[]{0.2D, 0.24D, 0.3D, 0.36D},
                                new double[]{height, height * 2.0D / 3.0D, height / 3.0D, 0.0D})
                        .segments(12).panels(SurfaceProfile.EARTH).repeat(2.0D).rows(0.0D, Math.max(0.3D, height))
                        .tint(SOIL_SHADE).alpha(fade));
            }
        }
        if (k.age() >= release) {
            Vec3 top = base.add(0.0D, Math.max(0.0D, full), 0.0D);
            TradeArt.chipsOut(k, 1, top, null, block, TradeArt.Chips.settle(6, 0.07D, 0.08D, base.y()), k.age() - release,
                    HANG_RELEASE + 1);
        }
    }

    /** The thrower's own aim glint on a hanging mob: small, green and for their eyes only. */
    static void hangingGlint(CueKit k) {
        Vec3 mob = k.entity("mob");
        if (mob != null) {
            GearMeshes.glint(k, 0, SkillMaterial.RANGED_LIGHT.packed(), mob.add(0.0D, k.number("height", 1.0D) * 0.5D, 0.0D),
                    0.15D, 0, 7);
        }
    }

    /** Three rising notes as the haste tier goes up. */
    private static void hasteTier(CueKit k) {
        for (int note = 0; note < 3; note++) {
            if (k.at(note * 2)) {
                k.sound("minecraft:block.note_block.chime", 0.5D, 1.0D + 0.25D * note);
            }
        }
    }

    /** A stable turn for a decal at one block cell's face, so it never re-rotates. */
    static double cellTurn(int x, int y, int z, int face) {
        long bits = x * 73856093L ^ y * 19349663L ^ z * 83492791L ^ face * 2654435761L;
        bits ^= bits >>> 17;
        return (bits & 0xFFFFL) / 65535.0D * Math.PI * 2.0D;
    }

    /** Ticks after the slam starts that step {@code step} of the crack is reached. */
    static boolean slamReached(int age, int step, int length) {
        return step >= 1 && step <= length && age >= step;
    }

    /**
     * The Landshaper slam splits the ground forward: a crack and a low ridge of the ground's own block run one block a
     * tick along the slam line, hugging the ground, with a burst of the soil at the feet.
     */
    static void landshaperSlam(CueKit k) {
        Vec3 heading = k.heading();
        int length = Math.max(1, Math.min(16, k.integer("length", 8)));
        Id block = ground(k);
        Vec3 feet = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.9D, 0.6D);
            k.sound("minecraft:block.gravel.fall", 0.8D, 0.7D);
        }
        TradeArt.chipsOut(k, 40, feet.add(0.0D, 0.05D, 0.0D), null, block, TradeArt.Chips.settle(5, 0.08D, 0.12D, feet.y()),
                k.age(), 10);
        for (int step = 1; step <= length; step++) {
            if (!slamReached(k.age(), step, length)) {
                continue;
            }
            int since = k.age() - step;
            if (since > 7) {
                continue;
            }
            Vec3 over = feet.add(heading.multiply(step));
            Vec3 on = ExcavationArt.floor(k, over.add(0.0D, 0.5D, 0.0D), over);
            double strength = ExcavationArt.pulse(since, 1, 3, 4);
            k.mesh(2 * step, TradeArt.fractureMesh(on.add(0.0D, 0.01D, 0.0D), Vec3.UP, 0.45D, cellTurn((int) Math.floor(on.x()),
                    (int) Math.floor(on.y()), (int) Math.floor(on.z()), step), TradeArt.CRACK, strength));
            TradeArt.heaveRun(k, 2 * step + 1, on, 0.25D, 0.55D, 0.18D, step, step + 6, block);
        }
        if (k.age() >= 1 && k.age() <= length && k.every(3)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.5D, 0.6D + 0.04D * k.age());
        }
    }

    /** The tool switches with a click, silent when the player turned the sounds off. */
    private static void omniMode(CueKit k) {
        if (k.at(0) && !k.flag("quiet")) {
            k.sound("minecraft:block.chain.place", 0.4D, 1.6D);
        }
    }

    /** The soil gives way under the caught mob in a closing funnel. */
    private static void pitSnare(CueKit k) {
        TradeArt.heaveRun(k, 0, k.anchor(), 1.0D, 0.35D, 0.2D, 0, 9, Id.minecraft("dirt"));
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.break", 0.7D, 0.6D);
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.4D, 0.8D);
        }
    }

    /** One face a seismic ping cracks, which way it looks and its fixed turn. */
    record PingFace(Vec3 at, Vec3 normal, double turn, double fromLine) {
    }

    /** The step whose front stands nearest {@code along} blocks out; every point of the line belongs to exactly one. */
    static long pingStep(double along, double speed) {
        return (long) Math.floor(along / speed + 0.5D);
    }

    /** The tick a ping of {@code speed} reaches an ore {@code distance} away. */
    static int pingArrive(double distance, double speed) {
        return Math.max(0, (int) Math.ceil(distance / Math.max(0.1D, speed)) - 1);
    }

    /**
     * The rock faces the ping's front cracks once it stands {@code along} blocks out: faces of the open cells within
     * {@link #PING_REACH} of the front whose centres fall in this step's thin slab of the line, at most
     * {@link #PING_REACH} from the line, nearest the line first, two at most. Each open face belongs to one step only.
     */
    static List<PingFace> pingFaces(Vec3 origin, Vec3 direction, double along, double speed, SpelunkerSonar.Rock rock) {
        Vec3 front = origin.add(direction.multiply(along));
        long step = pingStep(along, speed);
        int reach = (int) Math.ceil(PING_REACH);
        List<PingFace> found = new ArrayList<>();
        int fx = (int) Math.floor(front.x());
        int fy = (int) Math.floor(front.y());
        int fz = (int) Math.floor(front.z());
        for (int x = fx - reach; x <= fx + reach; x++) {
            for (int y = fy - reach; y <= fy + reach; y++) {
                for (int z = fz - reach; z <= fz + reach; z++) {
                    Vec3 cell = new Vec3(x + 0.5D, y + 0.5D, z + 0.5D);
                    double projected = cell.subtract(origin).dot(direction);
                    if (pingStep(projected, speed) != step || cell.subtract(front).length() > PING_REACH || rock.solid(x, y, z)) {
                        continue;
                    }
                    for (int index = 0; index < FACES.length; index++) {
                        int[] face = FACES[index];
                        if (!rock.solid(x + face[0], y + face[1], z + face[2])) {
                            continue;
                        }
                        Vec3 out = new Vec3(face[0], face[1], face[2]);
                        Vec3 at = cell.add(out.multiply(0.5D));
                        Vec3 offset = at.subtract(origin);
                        double fromLine = offset.subtract(direction.multiply(offset.dot(direction))).length();
                        if (fromLine <= PING_REACH) {
                            found.add(new PingFace(at, out.multiply(-1.0D), cellTurn(x, y, z, index), fromLine));
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(PingFace::fromLine));
        return found.size() > PING_FACES_PER_STEP ? List.copyOf(found.subList(0, PING_FACES_PER_STEP)) : found;
    }

    /** The open face of the ore's cell that looks most nearly back along the ping, or null when the ore is sealed in rock. */
    static PingFace oreFace(Vec3 target, Vec3 origin, SpelunkerSonar.Rock rock) {
        int x = (int) Math.floor(target.x());
        int y = (int) Math.floor(target.y());
        int z = (int) Math.floor(target.z());
        Vec3 back = origin.subtract(target);
        PingFace best = null;
        double bestAlong = Double.NEGATIVE_INFINITY;
        for (int index = 0; index < FACES.length; index++) {
            int[] face = FACES[index];
            if (rock.solid(x + face[0], y + face[1], z + face[2])) {
                continue;
            }
            Vec3 out = new Vec3(face[0], face[1], face[2]);
            double along = out.dot(back);
            if (along > bestAlong) {
                bestAlong = along;
                best = new PingFace(new Vec3(x + 0.5D, y + 0.5D, z + 0.5D).add(out.multiply(0.5D)), out, cellTurn(x, y, z, index), 0.0D);
            }
        }
        return best;
    }

    /** One crack decal laid still on a face for {@link #PING_DECAL_TICKS}: in over 1, held 2, out over 5. */
    private static void pingDecal(CueKit k, Vec3 at, Vec3 normal, double radius, double turn, int tint) {
        k.flourish(PING_DECAL_TICKS, (int age) -> TradeArt.fractureMesh(at, normal, radius, turn, tint,
                ExcavationArt.pulse(age, 1, 2, 5)));
    }

    /**
     * Seismic Ping, for the digger's eyes only: a dark hairline crack opens behind the dug block and then on the tunnel
     * walls nearest the line to the ore, one step a tick, each decal still where it was laid; stone knocks carry on
     * through the rock and the last crack, tinted toward the ore, opens on the ore itself when it is open to air.
     */
    static void seismicPing(CueKit k, SpelunkerSonar.Rock rock) {
        Vec3 origin = k.vector("origin", k.anchor());
        Vec3 target = k.vector("target", origin);
        double speed = Math.max(0.1D, k.number("speed", 0.8D));
        Vec3 face = ExcavationDigCues.face(k.vector("face", Vec3.UP));
        Rgb color = k.color("color", ORE);
        Vec3 path = target.subtract(origin);
        double distance = path.length();
        int arrive = pingArrive(distance, speed);
        int age = k.age();
        if (age > arrive) {
            return;
        }
        if (age == 0) {
            int bx = (int) Math.floor(origin.x() - face.x());
            int by = (int) Math.floor(origin.y() - face.y());
            int bz = (int) Math.floor(origin.z() - face.z());
            if (rock.solid(bx, by, bz)) {
                pingDecal(k, origin.subtract(face.multiply(0.5D)), face, PING_END_RADIUS, cellTurn(bx, by, bz, 6), TradeArt.CRACK);
            }
        }
        if (distance < 1.0E-3D) {
            return;
        }
        Vec3 direction = path.multiply(1.0D / distance);
        double along = Math.min(distance, (age + 1.0D) * speed);
        if (age < arrive) {
            for (PingFace wall : pingFaces(origin, direction, along, speed, rock)) {
                pingDecal(k, wall.at(), wall.normal(), PING_WALL_RADIUS, wall.turn(), TradeArt.CRACK);
            }
            if (age % PING_KNOCK_EVERY == 0) {
                k.sound(Id.minecraft("block.stone.hit"), origin.add(direction.multiply(along)), 0.35D, 0.6D);
            }
            return;
        }
        k.sound(Id.minecraft("block.stone.hit"), target, 0.6D, 0.8D);
        PingFace ore = oreFace(target, origin, rock);
        if (ore != null) {
            pingDecal(k, ore.at(), ore.normal(), PING_END_RADIUS, ore.turn(), ExcavationArt.mix(TradeArt.CRACK, color.packed(), 0.4D));
        }
    }

    /** A short soil geyser at the shaft mouth on the spring. */
    private static void shaftSpring(CueKit k) {
        if (k.during(0, 2)) {
            k.cone(k.brush("adapt:dirt_clod"), k.at(0, 0.1D, 0), Vec3.UP, 12.0D, 4, 0.35D, 0.5D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.piston.extend", 0.5D, 0.8D);
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 0.8D);
        }
    }

    /**
     * A mob blinks into the dug hole. Where it stood the soil caves into a flat violet-black tear that shuts, with void
     * motes; at the hole (flag {@code rise}) dirt bursts up round a pop of void as it arrives.
     */
    static void sinkhole(CueKit k) {
        if (k.flag("rise")) {
            if (k.at(0)) {
                k.cone(k.brush("adapt:dirt_clod"), k.anchor(), Vec3.UP, 30.0D, 6, 0.2D, 0.32D);
                RiftArt.pop(k, k.anchor(), 0.2D, 0.6D, SkillMaterial.RIFT_VOID.packed());
                k.sound("minecraft:block.rooted_dirt.break", 0.7D, 0.7D);
                k.sound("minecraft:entity.enderman.teleport", 0.4D, 1.0D);
            }
            return;
        }
        TradeArt.heaveRun(k, 0, k.anchor(), 1.1D, 0.3D, 0.2D, 0, 9, Id.minecraft("dirt"));
        Vec3 floor = k.ground();
        RiftArt.floorTear(k, floor, k.heading(), 1.2D, 0.6D, tearOpen(k.age(), TEAR_TICKS));
        if (k.at(0)) {
            CueKit.Brush mote = k.brush(RiftArt.MOTE, "minecraft:reverse_portal");
            for (int index = 0; index < 3; index++) {
                Vec3 at = CueKit.turn(new Vec3(0.25D, 0.0D, 0.0D), index * 120.0D);
                k.point(mote, floor.add(at.x(), 0.05D, at.z()), new Vec3(0.0D, 0.02D, 0.0D));
            }
            k.sound("minecraft:block.gravel.break", 0.6D, 0.6D);
        }
    }

    /** The find pops out of the block top with a brush puff and a glint, brighter on a rare roll. */
    private static void treasure(CueKit k) {
        boolean rare = k.flag("rare");
        if (k.at(0)) {
            k.cone(k.brush("adapt:sand_grain"), k.anchor(), Vec3.UP, 45.0D, 4, 0.05D, 0.12D);
            k.sound("minecraft:item.brush.brushing.gravel.complete", 0.6D, 1.0D);
        }
        if (k.at(5)) {
            CueMotifs.scatter(k, k.brush("adapt:xp_glint"), k.at(0, 0.6D, 0), 0.1D, rare ? 10 : 5, 0.1D, false);
            k.sound("minecraft:item.brush.brushing.sand.complete", rare ? 0.9D : 0.6D, 1.0D);
        }
    }

    /** A rune or book breaks out of the soil with a chime. */
    private static void runeSurface(CueKit k) {
        TradeArt.heaveRun(k, 0, k.at(0, -0.1D, 0), 0.25D, 0.6D, 0.15D, 0, 9, Id.minecraft("dirt"));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.6D, 1.0D);
            k.sound("minecraft:block.enchantment_table.use", 0.4D, 1.3D);
        }
    }
}
