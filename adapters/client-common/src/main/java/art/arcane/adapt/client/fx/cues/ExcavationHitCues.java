package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Excavation's smaller beats: tool strain, shaft ends, finds, OMNI changes and clod follow-ups. */
final class ExcavationHitCues {
    static final int GRADE_TICKS = 14;
    static final int MUD_TICKS = 8;
    static final int SEEP_TICKS = 14;
    static final double SEEP_GRAVITY = 0.045D;
    static final int CLOT_TICKS = 12;
    static final int CLOT_FLIGHT = 8;
    static final double CLOT_LIFT = 0.6D;
    static final int RETURN_TICKS = 12;
    /** Wet mud, the colour of the mud block. */
    private static final int MUD = 0x3C393C;

    private ExcavationHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tool_strain", 10, ExcavationHitCues::toolStrain);
        cues.cue("shaft_floor", 10, ExcavationHitCues::shaftFloor);
        cues.cue("shaft_dig", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:item.shovel.flatten", 0.4D, k.number("pitch", 1.0D)));
        cues.cue("drop_catch", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:entity.item.pickup", 0.3D, 1.4D));
        cues.cue("drop_overflow", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:block.dispenser.fail", 0.4D, 1.0D));
        cues.cue("grave_soul", 2, (CueKit k) -> ExcavationCues.once(k, "minecraft:block.soul_sand.break", 0.5D, 0.8D));
        cues.cue("bone_unearth", 2, ExcavationHitCues::boneUnearth);
        cues.cue("sonar_fizzle", 2, ExcavationHitCues::sonarFizzle);
        cues.cue("omni_split", 2, ExcavationHitCues::omniSplit);
        cues.cue("omni_merge", 2, ExcavationHitCues::omniMerge);
        cues.cue("grade_settle", GRADE_TICKS, ExcavationHitCues::gradeSettle);
        cues.cue("focused_strike", 2, ExcavationHitCues::focusedStrike);
        cues.cue("ender_lift", 10, ExcavationHitCues::enderLift);
        cues.cue("clod_ricochet", 10, ExcavationHitCues::clodRicochet);
        cues.cue("mud_splat", MUD_TICKS, ExcavationHitCues::mudSplat);
        cues.cue("mud_strike", MUD_TICKS, ExcavationHitCues::mudStrike);
        cues.cue("plague_seep", SEEP_TICKS, ExcavationHitCues::plagueSeep);
        cues.cue("plague_clot", CLOT_TICKS, ExcavationHitCues::plagueClot);
        cues.cue("grave_return", RETURN_TICKS, ExcavationHitCues::graveReturn);
    }

    private static CueKit.Brush soil(CueKit k) {
        Id block = k.id("block", null);
        return block != null ? k.block(block) : k.brush("adapt:dirt_clod");
    }

    /** A worn tool strains: a hairline crack star at its head with the server's warning sound. */
    private static void toolStrain(CueKit k) {
        Vec3 facing = k.heading();
        Vec3 head = k.toolHead();
        TradeArt.fracture(k, 0, head, facing.multiply(-1.0D), 0.15D + 0.1D * Shells.ease((k.age() + 1.0D) / 3.0D),
                Shells.ease((10.0D - k.age()) / 4.0D));
        if (k.at(0)) {
            Id sound = k.id("sound", null);
            if (sound != null) {
                k.sound(sound, head, 0.4D, k.number("pitch", 1.0D));
            }
        }
    }

    /** The shaft bottoms out: its rim caves in once with a thud. */
    private static void shaftFloor(CueKit k) {
        TradeArt.heaveRun(k, 0, k.anchor(), 0.9D, 0.35D, 0.2D, 0, 9, k.id("block", Id.minecraft("dirt")));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.8D, 0.6D);
            k.sound("minecraft:block.gravel.fall", 0.5D, 0.6D);
        }
    }

    /** Bones spit up from a burial; anything else is a chime. */
    private static void boneUnearth(CueKit k) {
        if (k.at(0)) {
            if (k.flag("bony")) {
                k.cone(k.brush("adapt:bone_shard", "minecraft:crit"), k.anchor(), Vec3.UP, 35.0D, 4, 0.15D, 0.28D);
                k.sound("minecraft:block.bone_block.break", 0.6D, 1.0D);
            } else {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.4D);
            }
        }
    }

    /** The scan is not ready or found nothing: a low note, nothing drawn. */
    private static void sonarFizzle(CueKit k) {
        if (k.at(0)) {
            if (k.flag("failed")) {
                k.sound("minecraft:block.note_block.hat", 0.4D, 0.65D);
            } else {
                k.sound("minecraft:block.note_block.bass", 0.5D, 1.0D);
            }
        }
    }

    /** The merged tool comes apart in a puff of chips at the hand. */
    private static void omniSplit(CueKit k) {
        if (k.at(0)) {
            k.scatter(k.brush("adapt:rock_chip", "minecraft:crit"), k.toolHead(), 4, 0.3D, 0.04D);
            k.sound("minecraft:block.chain.break", 0.4D, 1.4D);
            k.sound("minecraft:item.trident.return", 0.3D, 1.2D);
        }
    }

    /** Two tools lock together with a gear flash at the hand. */
    private static void omniMerge(CueKit k) {
        if (k.at(0)) {
            CueMotifs.scatter(k, k.brush("adapt:gear_spark", "minecraft:electric_spark"), k.toolHead(), 0.05D, 6, 0.08D, false);
            k.sound("minecraft:block.anvil.use", 0.4D, 1.4D);
        }
    }

    /** One soil ring a finished grade settles with: its centre along the plot and its outer radius. */
    record GradeRing(Vec3 offset, double radius) {
    }

    /**
     * Rings that fit a plot {@code hx} by {@code hz} from its centre: one per short side's worth of the long side, up to
     * six, spaced along the long side, each reaching 0.9 of the short half-width so none leaves the plot.
     */
    static List<GradeRing> gradeRings(double hx, double hz) {
        double shortHalf = Math.min(hx, hz);
        double longHalf = Math.max(hx, hz);
        int count = Math.max(1, Math.min(6, (int) Math.ceil(longHalf / shortHalf - 1.0E-9D)));
        double span = longHalf - shortHalf;
        List<GradeRing> rings = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            double along = count == 1 ? 0.0D : -span + 2.0D * span * index / (count - 1);
            Vec3 offset = hx >= hz ? new Vec3(along, 0.0D, 0.0D) : new Vec3(0.0D, 0.0D, along);
            rings.add(new GradeRing(offset, shortHalf * 0.9D));
        }
        return rings;
    }

    /** A finished grade settles: low rings of the fill soil spread inside the plot, and clods drop at its corners. */
    static void gradeSettle(CueKit k) {
        double hx = Math.max(0.5D, k.number("hx", 2.0D));
        double hz = Math.max(0.5D, k.number("hz", 2.0D));
        Id block = ExcavationCues.ground(k);
        Vec3 floor = k.ground();
        List<GradeRing> rings = gradeRings(hx, hz);
        for (int index = 0; index < rings.size(); index++) {
            GradeRing ring = rings.get(index);
            TradeArt.heaveRun(k, index, floor.add(ring.offset()), 0.3D, ring.radius(), 0.12D, 0, 12, block);
        }
        if (k.at(6)) {
            CueKit.Brush clod = k.brush("adapt:dirt_clod", "minecraft:ash");
            for (int[] corner : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
                Vec3 at = floor.add(corner[0] * (hx - 0.5D), 0.4D, corner[1] * (hz - 0.5D));
                k.point(clod, at, new Vec3(0.0D, -0.06D, 0.0D));
                k.point(clod, at.add(0.08D, 0.1D, -0.06D), new Vec3(0.0D, -0.05D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.6D, 0.9D);
        }
    }

    /**
     * A wet clod splats: mud chips fly off the mob's waist along the throw and settle under it, with two short mud
     * splash tongues. The lump the clod leaves on the chest is the {@code mud_lump} layer.
     */
    static void mudSplat(CueKit k) {
        Vec3 along = CueKit.flat(k.vector("direction", k.heading()));
        Vec3 normal = along.lengthSquared() < 1.0E-6D ? null : along.normalize().add(0.0D, 0.2D, 0.0D);
        TradeArt.chipsOut(k, 0, k.anchor(), normal, k.id("block", Id.minecraft("mud")),
                TradeArt.Chips.settle(4, 0.08D, 0.06D, k.ground().y()), k.age(), MUD_TICKS);
        BrewDrops.splash(k, 4, MUD, new Vec3(0.45D, 0.2D, 0.25D), 0.4D, 0, 6);
        BrewDrops.splash(k, 5, MUD, new Vec3(-0.3D, 0.15D, -0.4D), 0.4D, 0, 6);
        if (k.at(0)) {
            k.sound("minecraft:block.mud.place", 0.6D, 0.9D);
        }
    }

    /** The focused melee hit knocks the mud lump off: a dark red rake at the contact and the lump's mud drops to the ground. */
    static void mudStrike(CueKit k) {
        Vec3 contact = k.contact();
        Vec3 out = CueKit.flat(contact.subtract(k.anchor()));
        Vec3 facing = out.lengthSquared() < 1.0E-6D ? k.heading().multiply(-1.0D) : out.normalize();
        GearMeshes.slash(k, 0, SkillMaterial.HUNTER_BLOOD.packed(), contact.add(facing.multiply(0.05D)), facing, Vec3.UP, 0.3D,
                95.0D, 40.0D, 0, 6);
        TradeArt.chipsOut(k, 1, contact, null, Id.minecraft("mud"), TradeArt.Chips.settle(3, 0.03D, 0.02D, k.ground().y()),
                k.age(), MUD_TICKS);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.9D);
            k.sound("minecraft:block.mud.break", 0.5D, 1.0D);
        }
    }

    /** Where the rot's drop {@code index} leaves the contact, a little off it so the three do not share a path. */
    static Vec3 seepStart(Vec3 contact, int index) {
        Vec3 off = CueKit.turn(new Vec3(0.12D, 0.0D, 0.0D), 40.0D + index * 125.0D);
        return contact.add(off.x(), -0.05D * index, off.z());
    }

    /** Tick drop {@code index} lands on a floor {@code drop} blocks under where it left, falling from tick {@code start}. */
    static int seepLands(double drop, int start) {
        return start + (int) Math.ceil(Math.sqrt(Math.max(0.0D, drop) * 2.0D / SEEP_GRAVITY));
    }

    /**
     * Plague Clods: three dark red drops of rot leave the struck point at ticks 0, 3 and 6, fall to the ground and
     * pool there; the pools spread, then shrink away over the last six ticks.
     */
    static void plagueSeep(CueKit k) {
        Vec3 contact = k.contact();
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        int pool = ExcavationArt.mix(blood, 0x000000, 0.35D);
        for (int index = 0; index < 3; index++) {
            int start = index * 3;
            if (k.age() < start) {
                continue;
            }
            Vec3 from = seepStart(contact, index);
            Vec3 floor = ExcavationArt.floor(k, from, k.ground());
            int lands = seepLands(from.y() - floor.y(), start);
            if (k.age() < lands) {
                double t = k.age() - start;
                Vec3 at = from.add(0.0D, -0.5D * SEEP_GRAVITY * t * t, 0.0D);
                k.mesh(index, WorldMeshes.sphere(ExcavationArt.GLOBE, at, 0.04D, 6, 0.0D, 1.0D).tint(blood));
                continue;
            }
            double spread = Shells.ease(Math.min(1.0D, (k.age() - lands + 1.0D) / 3.0D));
            double fade = Math.min(1.0D, (SEEP_TICKS - k.age()) / 6.0D);
            k.mesh(3 + index, WorldMeshes.disc(GearMeshes.SPLAT, floor.add(0.0D, 0.002D * index, 0.0D), 0.0D,
                    (0.05D + 0.13D * spread) * Math.max(0.2D, fade)).segments(24).turn(GearMeshes.lay(from)).tint(pool)
                    .alpha(0.9D * Math.max(0.0D, fade)));
        }
        if (k.at(0)) {
            k.point(k.brush("adapt:bone_shard", "minecraft:white_ash").tint(SkillMaterial.TRAGOUL_IVORY), contact,
                    new Vec3(0.0D, -0.02D, 0.0D));
            k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.5D, 0.8D);
        }
    }

    /** Where the clot is {@code age} ticks into its lob from {@code from} to {@code to}. */
    static Vec3 clotAt(Vec3 from, Vec3 to, int age) {
        double t = Math.max(0.0D, Math.min(1.0D, age / (double) CLOT_FLIGHT));
        return from.add(to.subtract(from).multiply(t)).add(0.0D, CLOT_LIFT * 4.0D * t * (1.0D - t), 0.0D);
    }

    /**
     * The rot jumps from a corpse: a clot of it is lobbed in a short arc from argument {@code from} onto the next mob at
     * the anchor, landing on tick {@link #CLOT_FLIGHT}, where it splats with bone flecks.
     */
    static void plagueClot(CueKit k) {
        Vec3 from = k.vector("from", k.anchor());
        int blood = SkillMaterial.TRAGOUL_BLOOD.packed();
        if (k.age() < CLOT_FLIGHT) {
            k.mesh(0, WorldMeshes.sphere(ExcavationArt.GLOBE, clotAt(from, k.anchor(), k.age() + 1), 0.1D, 8, 0.0D, 1.0D).tint(blood));
            return;
        }
        BrewDrops.splash(k, 1, blood, new Vec3(0.4D, 0.25D, 0.2D), 0.35D, CLOT_FLIGHT, 4);
        BrewDrops.splash(k, 2, blood, new Vec3(-0.3D, 0.2D, -0.35D), 0.35D, CLOT_FLIGHT, 4);
        if (k.at(CLOT_FLIGHT)) {
            CueKit.Brush bone = k.brush("adapt:bone_shard", "minecraft:white_ash").tint(SkillMaterial.TRAGOUL_IVORY);
            k.point(bone, k.anchor(), new Vec3(0.06D, 0.08D, 0.02D));
            k.point(bone, k.anchor(), new Vec3(-0.05D, 0.07D, -0.04D));
            k.sound("minecraft:block.sculk.spread", 0.6D, 0.9D);
        }
    }

    /** A focused strike: an impact ring snaps out at the struck point with a crit. */
    private static void focusedStrike(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), Vec3.ZERO);
            k.sound("minecraft:entity.player.attack.crit", 0.8D, 0.8D);
        }
    }

    /** The shaft lifts its digger: one ender ring at the floor as the rise starts. */
    private static void enderLift(CueKit k) {
        Looks.wave(k, 0, k.at(0, 0.05D, 0), 0.9D, 0.15D, 0xB070E8);
        if (k.at(0)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.2D);
        }
    }

    /** A clod ricochets: a chip streak skips in a low arc from one target to the next. */
    private static void clodRicochet(CueKit k) {
        Vec3 span = k.vector("span", Vec3.ZERO);
        TradeArt.chipTrail(k, 0, k.anchor(), k.anchor().add(span), Id.minecraft("coarse_dirt"), 4, (k.age() + 1.0D) / 5.0D, 0.1D);
        if (k.at(4)) {
            k.scatter(k.brush("adapt:dirt_clod", "minecraft:crit"), k.anchor().add(span), 4, 0.15D, 0.06D);
            k.sound("minecraft:block.gravel.hit", 0.6D, 1.2D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.hit", 0.6D, 1.4D);
        }
    }

    /**
     * A risen servant sinks back into the ground: the soil closes round it from 0.8 to 0.25 over the ten ticks it
     * sinks, its crest as tall as a share of the body ({@code height}).
     */
    static void graveReturn(CueKit k) {
        double crest = 0.2D * Math.max(0.6D, Math.min(1.2D, k.number("height", 1.95D) / 1.95D));
        TradeArt.heaveRun(k, 0, k.anchor(), 0.8D, 0.25D, crest, 0, 9, Id.minecraft("dirt"));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.place", 0.7D, 0.6D);
            k.sound("minecraft:block.sculk.step", 0.4D, 0.8D);
        }
    }
}
