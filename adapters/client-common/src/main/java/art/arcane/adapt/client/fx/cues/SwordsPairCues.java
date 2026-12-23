package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the pair abilities Swords leads: blade-laid bands and glints, and what each partner leaves behind. */
final class SwordsPairCues {
    static final Id VEIL = Shells.texture("veil");
    static final Id TIME_SAND = Shells.texture("time_sand");
    static final Id RUNE_BAND = Shells.texture("rune_band");
    static final Id GLYPH = Shells.texture("glyph");
    static final Id GUST = Shells.texture("gust");
    static final Id IMPACT = Shells.texture("impact");
    static final Id STITCH = Shells.texture("stitch");
    static final Id BLOOD_GLOBE = Shells.texture("blood_globe");
    private static final int STEEL = SkillMaterial.SWORDS_STEEL.packed();
    private static final int GOLD = SkillMaterial.SWORDS_GOLD.packed();
    private static final int CRIMSON = 0xB02030;
    private static final double HAND_FOV = Math.toRadians(35.0D);
    private static final int SCRIPT_LIFE = 30;
    private static final int SCRIPT_HOLD = 22;
    private static final double SCRIPT_DEPTH = 0.75D;
    private static final Vec3 PIP = new Vec3(0.04D, 0.04D, 0.07D);
    private static final Vec3 DOWN = new Vec3(0.0D, -1.0D, 0.0D);
    /** Chronos sand's fall speed in blocks per tick. */
    private static final double SAND_FALL = 0.07D;

    private SwordsPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tonic_edge", 20, SwordsPairCues::tonicEdge);
        cues.cue("splash_cut", 14, SwordsPairCues::splashCut);
        cues.cue("stolen_second", 12, SwordsPairCues::stolenSecond);
        cues.cue("stolen_runes", 14, SwordsPairCues::stolenRunes);
        cues.cue("flowing_script", SCRIPT_LIFE, SwordsPairCues::flowingScript);
        cues.cue("wind_cutter", 10, SwordsPairCues::windCutter);
        cues.cue("pack_duel", 12, SwordsPairCues::packDuel);
        cues.cue("execution_burst", 30, SwordsPairCues::executionBurst);
        cues.cue("broken_blade", 10, SwordsPairCues::brokenBlade);
        cues.cue("blindside_mark", 12, SwordsPairCues::blindsideMark);
        cues.cue("passing_cut", 10, SwordsPairCues::passingCut);
        cues.cue("footwork", 8, SwordsPairCues::footwork);
        cues.cue("slipped_blow", 12, SwordsPairCues::slippedBlow);
        cues.cue("orrery", 10, SwordsPairCues::orrery);
        cues.cue("load_bearing", 10, SwordsPairCues::loadBearing);
        cues.cue("bulwark", 10, SwordsPairCues::bulwark);
        cues.cue("guardbreaker", 8, SwordsPairCues::guardbreaker);
        cues.cue("flying_edge", 14, SwordsPairCues::flyingEdge);
        cues.cue("barkblood", 12, SwordsPairCues::barkblood);
        cues.cue("riposte_bash", 12, SwordsPairCues::riposteBash);
        cues.timed("pent_cut", 120, SwordsPairCues::pentCut);
    }

    /**
     * Tonic Edge: on each hit a faint swirl of the buff's colour runs up the blade; on a kill that gives time back
     * ({@code extended}) a brighter glint runs the whole blade and a low drink sound plays. On either path straight wisps
     * of the buff's colour rise beside the body, one per counted effect, then thin out. The wielder in first person sees
     * one wisp at the lower corner beside the sword.
     */
    static void tonicEdge(CueKit k) {
        boolean extended = k.flag("extended");
        if (k.during(0, 3)) {
            BladeLine blade = BladeLine.of(k);
            if (blade != null) {
                double share = Math.min(blade.reach(k), (k.age() + 1.0D) / 4.0D);
                int glow = extended ? GOLD : k.color("color", SkillMaterial.BREWING_GLASS).packed();
                GearMeshes.glint(k, 0, glow, blade.along(share), extended ? 0.16D : 0.1D, 0, 4);
            }
        }
        if (extended && k.at(1)) {
            k.sound("minecraft:entity.generic.drink", 0.25D, 1.2D);
        }
        int tint = k.color("color", SkillMaterial.BREWING_GLASS).packed();
        double rise = 0.20D * Shells.ease(Math.max(0.0D, Math.min(1.0D, (k.age() - 2.0D) / 4.0D)));
        double alpha = 0.8D * Math.min(Math.min(1.0D, (k.age() + 1.0D) / 3.0D), Math.max(0.0D, (20.0D - k.age()) / 6.0D));
        if (k.firstPersonActor()) {
            CueKit.Camera camera = k.camera();
            if (camera == null) {
                return;
            }
            Vec3 up = camera.up().multiply(scale(camera));
            Vec3 top = viewPoint(k, camera, 0.62D, -0.50D, 0.75D).add(up.multiply(rise));
            wisp(k, 1, top.subtract(up.multiply(0.30D)), top, tint, alpha);
            GearMeshes.glint(k, 8, SkillMaterial.BREWING_GLASS.packed(), top, 0.16D, 6, 4);
        } else {
            int count = Math.max(1, Math.min(5, k.integer("count", 1)));
            Vec3 side = k.handSide(true);
            for (int index = 0; index < count; index++) {
                Vec3 base = k.anchor().add(0.0D, 0.6D + rise, 0.0D).add(CueKit.turn(side, 120.0D * index).multiply(0.45D));
                Vec3 top = base.add(0.0D, 0.30D, 0.0D);
                wisp(k, 1 + index, base, top, tint, alpha);
                GearMeshes.glint(k, 8 + index, SkillMaterial.BREWING_GLASS.packed(), top, 0.16D, 6, 4);
            }
        }
    }

    /**
     * Splash Cut: a glass-break burst in the potion's colour opens inside the slash, a ring of that colour runs out to the
     * potion's radius beside a thin crimson ring, a stain settles on the ground and droplets fly up.
     */
    static void splashCut(CueKit k) {
        Rgb color = k.color("color", SkillMaterial.BREWING_GLASS);
        double radius = Math.max(1.0D, k.number("radius", 4.0D));
        Vec3 ground = k.at(0.0D, -0.9D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, color.packed(), ground, 0.3D, radius, 0, 8);
        GearMeshes.shock(k, 1, GearMeshes.STRAND, CRIMSON, ground.add(0.0D, 0.05D, 0.0D), 0.3D, radius * 0.8D, 1, 7);
        GearMeshes.splat(k, 2, color.packed(), ground, radius * 0.5D, GearMeshes.lay(ground), 2, 12);
        if (k.at(0)) {
            CueKit.Brush drop = k.brush("adapt:swords/drip", "minecraft:witch").tint(color);
            k.scatter(drop, k.anchor(), 10, radius * 0.25D, 0.05D);
            k.sound("minecraft:entity.splash_potion.break", 0.6D, 1.0D);
        }
    }

    private static void wisp(CueKit k, int slot, Vec3 base, Vec3 top, int tint, double alpha) {
        k.mesh(slot, WorldMeshes.ribbon(VEIL, base, new Vec3[]{Vec3.ZERO, top.subtract(base)}, new double[]{0.08D, 0.08D})
                .tint(tint).alpha(alpha));
    }

    /**
     * A point fixed on the first-person screen, {@code right}, {@code up} and {@code forward} in the camera's frame and
     * scaled with the field of view as vanilla scales the hand; {@code right} is toward the main arm.
     */
    static Vec3 viewPoint(CueKit k, CueKit.Camera camera, double right, double up, double forward) {
        Vec3 hand = k.handView(true);
        double toward = hand == null || hand.subtract(camera.position()).dot(camera.right()) >= 0.0D ? 1.0D : -1.0D;
        double scale = scale(camera);
        return camera.position().add(camera.forward().multiply(forward)).add(camera.right().multiply(right * toward * scale))
                .add(camera.up().multiply(up * scale));
    }

    private static double scale(CueKit.Camera camera) {
        double fov = Math.max(1.0D, Math.min(179.0D, camera.view().fov()));
        return Math.tan(Math.toRadians(fov) / 2.0D) / Math.tan(HAND_FOV);
    }

    /**
     * Stolen Second: brass sand runs down the sword from hilt to tip, the edge catches a pale gold glint as the swing
     * locks charged, and a few grains fall off the blade.
     */
    static void stolenSecond(CueKit k) {
        BladeLine blade = BladeLine.of(k);
        if (blade == null) {
            return;
        }
        double shown = Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        double alpha = 0.8D * (k.age() < 4 ? 1.0D : Math.max(0.0D, (10.0D - k.age()) / 6.0D));
        double scroll = -0.3D * k.age();
        blade.band(k, 0, TIME_SAND, SkillMaterial.CHRONOS_BRASS.packed(), 0.07D, 0.0D, Math.min(shown, 0.6D), alpha, scroll);
        blade.band(k, 1, TIME_SAND, SkillMaterial.CHRONOS_SAND.packed(), 0.07D, 0.6D, shown, alpha, scroll);
        GearMeshes.glint(k, 2, GOLD, blade.along(blade.reach(k)), 0.14D, 4, 3);
        if (k.during(4, 8)) {
            double share = 0.2D + 0.15D * (k.age() - 4);
            if (share <= blade.reach(k)) {
                Rgb tone = k.age() % 2 == 0 ? SkillMaterial.CHRONOS_BRASS : SkillMaterial.CHRONOS_SAND;
                k.point(k.brush("adapt:sand_grain", "minecraft:white_ash").tint(tone), blade.along(share),
                        new Vec3(k.gauss(0.01D), -SAND_FALL, k.gauss(0.01D)));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.5D, 1.9D);
        }
    }

    /**
     * Stolen Runes: a violet ink scuff on the gear piece that lost the level, and one rune card that peels off it, arcs
     * to the attacker's sword and sinks in with a pale gold catch along the blade and a green experience glint.
     */
    static void stolenRunes(CueKit k) {
        Vec3 gear = k.anchor();
        Vec3 wielder = k.entity("to");
        Vec3 toward = wielder == null ? k.heading() : GearMeshes.unit(CueKit.flat(wielder.subtract(gear)), k.heading());
        Vec3 across = CueKit.side(toward);
        if (k.age() <= 10) {
            double scuff = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 2.0D), Math.max(0.0D, (11.0D - k.age()) / 6.0D));
            k.mesh(0, WorldMeshes.card(GLYPH, gear.add(toward.multiply(0.01D)), new double[]{0.11D, 0.11D}, new double[]{0.11D, -0.11D})
                    .axis(Vec3.UP).across(across).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.9D * scuff));
        }
        BladeLine blade = BladeLine.of(k, "to");
        Vec3 landing = blade != null ? blade.middle() : wielder == null ? null : wielder.add(0.0D, 1.0D, 0.0D);
        if (k.during(1, 9)) {
            double t = (k.age() - 1.0D) / 8.0D;
            Vec3 end = landing == null ? gear.add(toward.multiply(1.0D)).add(0.0D, 0.3D, 0.0D) : landing;
            Vec3 at = gear.add(end.subtract(gear).multiply(t)).add(0.0D, 0.4D * Math.sin(Math.PI * t), 0.0D);
            double half = k.age() < 6 ? 0.09D : 0.09D - 0.065D * Math.min(1.0D, (k.age() - 5.0D) / 3.0D);
            boolean settling = blade != null && k.age() >= 8;
            double strength = (landing == null ? 1.0D - t : 1.0D) * (settling ? 1.0D : k.nearCamera(at, 0.6D));
            Vec3 face = CueKit.turn(across, 30.0D * k.age());
            Vec3 behind = Vec3.UP.cross(face).normalize().multiply(0.005D);
            k.mesh(1, WorldMeshes.card(GLYPH, at.add(behind), new double[]{half * 1.15D, half * 1.15D}, new double[]{half * 1.15D, -half * 1.15D})
                    .axis(Vec3.UP).across(face).tint(SkillMaterial.ENCHANTING_DARK_INK.packed()).alpha(strength));
            k.mesh(2, WorldMeshes.card(GLYPH, at, new double[]{half, half}, new double[]{half, -half})
                    .axis(Vec3.UP).across(face).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(strength));
        }
        if (blade != null && k.during(9, 11)) {
            double share = Math.min(blade.reach(k), (k.age() - 8.0D) / 3.0D);
            GearMeshes.glint(k, 3, GOLD, blade.along(share), 0.14D, 9, 3);
        }
        if (k.at(9) && landing != null) {
            k.point(k.brush("adapt:xp_glint", "minecraft:enchant"), landing, Vec3.ZERO);
            k.sound(Id.minecraft("entity.experience_orb.pickup"), landing, 0.25D, 1.5D);
        }
        if (k.at(1)) {
            k.sound(Id.minecraft("block.enchantment_table.use"), gear, 0.4D, 1.3D);
        }
    }

    /**
     * Flowing Script: violet ink script writes itself along the held sword from hilt to tip, as far as the run's stacks
     * reach, then sinks into the steel with a green experience glint; a raised enchantment adds a green glint at the tip.
     */
    static void flowingScript(CueKit k) {
        BladeLine blade = BladeLine.of(k);
        if (blade == null) {
            return;
        }
        double length = Math.min(1.0D, Math.max(1, k.integer("stacks", 5)) / 5.0D);
        double written = length * Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        double proud = Math.max(0.0D, Math.min(1.0D, (SCRIPT_LIFE - 1.0D - k.age()) / (SCRIPT_LIFE - 1.0D - SCRIPT_HOLD)));
        ScriptLine line = ScriptLine.of(k, blade, proud);
        if (proud > 0.0D) {
            k.mesh(0, line.glyphs(written).tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(proud));
        }
        boolean raised = k.flag("raised");
        if (raised) {
            GearMeshes.glint(k, 1, SkillMaterial.ENCHANTING_EXPERIENCE.packed(), line.at(length), 0.16D, 8, 4);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.5D, 1.1D);
        }
        if (k.at(8)) {
            k.point(k.brush("adapt:xp_glint", "minecraft:enchant"), line.at(written), Vec3.ZERO);
            k.sound("minecraft:block.enchantment_table.use", 0.35D, 1.4D);
            if (raised) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.2D);
            }
        }
    }

    /**
     * Where Flowing Script is written: {@code length} blocks from {@code start} along {@code along}, facing {@code toward}.
     * Vanilla draws the wielder's own item over the world, so in first person the line runs beside the blade's inner edge;
     * everyone else sees it on the flat of the sword, which a resting arm holds level.
     */
    private record ScriptLine(Vec3 start, Vec3 along, Vec3 toward, double length, double width) {
        /** The line {@code proud} of the steel, 1 clear of it and 0 inside it. */
        static ScriptLine of(CueKit k, BladeLine blade, double proud) {
            CueKit.Camera camera = k.camera();
            if (blade.firstPerson() && camera != null) {
                double tall = SCRIPT_DEPTH * Math.tan(Math.toRadians(camera.view().fov()) / 2.0D);
                Vec3 right = camera.right().multiply(blade.hilt().subtract(camera.position()).dot(camera.right()) < 0.0D ? -tall : tall);
                Vec3 up = camera.up().multiply(tall);
                Vec3 start = camera.position().add(camera.forward().multiply(SCRIPT_DEPTH))
                        .add(right.multiply(1.19D - 0.13D * proud)).add(up.multiply(0.08D * proud - 0.44D));
                return new ScriptLine(start, right.multiply(0.54D).add(up.multiply(0.84D)).normalize(),
                        camera.forward().multiply(-1.0D), 0.9D * tall, 0.23D * tall);
            }
            Vec3 along = GearMeshes.unit(CueKit.flat(blade.tip().subtract(blade.hilt())), new Vec3(0.0D, 0.0D, 1.0D));
            Vec3 toward = camera == null ? Vec3.UP : GearMeshes.unit(camera.position().subtract(blade.middle()), Vec3.UP);
            return new ScriptLine(blade.hilt().add(along.multiply(0.1D)).add(toward.multiply(0.08D * proud)), along, toward, 0.75D, 0.18D);
        }

        Vec3 at(double share) {
            return start.add(along.multiply(length * share));
        }

        /** The glyphs written so far, each keeping its place as the line grows. */
        WorldMeshes.Mesh glyphs(double share) {
            double half = length * share * 0.5D;
            return WorldMeshes.card(RUNE_BAND, at(share * 0.5D), new double[]{half, half}, new double[]{width * 0.5D, -width * 0.5D})
                    .axis(GearMeshes.unit(toward.cross(along), Vec3.UP)).across(along.multiply(-1.0D))
                    .repeat(length * share / (width * 4.0D));
        }
    }

    /**
     * Wind Cutter: a wide steel swing sweeps round the player at waist height, a ring of pushed air rolls out to the
     * thrown creatures and on, and each thrown creature shows a short orange hit that rides it as it flies. In first
     * person the swing leaves the quarter in front of the eyes open and the ring rolls out lower.
     */
    static void windCutter(CueKit k) {
        Vec3 facing = k.heading();
        double radius = Math.max(1.3D, k.number("radius", 4.0D));
        double reach = Math.max(1.3D, Math.min(radius, k.number("reach", 1.3D)));
        boolean firstPerson = k.firstPersonActor();
        Vec3 waist = k.anchor().add(0.0D, 0.9D, 0.0D);
        double swing = GearMeshes.window(k, 0, 6);
        if (swing >= 0.0D) {
            double gap = Math.toRadians(firstPerson ? 90.0D : 60.0D);
            double grown = (Math.PI * 2.0D - gap) * Math.min(1.0D, 0.35D + swing * 1.3D);
            double ahead = GearMeshes.angle(Vec3.UP, facing);
            double hand = wrap(GearMeshes.angle(Vec3.UP, k.handSide(true)) - ahead) >= 0.0D ? 1.0D : -1.0D;
            double start = ahead + hand * gap / 2.0D;
            double finish = start + hand * grown;
            k.mesh(0, WorldMeshes.disc(GearMeshes.SLASH, waist, 1.3D * 0.45D, 1.3D).axis(Vec3.UP)
                    .sweep(Math.min(start, finish), Math.max(start, finish)).segments(24).ends(0.06D, 0.06D)
                    .tint(STEEL).alpha(GearMeshes.flare(swing) * ringNear(k, waist, 1.3D)));
        }
        if (k.age() <= 7) {
            double ring = k.age() <= 2 ? 1.3D + (reach - 1.3D) * Shells.ease((k.age() + 1.0D) / 3.0D)
                    : reach + (radius - reach) * (k.age() - 2.0D) / 5.0D;
            double alpha = k.age() <= 2 ? 0.45D : 0.45D * (1.0D - (k.age() - 2.0D) / 5.0D);
            Vec3 centre = k.anchor().add(0.0D, firstPerson ? 0.6D : 0.9D, 0.0D);
            k.mesh(1, WorldMeshes.band(GUST, centre, ring, -0.175D, 0.175D).segments(Math.max(24, Math.min(96, (int) Math.round(ring * 14.0D))))
                    .repeat(Math.max(2.0D, Math.round(Math.PI * 2.0D * ring / 1.5D))).tint(SkillMaterial.KINETICS_AIR.packed())
                    .alpha(alpha * ringNear(k, centre, ring)));
        }
        if (k.during(0, 2)) {
            for (int index = 0; index < 4; index++) {
                Vec3 mob = k.entity("m" + index);
                if (mob == null) {
                    continue;
                }
                Vec3 back = GearMeshes.unit(CueKit.flat(k.anchor().subtract(mob)), facing.multiply(-1.0D));
                Vec3 hit = mob.add(0.0D, 1.0D, 0.0D).add(back.multiply(0.3D));
                k.mesh(2 + index, WorldMeshes.card(IMPACT, hit, new double[]{0.2D, 0.2D}, new double[]{0.2D, -0.2D}).axis(Vec3.UP)
                        .across(CueKit.side(back)).tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha((3.0D - k.age()) / 3.0D));
                if (k.at(0)) {
                    CueKit.Brush gust = k.brush("adapt:gust", "minecraft:cloud").tint(SkillMaterial.KINETICS_AIR);
                    k.point(gust, hit, back.multiply(-0.1D).add(0.0D, 0.02D, 0.0D));
                    k.point(gust, hit, CueKit.turn(back, 25.0D).multiply(-0.08D));
                }
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.8D, 0.9D);
        }
        if (k.at(1)) {
            k.sound("minecraft:block.piston.extend", 0.6D, 1.1D);
        }
    }

    /** {@link CueKit#nearCamera} at the point of a level ring of {@code radius} round {@code centre} nearest the camera. */
    private static double ringNear(CueKit k, Vec3 centre, double radius) {
        CueKit.Camera camera = k.camera();
        if (camera == null) {
            return 1.0D;
        }
        Vec3 out = GearMeshes.unit(CueKit.flat(camera.position().subtract(centre)), new Vec3(1.0D, 0.0D, 0.0D));
        return k.nearCamera(centre.add(out.multiply(radius)));
    }

    private static double wrap(double radians) {
        double turned = radians % (Math.PI * 2.0D);
        if (turned > Math.PI) {
            return turned - Math.PI * 2.0D;
        }
        return turned <= -Math.PI ? turned + Math.PI * 2.0D : turned;
    }

    /**
     * Pack Duel, for the owner alone: a warm leather collar strap tightens round the pet that took a foe off their
     * hands, with a gold glint at its front, following the pet as it fights.
     */
    static void packDuel(CueKit k) {
        Vec3 pet = k.entity("pet");
        if (pet == null) {
            return;
        }
        double girth = Math.max(0.12D, k.number("girth", 0.35D));
        Vec3 neck = pet.add(0.0D, k.number("neck", 0.6D), 0.0D);
        if (k.age() <= 10) {
            double tighten = 0.06D * (1.0D - Math.min(1.0D, k.age() / 3.0D));
            double strength = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 2.0D), Math.max(0.0D, (11.0D - k.age()) / 4.0D));
            NatureLooks.collar(k, 0, neck, girth + tighten, strength, SkillMaterial.TAMING_HIDE.packed());
        }
        Vec3 front = GearMeshes.unit(CueKit.flat(k.anchor().subtract(neck)), k.heading());
        GearMeshes.glint(k, 1, SkillMaterial.TAMING_GOLD.packed(), neck.add(front.multiply(girth)), 0.12D, 1, 5);
        if (k.at(0)) {
            k.sound(Id.minecraft("block.tripwire.attach"), neck, 0.35D, 1.3D);
        }
    }

    /**
     * Execution Burst: a thin steel rim cuts outward from the corpse with a low translucent blood dome behind it, ivory
     * bone chips skitter out and settle, and a blood stain spreads and soaks away. A camera inside the dome sees only
     * its far half.
     */
    static void executionBurst(CueKit k) {
        double radius = Math.max(0.5D, k.number("radius", 4.0D));
        Vec3 feet = k.anchor();
        Vec3 ground = k.ground();
        double reach = 0.4D + (radius - 0.4D) * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 7.0D));
        int segments = Math.max(24, Math.min(96, (int) Math.round(reach * 14.0D)));
        if (k.age() <= 6) {
            k.mesh(0, WorldMeshes.band(GearMeshes.STRAND, feet.add(0.0D, 0.4D, 0.0D), reach, -0.03D, 0.03D).segments(segments)
                    .repeat(Math.max(2.0D, Math.round(reach * 4.0D))).tint(STEEL).alpha(1.0D - k.age() / 7.0D));
        }
        if (k.age() <= 7) {
            double envelope = Math.min(1.0D, Math.max(0.0D, (8.0D - k.age()) / 5.0D));
            k.mesh(1, dome(k, ground, reach, envelope));
        }
        if (k.age() >= 1 && k.age() <= 16) {
            TradeArt.chipsOut(k, 2, feet.add(0.0D, 0.3D, 0.0D), null, Id.minecraft("bone_block"),
                    TradeArt.Chips.settle(5, 0.25D, 0.15D, ground.y()).size(0.10D, 0.12D).tint(SkillMaterial.TRAGOUL_IVORY.packed()),
                    k.age() - 1, 16);
        }
        GearMeshes.splat(k, 8, SkillMaterial.TRAGOUL_BLOOD.packed(), ground, 0.9D, GearMeshes.lay(ground), 2, 28);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.7D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.warden.attack_impact", 0.35D, 1.3D);
        }
    }

    /** The low blood dome of {@code radius} on {@code ground}; only its far half, fainter, for a camera inside it. */
    static WorldMeshes.Mesh dome(CueKit k, Vec3 ground, double radius, double envelope) {
        int rings = 6;
        double[] radii = new double[rings + 1];
        double[] heights = new double[rings + 1];
        for (int ring = 0; ring <= rings; ring++) {
            double angle = Math.PI * 0.5D * ring / rings;
            radii[ring] = radius * Math.sin(angle);
            heights[ring] = 0.35D * radius * Math.cos(angle);
        }
        WorldMeshes.Mesh dome = WorldMeshes.lathe(BLOOD_GLOBE, ground, radii, heights).segments(32)
                .tint(SkillMaterial.TRAGOUL_BLOOD.packed());
        CueKit.Camera camera = k.camera();
        Vec3 view = camera == null ? null : CueKit.flat(ground.subtract(camera.position()));
        if (view != null && view.length() < radius) {
            double away = GearMeshes.angle(Vec3.UP, GearMeshes.unit(view, k.heading()));
            return dome.sweep(away - Math.PI / 2.0D, away + Math.PI / 2.0D).ends(0.15D, 0.15D).alpha(0.25D * envelope);
        }
        return dome.alpha(0.35D * envelope);
    }

    /**
     * Broken Blade. Put away: a steel glint slides down the main-hand side and linen wraps snap tight round the fists.
     * Broken: the shards burst from the hand, with the same wraps. In first person only the main fist, at the lower
     * corner where vanilla draws the bare arm, gets a wrap.
     */
    static void brokenBlade(CueKit k) {
        BladeLine blade = BladeLine.of(k);
        if (blade == null) {
            return;
        }
        boolean broke = k.flag("broke");
        Vec3 down = GearMeshes.unit(blade.hilt().subtract(blade.tip()), DOWN);
        if (!broke) {
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, blade.along(blade.reach(k)), blade.hilt().add(down.multiply(0.3D)), 0.05D, 0, 5);
        } else if (k.at(0)) {
            Vec3 out = down.multiply(-1.0D);
            k.cone(k.brush("adapt:swords/shard", "minecraft:crit"), blade.hand(), out.add(0.0D, 0.4D, 0.0D), 55.0D, 12, 0.15D, 0.45D);
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), blade.hand(), out, 30.0D, 8, 0.2D, 0.5D);
            k.point(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), blade.hand(), Vec3.ZERO);
        }
        if (k.during(2, 8)) {
            wrap(k, 1, blade.hand());
            if (!blade.firstPerson() && blade.offHand() != null) {
                wrap(k, 2, blade.offHand());
            }
        }
        if (k.at(3)) {
            k.scatter(k.brush("adapt:knuckle_spark", "minecraft:crit").tint(SkillMaterial.UNARMED_WARM_WHITE), blade.hand(), 3, 0.08D, 0.04D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.wool.hit", 0.5D, 1.1D);
        }
        if (!broke && k.at(3)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.3D);
        }
    }

    /** A linen wrap card at a fist that turns a quarter round the wrist over three ticks and fades. */
    private static void wrap(CueKit k, int slot, Vec3 fist) {
        double turn = 90.0D * Math.min(1.0D, (k.age() - 2.0D) / 3.0D);
        double alpha = k.age() <= 5 ? 1.0D : Math.max(0.0D, (9.0D - k.age()) / 4.0D);
        k.mesh(slot, WorldMeshes.card(STITCH, fist, new double[]{0.09D, 0.09D}, new double[]{0.04D, -0.04D}).axis(Vec3.UP)
                .across(CueKit.turn(k.handSide(true), turn)).tint(SkillMaterial.UNARMED_LINEN.packed()).alpha(alpha));
    }

    /**
     * Blind Side, for the attacker alone: the unseen opening strike leaves a short steel nick on the target and a thin
     * tongue of smoke that curls off it and thins out, so the blindside mark reads where it was set.
     */
    static void blindsideMark(CueKit k) {
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 toward = GearMeshes.unit(CueKit.flat(k.anchor().subtract(target)), k.heading());
        Vec3 across = CueKit.side(toward);
        Vec3 struck = target.add(0.0D, k.number("height", 1.0D), 0.0D).add(toward.multiply(k.number("skin", 0.3D)));
        GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, struck.add(across.multiply(0.15D)).add(0.0D, 0.1D, 0.0D),
                struck.subtract(across.multiply(0.15D)).add(0.0D, -0.1D, 0.0D), 0.035D, 0, 5);
        double rise = 0.02D * k.age();
        double alpha = 0.6D * Math.min(Math.min(1.0D, (k.age() + 1.0D) / 2.0D), Math.max(0.0D, (12.0D - k.age()) / 8.0D));
        Vec3 base = struck.add(0.0D, rise, 0.0D);
        Vec3[] curl = {Vec3.ZERO, new Vec3(0.0D, 0.12D, 0.0D).add(across.multiply(0.04D)),
                new Vec3(0.0D, 0.25D, 0.0D).subtract(across.multiply(0.02D))};
        k.mesh(1, WorldMeshes.ribbon(VEIL, base, curl, new double[]{0.10D, 0.07D, 0.04D}).tint(SkillMaterial.STEALTH_SMOKE.packed())
                .alpha(alpha));
    }

    /**
     * Passing Cut. On the dash a thin pale-air streak runs ahead along the path at waist height with a steel thread at
     * the blade's height; on each cut ({@code cut}) a steel nick line crosses the creature at the contact point with a
     * few steel sparks thrown along the dash, and the sweep rises in pitch cut by cut.
     */
    static void passingCut(CueKit k) {
        Vec3 heading = k.heading();
        if (k.flag("cut")) {
            Vec3 across = CueKit.side(heading).multiply(0.3D).add(0.0D, 0.2D, 0.0D);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, k.anchor().subtract(across), k.anchor().add(across), 0.05D, 0, 5);
            GearMeshes.glint(k, 1, GOLD, k.anchor().add(across.multiply(0.6D)), 0.2D, 1, 4);
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), heading, 30.0D, 4, 0.15D, 0.3D);
                if (k.flag("voice")) {
                    k.sound("minecraft:entity.player.attack.sweep", 0.6D, k.number("pitch", 1.3D));
                }
            }
            return;
        }
        Vec3 waist = k.anchor().add(0.0D, 0.9D, 0.0D);
        GearMeshes.streak(k, 0, GearMeshes.STRAND, SkillMaterial.AGILITY_AIR.packed(), waist, waist.add(heading.multiply(3.0D)), 0.08D, 0, 7);
        Vec3 hand = waist.add(k.handSide(true).multiply(0.35D)).add(0.0D, 0.1D, 0.0D);
        GearMeshes.streak(k, 1, GearMeshes.STRAND, STEEL, hand, hand.add(heading.multiply(2.5D)), 0.03D, 1, 6);
        if (k.at(0)) {
            k.sound("minecraft:item.trident.riptide_1", 0.3D, 1.3D);
        }
    }

    /**
     * Footwork. A low leather-dust ring kicks out at the ground under the runner with a puff thrown back against the run;
     * when plating was added ({@code plating}) a steel glint opens at the chest.
     */
    static void footwork(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 ground = k.ground();
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, SkillMaterial.AGILITY_LEATHER.packed(), ground, 0.15D, 0.6D, 0, 6);
        boolean plating = k.flag("plating");
        if (plating) {
            GearMeshes.glint(k, 1, STEEL, k.anchor().add(0.0D, 1.1D, 0.0D), 0.2D, 1, 5);
        }
        if (k.at(0)) {
            k.cone(k.brush("adapt:gust", "minecraft:cloud").tint(SkillMaterial.AGILITY_LEATHER), ground,
                    heading.multiply(-1.0D).add(0.0D, 0.3D, 0.0D), 40.0D, 4, 0.05D, 0.15D);
            k.sound("minecraft:entity.player.attack.knockback", 0.4D, 1.2D);
        }
        if (plating && k.at(1)) {
            k.sound("minecraft:item.armor.equip_iron", 0.3D, 1.3D);
        }
    }

    /**
     * Slipped Blow. On the dodge a pale-air afterimage of the body stands where the player was and drifts off along
     * {@code direction} as it fades; on the critical answer ({@code crit}) a pale-gold edge glint and a steel nick line
     * open at the contact point.
     */
    static void slippedBlow(CueKit k) {
        Vec3 heading = k.heading();
        if (k.flag("crit")) {
            Vec3 across = CueKit.side(heading).multiply(0.35D).add(0.0D, 0.25D, 0.0D);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, k.anchor().add(across), k.anchor().subtract(across), 0.06D, 0, 5);
            GearMeshes.glint(k, 1, GOLD, k.anchor(), 0.3D, 0, 6);
            if (k.at(0)) {
                k.sound("minecraft:entity.player.attack.crit", 0.9D, 1.0D);
            }
            return;
        }
        double fade = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 3.0D), Math.max(0.0D, (12.0D - k.age()) / 8.0D));
        Vec3 chest = k.anchor().add(0.0D, 0.9D, 0.0D).add(heading.multiply(0.04D * k.age()));
        k.mesh(0, WorldMeshes.card(VEIL, chest, new double[]{0.3D, 0.35D, 0.3D}, new double[]{0.9D, 0.0D, -0.9D}).axis(Vec3.UP)
                .across(CueKit.side(heading)).tint(SkillMaterial.AGILITY_AIR.packed()).alpha(0.55D * fade));
        if (k.at(0)) {
            k.scatter(k.brush("adapt:gust", "minecraft:cloud").tint(SkillMaterial.AGILITY_AIR), chest, 4, 0.35D, 0.02D);
            k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.1D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.breeze.jump", 0.4D, 0.7D);
        }
    }

    /**
     * Orrery, by {@code phase}. 0: a chalk ring sweeps out to {@code radius} at chest height as chips of the carried
     * {@code block} lift out of the slash. 1: a ring block strikes; chips of it knock out with a stone hit. 2: a shot
     * stops on the ring with a steel glint and the arrow hit. 3: the ring folds back in to the body with the pickup sound.
     */
    static void orrery(CueKit k) {
        int phase = k.integer("phase", 0);
        Id block = k.id("block", Id.minecraft("cobblestone"));
        double radius = k.number("radius", 2.5D);
        Vec3 ground = k.ground();
        double floor = ground == null ? k.anchor().y() - 1.2D : ground.y();
        switch (phase) {
            case 1 -> {
                TradeArt.chipsOut(k, 0, k.anchor(), null, block, TradeArt.Chips.scatter(6, 0.14D, 0.08D, floor), k.age(), 10);
                if (k.at(0)) {
                    k.sound("minecraft:block.stone.hit", 0.9D, 0.9D);
                }
            }
            case 2 -> {
                GearMeshes.glint(k, 0, STEEL, k.anchor(), 0.18D, 0, 5);
                if (k.at(0)) {
                    k.sound("minecraft:entity.arrow.hit", 0.8D, 1.1D);
                }
            }
            case 3 -> {
                GearMeshes.shock(k, 0, GearMeshes.SHOCK, SkillMaterial.ARCHITECT_CHALK.packed(), k.anchor(), radius, 0.3D, 0, 6);
                if (k.at(0)) {
                    k.sound("minecraft:entity.item.pickup", 0.7D, 0.9D);
                }
            }
            default -> {
                GearMeshes.shock(k, 0, GearMeshes.SHOCK, SkillMaterial.ARCHITECT_CHALK.packed(), k.anchor(), 0.5D, radius, 0, 8);
                GearMeshes.glint(k, 1, STEEL, k.anchor(), 0.2D, 0, 4);
                TradeArt.chipsOut(k, 2, k.anchor(), Vec3.UP, block, TradeArt.Chips.thrown(6, 0.15D), k.age(), 10);
                if (k.at(0)) {
                    k.sound("minecraft:block.stone.place", 0.8D, 0.8D);
                }
            }
        }
    }

    /**
     * Load-Bearing. Chips of the spent {@code block} burst from the chest and settle at the feet with a low stone
     * break; a small steel glint holds where the blow landed.
     */
    static void loadBearing(CueKit k) {
        Id block = k.id("block", Id.minecraft("cobblestone"));
        Vec3 ground = k.ground();
        double floor = ground == null ? k.anchor().y() - 1.1D : ground.y();
        TradeArt.chipsOut(k, 0, k.anchor(), null, block, TradeArt.Chips.scatter(8, 0.12D, 0.06D, floor), k.age(), 10);
        GearMeshes.glint(k, 1, STEEL, k.anchor(), 0.16D, 0, 4);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.4D, 1.1D);
        }
    }

    /**
     * Bulwark. A chalk outline flashes round the {@code width} by {@code height} wall that rises from the placed block,
     * on the face toward {@code direction}: the base and sides on the first beat, the top on the second, each with a
     * stone place sound, while chips of {@code block} settle at its foot.
     */
    static void bulwark(CueKit k) {
        Vec3 normal = k.heading();
        Vec3 along = CueKit.side(normal);
        int width = k.integer("width", 3);
        int height = k.integer("height", 2);
        Id block = k.id("block", Id.minecraft("cobblestone"));
        int half = width / 2;
        Vec3 face = k.anchor().add(normal.multiply(0.51D)).add(0.0D, -0.5D, 0.0D);
        Vec3 left = face.add(along.multiply(-half - 0.5D));
        Vec3 right = face.add(along.multiply(width - half - 0.5D));
        Vec3 up = new Vec3(0.0D, height, 0.0D);
        int chalk = SkillMaterial.ARCHITECT_CHALK.packed();
        GearMeshes.streak(k, 0, GearMeshes.STRAND, chalk, left, right, 0.04D, 0, 6);
        GearMeshes.streak(k, 1, GearMeshes.STRAND, chalk, left, left.add(up), 0.04D, 0, 6);
        GearMeshes.streak(k, 2, GearMeshes.STRAND, chalk, right, right.add(up), 0.04D, 0, 6);
        GearMeshes.streak(k, 3, GearMeshes.STRAND, chalk, left.add(up), right.add(up), 0.04D, 2, 6);
        TradeArt.chipsOut(k, 4, face, normal, block, TradeArt.Chips.settle(5, 0.12D, 0.04D, face.y()), k.age(), 10);
        if (k.at(0) || k.at(2)) {
            k.sound("minecraft:block.stone.place", 0.9D, k.at(0) ? 0.9D : 1.05D);
        }
    }

    /**
     * Guardbreaker. At the struck guard a steel nick line crosses the body and a few steel sparks and wood chips fly out
     * along the lunge, with more chips when the armor shredded ({@code shred}); a split shield ({@code shield}) breaks with the shield sound, otherwise the axe strips the armor.
     */
    static void guardbreaker(CueKit k) {
        Vec3 facing = k.heading();
        Vec3 across = CueKit.side(facing).multiply(0.35D).add(0.0D, 0.25D, 0.0D);
        GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, k.anchor().add(across), k.anchor().subtract(across), 0.06D, 0, 6);
        GearMeshes.glint(k, 1, GOLD, k.anchor(), 0.25D, 0, 6);
        if (k.at(0)) {
            k.cone(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), facing, 45.0D, 10, 0.15D, 0.4D);
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), facing, 30.0D, 6, 0.2D, 0.45D);
            k.disc(k.brush("adapt:impact_ring", "minecraft:sweep_attack"), k.anchor(), facing, 0.1D, 1, 0.0D, 0.0D);
            if (k.flag("shred")) {
                k.scatter(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), 6, 0.3D, 0.08D);
            }
            k.sound(k.flag("shield") ? "minecraft:item.shield.break" : "minecraft:item.axe.strip", 0.9D, 1.0D);
            k.sound("minecraft:entity.player.attack.strong", 0.6D, 1.0D);
        }
    }

    /**
     * Flying Edge. On the throw a thin steel thread runs from the hand to the struck spot ({@code to}) and fades; on the
     * hit ({@code hit}) a steel nick crosses the creature and wood chips from the shred settle out; a shield stop
     * ({@code blocked}) is one steel glint; the blade coming home ({@code back}) is a glint at the hand.
     */
    static void flyingEdge(CueKit k) {
        if (k.flag("blocked")) {
            GearMeshes.glint(k, 0, STEEL, k.anchor(), 0.2D, 0, 5);
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
            }
            return;
        }
        if (k.flag("back")) {
            GearMeshes.glint(k, 0, STEEL, k.anchor(), 0.15D, 0, 5);
            if (k.at(0)) {
                k.sound("minecraft:item.trident.return", 0.6D, 1.2D);
            }
            return;
        }
        if (k.flag("hit")) {
            Vec3 heading = k.heading();
            Vec3 across = CueKit.side(heading).multiply(0.3D).add(0.0D, 0.2D, 0.0D);
            GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, k.anchor().subtract(across), k.anchor().add(across), 0.05D, 0, 5);
            GearMeshes.glint(k, 1, GOLD, k.anchor(), 0.2D, 0, 5);
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), heading, 35.0D, 5, 0.15D, 0.3D);
                k.scatter(k.brush("adapt:woodchip", "minecraft:crit"), k.anchor(), 4, 0.25D, 0.06D);
                k.sound("minecraft:entity.player.attack.sweep", 0.8D, 1.0D);
            }
            return;
        }
        Vec3 to = k.vector("to", k.anchor());
        GearMeshes.streak(k, 0, GearMeshes.STRAND, STEEL, k.anchor(), to, 0.03D, 0, 8);
        if (k.at(0)) {
            k.sound("minecraft:item.trident.throw", 0.7D, 1.2D);
        }
    }

    /**
     * Barkblood. Bark chips settle over the shoulders, more of them for each of the {@code stacks} held, with a faint
     * bark-brown ring at the feet and a low wood place sound that rises a little per stack.
     */
    static void barkblood(CueKit k) {
        int stacks = Math.max(1, k.integer("stacks", 1));
        Id log = Id.minecraft("oak_log");
        Vec3 ground = k.ground();
        double floor = ground == null ? k.anchor().y() - 1.0D : ground.y();
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, SkillMaterial.AXES_BARK.packed(), k.at(0.0D, -0.9D, 0.0D), 0.2D, 0.7D, 0, 6);
        TradeArt.chipsOut(k, 1, k.anchor().add(0.0D, 0.5D, 0.0D), null, log, TradeArt.Chips.settle(3 + stacks * 2, 0.12D, 0.04D, floor), k.age(), 12);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.4D, 0.8D + 0.1D * stacks);
        }
    }

    /**
     * Riposte Bash. Two steel rings run out along the ground to {@code radius}, the second a beat behind, with a slate
     * dust wave kicked up inside them, denser for each of {@code struck} and a deep shield block into a sweep. With flag {@code spark}, at a struck
     * creature: steel crit sparks thrown away from the player along {@code direction}.
     */
    static void riposteBash(CueKit k) {
        if (k.flag("spark")) {
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), k.heading(), 50.0D, 8, 0.2D, 0.45D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.at(0.0D, -0.05D, 0.0D);
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, STEEL, ground, 0.3D, radius, 0, 8);
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, STEEL, ground, 0.2D, radius * 0.8D, 2, 8);
        if (k.at(0)) {
            k.disc(k.brush("adapt:dustwave", "minecraft:poof").tint(SkillMaterial.BLOCKING_SLATE), ground, Vec3.UP, radius * 0.5D, 1 + Math.min(4, k.integer("struck", 1)), 0.0D, 0.0D);
            k.sound("minecraft:item.shield.block", 0.9D, 0.6D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.9D, 1.0D);
        }
    }

    /**
     * Pent Cut. While blows are held, {@code blows} of {@code cap} steel pips sit in a row across the shield face, lit
     * for each stored blow. With flag {@code store}, at the shield: a steel glint and a shield block that rises in pitch
     * per blow. With flag {@code release}, at the struck creature: one steel nick per blow fans across the body and
     * steel sparks burst out, a heavier burst with a crit sound when {@code crit}.
     */
    static void pentCut(CueKit k) {
        int blows = Math.max(0, k.integer("blows", 0));
        if (k.flag("store")) {
            GearMeshes.glint(k, 0, STEEL, k.anchor(), 0.2D, 0, 6);
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 0.9D + 0.1D * blows);
            }
            return;
        }
        if (k.flag("release")) {
            Vec3 facing = k.heading();
            Vec3 side = CueKit.side(facing);
            for (int i = 0; i < Math.min(blows, 8); i++) {
                double fan = blows <= 1 ? 0.0D : -0.4D + 0.8D * i / (blows - 1);
                Vec3 across = side.multiply(0.5D).add(0.0D, fan, 0.0D);
                GearMeshes.streak(k, i, GearMeshes.STRAND, STEEL, k.anchor().subtract(across), k.anchor().add(across), 0.05D, i / 2, 6);
            }
            if (k.at(0)) {
                k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), k.anchor(), facing, 40.0D, k.flag("crit") ? 18 : 8, 0.25D, 0.6D);
                k.sound("minecraft:entity.player.attack.crit", 0.9D, k.flag("crit") ? 0.8D : 1.1D);
            }
            return;
        }
        int cap = Math.max(1, k.integer("cap", 3));
        Vec3 shield = k.shieldPoint(false);
        Vec3 facing = GearMeshes.unit(CueKit.flat(k.look()), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 side = CueKit.side(facing);
        double alpha = k.envelope(3, 6) * k.firstPersonFade(shield);
        for (int i = 0; i < Math.min(blows, cap); i++) {
            double across = (i - (cap - 1) / 2.0D) * 0.07D;
            Vec3 at = shield.add(facing.multiply(0.06D)).add(side.multiply(across)).add(0.0D, 0.2D, 0.0D);
            Quat lean = Quat.axisAngle((float) side.x(), (float) side.y(), (float) side.z(), 0.4F);
            k.mesh(i, WorldMeshes.piece(at, FxPiece.SHARD, new Transform(Vec3.ZERO, lean, PIP, Quat.IDENTITY)).tint(STEEL).alpha(alpha));
        }
    }
}
