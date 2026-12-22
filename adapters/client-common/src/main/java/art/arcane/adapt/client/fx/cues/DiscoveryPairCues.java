package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation abilities Discovery leads, drawn in Discovery's brass and the partner skill's own material. */
final class DiscoveryPairCues {
    static final int PLAN_FADE = 10;
    static final double PLAN_EDGE_TICKS = 6.0D;
    static final double PANIC_RISE_TICKS = 4.0D;
    static final int PANIC_FADE = 10;
    static final int DOOR_MAX_DEPTH = 8;
    private static final Id LINE = Shells.texture("line");
    static final int MAX_BEADS = 7;
    private static final Id ENDER_EYE = Id.minecraft("ender_eye");
    private static final Id ENDER_EYE_TEXTURE = Id.minecraft("textures/item/ender_eye.png");

    private DiscoveryPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("potion_pawn", 16, DiscoveryPairCues::potionPawn);
        cues.cue("ready_remedy", 14, DiscoveryPairCues::readyRemedy);
        cues.cue("tailored_brew", 16, DiscoveryPairCues::tailoredBrew);
        DiscoveryGolemancyCues.register(cues);
        cues.cue("tidal_brush", 12, DiscoveryPairCues::tidalBrush);
        cues.timed("seeker_hang", 80, DiscoveryPairCues::seekerHang);
        cues.cue("blood_ledger", 12, DiscoveryPairCues::bloodLedger);
        cues.cue("handhold", 12, DiscoveryPairCues::handhold);
        cues.cue("uncharted_ground", 14, DiscoveryPairCues::unchartedGround);
        cues.cue("clean_getaway", 14, DiscoveryPairCues::cleanGetaway);
        cues.timed("borrowed_plans", 40, DiscoveryPairCues::borrowedPlans);
        cues.timed("panic_room", 100, DiscoveryPairCues::panicRoom);
        cues.timed("false_door", 320, DiscoveryPairCues::falseDoor);
        cues.cue("pack_cleave", 10, DiscoveryAxesCues::packCleave);
        cues.cue("read_the_grain", 12, DiscoveryAxesCues::readTheGrain);
        cues.timed("seeking_throw", 20, DiscoveryAxesCues::seekingThrow);
        cues.cue("known_habits", 12, DiscoveryBlockingCues::knownHabits);
        cues.cue("lesson_learned", 14, DiscoveryBlockingCues::lessonLearned);
        cues.timed("remembered_stores", 20, DiscoveryCraftingCues::rememberedStores);
        cues.cue("pattern_book", 12, DiscoveryCraftingCues::patternBook);
        cues.cue("trim_lore", 8, DiscoveryCraftingCues::trimLore);
        cues.cue("far_travelled", 22, DiscoveryEnchantingCues::farTravelled);
        cues.cue("studied_runes", 10, DiscoveryEnchantingCues::studiedRunes);
        cues.cue("first_sight_mark", 24, DiscoveryChronosCues::firstSightMark);
        cues.cue("seen_it_coming", 12, DiscoveryChronosCues::seenItComing);
        cues.cue("spent_years", 14, DiscoveryChronosCues::spentYears);
        DiscoveryExcavationCues.register(cues);
        DiscoveryHunterCues.register(cues);
    }

    /**
     * Potion Pawn: the emptied glass bottle tips out beside the hand as its last drops, in the potion's colour, fall and
     * pool for a moment at the feet.
     */
    static void potionPawn(CueKit k) {
        int tint = k.color("tint", Rgb.of(0xF82423)).packed();
        Vec3 hand = DiscoveryArt.held(k);
        double tip = Math.toRadians(100.0D) * Shells.ease((k.age() + 1.0D) / 7.0D);
        Vec3 axis = Vec3.UP.multiply(Math.cos(tip)).add(k.handSide(true).multiply(Math.sin(tip))).normalize();
        double glass = 0.5D * (1.0D - DiscoveryArt.span(k.age(), 8.0D, 12.0D));
        if (glass > 0.01D) {
            k.mesh(0, WorldMeshes.lathe(MeshArt.BAND, hand, new double[]{0.03D, 0.03D, 0.05D, 0.05D, 0.0D},
                    new double[]{0.14D, 0.1D, 0.07D, 0.0D, 0.0D}).axis(axis).segments(10)
                    .tint(SkillMaterial.BREWING_GLASS.packed()).alpha(glass));
            double fill = 1.0D - Shells.ease((k.age() + 1.0D) / 7.0D);
            if (fill > 0.02D) {
                k.mesh(1, WorldMeshes.lathe(MeshArt.BAND, hand, new double[]{0.044D, 0.044D, 0.0D},
                        new double[]{0.065D * fill, 0.005D, 0.005D}).axis(axis).segments(10).tint(tint).alpha(0.7D));
            }
        }
        Vec3 neck = hand.add(axis.multiply(0.14D));
        double floor = k.ground().y();
        double firstLanding = Double.MAX_VALUE;
        for (int drop = 0; drop < 3; drop++) {
            int start = 3 + drop * 2;
            double since = k.age() - start;
            double landing = Math.sqrt(2.0D * Math.max(0.0D, neck.y() - floor) / DiscoveryArt.GRAVITY);
            firstLanding = Math.min(firstLanding, start + landing);
            if (since < 0.0D || since > landing) {
                continue;
            }
            Vec3 at = DiscoveryArt.fall(neck, Vec3.ZERO, since, floor);
            DiscoveryArt.bead(k, 2 + drop, at, 0.03D, tint, 0.85D);
        }
        if (k.age() >= firstLanding) {
            double radius = 0.25D * Math.min(1.0D, (k.age() - firstLanding + 1.0D) / 2.0D) * (1.0D - DiscoveryArt.span(k.age(), 11.0D, 16.0D));
            DiscoveryArt.pool(k, 5, new Vec3(k.anchor().x(), floor + 0.01D, k.anchor().z()).add(k.handSide(true).multiply(0.3D)), radius, tint, 0.7D);
        }
        if (k.flag("splash")) {
            double reach = k.number("radius", 4.0D) * Shells.ease((k.age() + 1.0D - 4.0D) / 6.0D);
            double fade = 1.0D - DiscoveryArt.span(k.age(), 10.0D, 16.0D);
            if (reach > 0.3D && fade > 0.01D) {
                Vec3 flat = new Vec3(k.anchor().x(), k.ground().y() + 0.02D, k.anchor().z());
                k.mesh(6, WorldMeshes.disc(MeshArt.BAND, flat, Math.max(0.05D, reach - 0.15D), reach).segments(32)
                        .tint(tint).alpha(0.55D * fade));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.drink", 0.5D, 1.2D);
        }
    }

    /**
     * Ready Remedy: the potion you carry travels from the hip to the mouth as a string of beads in its colour, the
     * bottle tilting at the hip, and a brass glint closes the read at the lips. Longer strings answer harder hazards.
     */
    static void readyRemedy(CueKit k) {
        int tint = k.color("tint", Rgb.of(0xCD5CAB)).packed();
        Vec3 hip = k.anchor().add(k.handSide(true).multiply(0.3D)).add(0.0D, 0.9D, 0.0D);
        Vec3 mouth = k.anchor().add(0.0D, 1.5D, 0.0D).add(DiscoveryArt.facing(k).multiply(0.15D));
        double near = k.firstPersonActor() ? k.nearCamera(mouth) : 1.0D;
        Vec3 side = CueKit.side(DiscoveryArt.facing(k));
        int beads = Math.min(MAX_BEADS, 3 + Math.max(0, k.integer("hazard", 0)));
        for (int bead = 0; bead < beads; bead++) {
            double travel = (k.age() - bead) / 8.0D;
            if (travel <= 0.0D || travel > 1.0D) {
                continue;
            }
            double eased = Shells.ease(travel);
            Vec3 at = hip.add(mouth.subtract(hip).multiply(eased))
                    .add(side.multiply(Math.sin(travel * Math.PI * 2.0D + bead) * 0.12D * (1.0D - travel)));
            DiscoveryArt.bead(k, bead, at, 0.035D, tint, 0.85D * near);
        }
        double glass = 0.5D * (1.0D - DiscoveryArt.span(k.age(), 6.0D, 10.0D)) * near;
        if (glass > 0.01D) {
            Vec3 axis = Vec3.UP.add(mouth.subtract(hip).normalize().multiply(Shells.ease((k.age() + 1.0D) / 6.0D))).normalize();
            k.mesh(MAX_BEADS, WorldMeshes.lathe(MeshArt.BAND, hip, new double[]{0.03D, 0.03D, 0.05D, 0.05D, 0.0D},
                    new double[]{0.14D, 0.1D, 0.07D, 0.0D, 0.0D}).axis(axis).segments(10)
                    .tint(SkillMaterial.BREWING_GLASS.packed()).alpha(glass));
        }
        DiscoveryArt.star(k, MAX_BEADS + 1, mouth, 0.07D, DiscoveryArt.envelope(k.age(), 7, 1, 13, 4) * near);
        if (k.at(0)) {
            k.sound("minecraft:entity.witch.drink", 0.7D, 1.6D);
        }
    }

    /**
     * Tailored Brew: a chalk ring opens round the impact with a brass glint at its heart, and every studied creature
     * the brew reached sheds a few motes of the effect's tint, darker than the splash itself.
     */
    static void tailoredBrew(CueKit k) {
        int tint = k.color("tint", Rgb.of(0x6B3F8C)).packed();
        double radius = k.number("radius", 0.0D);
        if (radius > 0.0D) {
            double reach = radius * Shells.ease((k.age() + 1.0D) / 4.0D);
            double fade = 1.0D - DiscoveryArt.span(k.age(), 8.0D, 16.0D);
            Vec3 floor = new Vec3(k.anchor().x(), k.ground().y() + 0.02D, k.anchor().z());
            if (fade > 0.01D) {
                k.mesh(0, WorldMeshes.disc(MeshArt.BAND, floor, Math.max(0.05D, reach - 0.12D), reach).segments(32)
                        .tint(SkillMaterial.BREWING_VAPOUR.packed()).alpha(0.7D * fade));
            }
            DiscoveryArt.star(k, 1, floor.add(0.0D, 0.15D, 0.0D), 0.08D, DiscoveryArt.envelope(k.age(), 0, 1, 8, 4));
            if (k.at(0)) {
                k.sound("minecraft:item.brush.brushing.sand", 0.4D, 1.4D);
            }
            return;
        }
        for (int mote = 0; mote < 3; mote++) {
            double rise = (k.age() + 1.0D) / 16.0D;
            double angle = mote * 2.1D + k.age() * 0.15D;
            Vec3 at = k.anchor().add(Math.cos(angle) * 0.25D, 0.5D + 0.8D * rise + 0.2D * mote, Math.sin(angle) * 0.25D);
            DiscoveryArt.bead(k, 2 + mote, at, 0.04D, tint, 0.8D * (1.0D - rise));
        }
    }

    /**
     * Borrowed Plans, for its owner alone: from one corner of the copied box three chalk-blue edges snap out one after
     * another, a brass glint marking the corner; the four cues of a copy together trace all twelve edges, hold, and fade.
     */
    static void borrowedPlans(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 corner = k.anchor();
        Vec3[] ends = {k.vector("x", corner), k.vector("y", corner), k.vector("z", corner)};
        double fade = Math.min(1.0D, (k.lifetime() - k.age()) / (double) PLAN_FADE);
        for (int edge = 0; edge < ends.length; edge++) {
            double grow = Shells.ease((k.age() + 1.0D - edge * PLAN_EDGE_TICKS) / PLAN_EDGE_TICKS);
            if (grow > 0.0D) {
                Vec3 tip = corner.add(ends[edge].subtract(corner).multiply(Math.min(1.0D, grow)));
                chalkEdge(k, edge, corner, tip, 0.7D * Math.max(0.0D, fade));
            }
        }
        DiscoveryArt.star(k, 3, corner, 0.08D, DiscoveryArt.envelope(k.age(), 0, 1, 8, 4));
        if (k.at(0) && k.flag("lead")) {
            k.sound("minecraft:ui.cartography_table.take_result", 0.5D, 1.0D);
        }
    }

    /** A thin chalk-blue card from {@code from} to {@code to}. */
    static void chalkEdge(CueKit k, int slot, Vec3 from, Vec3 to, double alpha) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 1.0E-3D || alpha <= 0.01D) {
            return;
        }
        Vec3 axis = span.multiply(1.0D / length);
        Vec3 across = Math.abs(axis.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        Vec3 middle = from.add(span.multiply(0.5D));
        k.mesh(slot, WorldMeshes.card(LINE, middle, new double[]{0.04D, 0.04D}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(axis).across(across).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(alpha));
    }

    /**
     * Panic Room. Closing: a brass lens ring opens at the feet and chalk-blue lines run up the four outer corners of the
     * shell as the glass climbs, then hold faintly while it stands. Cracking: chalk-blue glass shards fall from the
     * walls and settle.
     */
    static void panicRoom(CueKit k) {
        Vec3 base = k.anchor();
        if (k.flag("crack")) {
            for (int shard = 0; shard < 8; shard++) {
                double angle = shard * Math.PI / 4.0D;
                Vec3 from = base.add(0.5D + Math.cos(angle) * 1.4D, 1.0D + (shard % 3) * 0.6D, 0.5D + Math.sin(angle) * 1.4D);
                Vec3 push = new Vec3(Math.cos(angle) * 0.04D, 0.02D, Math.sin(angle) * 0.04D);
                Vec3 at = DiscoveryArt.fall(from, push, k.age(), base.y());
                DiscoveryArt.piece(k, shard, at, FxPiece.SHARD, 0.12D, k.age() * 0.5D + shard, SkillMaterial.ARCHITECT_CHALK.packed(),
                        0.8D * (1.0D - DiscoveryArt.span(k.age(), 4.0D, 10.0D)));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.glass.break", 0.4D, 1.0D);
            }
            return;
        }
        Vec3 feet = base.add(0.5D, 0.02D, 0.5D);
        double ring = DiscoveryArt.envelope(k.age(), 0, 2, 10, 5);
        if (ring > 0.01D) {
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, feet, 0.45D, 0.55D).segments(24).tint(DiscoveryArt.BRASS).alpha(0.7D * ring));
        }
        double rise = Math.min(1.0D, (k.age() + 1.0D) / PANIC_RISE_TICKS);
        double hold = k.age() < PANIC_RISE_TICKS ? 0.8D : 0.3D;
        double fade = Math.min(1.0D, (k.lifetime() - k.age()) / (double) PANIC_FADE);
        double[][] corners = {{-1.0D, -1.0D}, {2.0D, -1.0D}, {2.0D, 2.0D}, {-1.0D, 2.0D}};
        for (int corner = 0; corner < corners.length; corner++) {
            Vec3 bottom = base.add(corners[corner][0], -1.0D, corners[corner][1]);
            chalkEdge(k, 1 + corner, bottom, bottom.add(0.0D, 4.0D * rise, 0.0D), hold * Math.max(0.0D, fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.glass.place", 0.8D, 1.0D);
        }
    }

    /**
     * False Door. Opening: a brass glint where the eraser struck, then the wall sinks away from the face one ring a tick
     * as mortar slabs that slide in and fade, and a chalk-blue frame holds round the doorway while it is open. Closing:
     * the slabs slide back out flush and the stone sets once.
     */
    static void falseDoor(CueKit k) {
        Vec3 along = CueKit.flat(k.vector("direction", new Vec3(0.0D, 0.0D, 1.0D)));
        if (along.lengthSquared() < 1.0E-6D) {
            return;
        }
        along = along.normalize();
        Vec3 across = CueKit.side(along).multiply(-1.0D);
        int width = Math.max(1, k.integer("width", 1));
        int height = Math.max(1, k.integer("height", 2));
        int depth = Math.max(1, Math.min(DOOR_MAX_DEPTH, k.integer("depth", 1)));
        Vec3 face = k.anchor().subtract(across.multiply(0.5D)).add(across.multiply(width * 0.5D));
        int mortar = SkillMaterial.ARCHITECT_MORTAR.packed();
        boolean closing = k.flag("closing");
        CueKit.Brush crumbs = k.block(k.id("block", Id.minecraft("stone_bricks")));
        Vec3 middle = face.add(0.0D, height * 0.5D, 0.0D);
        for (int ring = 0; ring < depth; ring++) {
            double t = closing ? 1.0D - Shells.ease((k.age() + 1.0D) / 5.0D) : Shells.ease((k.age() + 1.0D - ring) / 4.0D);
            if (t < 0.0D || (!closing && k.age() < ring)) {
                continue;
            }
            double alpha = closing ? 0.7D * (1.0D - DiscoveryArt.span(k.age(), 5.0D, 8.0D)) : 0.7D * (1.0D - t);
            if (alpha <= 0.01D) {
                continue;
            }
            Vec3 center = face.add(along.multiply(ring + 0.5D + 0.6D * t)).add(0.0D, height * 0.5D, 0.0D);
            Vec3 size = new Vec3(Math.abs(across.x()) * width + Math.abs(along.x()) * 0.9D, height * 0.98D,
                    Math.abs(across.z()) * width + Math.abs(along.z()) * 0.9D);
            k.mesh(ring, WorldMeshes.box(center, new Transform(Vec3.ZERO, Quat.IDENTITY, size, Quat.IDENTITY)).tint(mortar).alpha(alpha));
        }
        if (closing) {
            if (k.at(5)) {
                k.scatter(crumbs, middle, 4, 0.3D, 0.02D);
                k.sound("minecraft:block.stone.place", 0.8D, 1.0D);
            }
            return;
        }
        double frame = 0.6D * Math.max(0.0D, Math.min(1.0D, (k.lifetime() - k.age()) / (double) PANIC_FADE))
                * Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        Vec3 left = face.subtract(across.multiply(width * 0.5D)).add(along.multiply(-0.02D));
        Vec3 right = face.add(across.multiply(width * 0.5D)).add(along.multiply(-0.02D));
        chalkEdge(k, DOOR_MAX_DEPTH, left, left.add(0.0D, height, 0.0D), frame);
        chalkEdge(k, DOOR_MAX_DEPTH + 1, right, right.add(0.0D, height, 0.0D), frame);
        chalkEdge(k, DOOR_MAX_DEPTH + 2, left.add(0.0D, height, 0.0D), right.add(0.0D, height, 0.0D), frame);
        DiscoveryArt.faceStar(k, DOOR_MAX_DEPTH + 3, middle.add(along.multiply(-0.03D)),
                along.multiply(-1.0D), 0.08D, DiscoveryArt.envelope(k.age(), 0, 1, 6, 3));
        if (k.at(0)) {
            k.scatter(crumbs, middle, 4, 0.3D, 0.02D);
            k.sound("minecraft:block.stone.break", 0.7D, 0.6D);
        }
    }

    /**
     * Tidal Brush: foam beads run off the brushed face and drip from its lower edge into a little foam on the ground, a
     * few bubbles pop and one brass glint marks the find.
     */
    static void tidalBrush(CueKit k) {
        Vec3 face = DiscoveryArt.face(k);
        Vec3 point = k.anchor().add(face.multiply(0.51D));
        DiscoveryArt.faceStar(k, 0, point.add(face.multiply(0.01D)), face, 0.06D, DiscoveryArt.envelope(k.age(), 0, 1, 4, 2));
        boolean top = face.y() > 0.5D;
        Vec3 out = top ? CueKit.flat(k.vector("toward", new Vec3(0.0D, 0.0D, 1.0D))) : CueKit.flat(face);
        out = out.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : out.normalize();
        Vec3 across = CueKit.side(out);
        Vec3 edge = k.anchor().add(out.multiply(0.52D));
        Vec3 dripFloor = k.groundAt(edge.add(out.multiply(0.06D)).add(0.0D, -0.5D, 0.0D));
        double floor = dripFloor == null ? k.anchor().y() - 0.5D : dripFloor.y();
        int foam = SkillMaterial.SEABORNE_FOAM.packed();
        for (int bead = 0; bead < 4; bead++) {
            double lane = (bead - 1.5D) * 0.12D;
            double t = (k.age() - bead * 0.5D) / 10.0D;
            if (t < 0.0D || t > 1.0D) {
                continue;
            }
            Vec3 at;
            if (top && t < 0.35D) {
                double run = t / 0.35D;
                at = k.anchor().add(out.multiply(0.52D * run)).add(across.multiply(lane)).add(0.0D, 0.53D, 0.0D);
            } else if (t < 0.7D) {
                double slide = top ? (t - 0.35D) / 0.35D : t / 0.7D;
                double from = top ? 0.5D : 0.3D;
                at = edge.add(across.multiply(lane)).add(0.0D, from - (from + 0.5D) * slide, 0.0D);
            } else {
                double drip = (t - 0.7D) / 0.3D;
                Vec3 lip = edge.add(out.multiply(0.03D)).add(across.multiply(lane)).add(0.0D, -0.5D, 0.0D);
                at = lip.add(0.0D, (floor - lip.y()) * drip * drip, 0.0D);
            }
            DiscoveryArt.bead(k, 1 + bead, at, 0.03D, foam, 0.8D);
        }
        if (k.age() >= 7) {
            double alpha = 0.7D * (1.0D - DiscoveryArt.span(k.age(), 9.0D, 12.0D));
            DiscoveryArt.pool(k, 5, new Vec3(edge.x(), floor + 0.01D, edge.z()).add(out.multiply(0.06D)), 0.2D, foam, alpha);
        }
        if (k.at(2) || k.at(4) || k.at(6)) {
            k.point(k.brush("adapt:bubble_stream", "minecraft:bubble_pop"), point.add(across.multiply(k.gauss(0.1D))),
                    face.multiply(0.02D));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.splash", 0.3D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.3D, 1.0D);
        }
    }

    /** Seeker's Eye: the thrown ender eye hangs bobbing at the end of its flight with portal specks, then breaks. */
    static void seekerHang(CueKit k) {
        Vec3 at = k.anchor().add(0.0D, 0.1D * Math.sin(k.age() * 0.25D), 0.0D);
        int last = k.lifetime() - 1;
        if (k.age() < last) {
            k.mesh(0, WorldMeshes.sprite(ENDER_EYE_TEXTURE, at, 0.3D, 0.3D).alpha(1.0D));
        }
        if (k.every(4) && k.age() < last) {
            CueKit.Brush speck = k.brush("minecraft:portal");
            k.point(speck, at.add(k.gauss(0.2D), k.gauss(0.2D), k.gauss(0.2D)), Vec3.ZERO);
            k.point(speck, at.add(k.gauss(0.2D), k.gauss(0.2D), k.gauss(0.2D)), Vec3.ZERO);
        }
        if (k.age() == last) {
            CueKit.Brush crack = k.item(k.id("item", ENDER_EYE));
            for (int piece = 0; piece < 6; piece++) {
                k.point(crack, at, new Vec3(k.gauss(0.05D), 0.05D + Math.abs(k.gauss(0.03D)), k.gauss(0.05D)));
            }
            k.sound("minecraft:entity.ender_eye.death", 0.7D, 1.0D);
        }
    }

    /**
     * Blood Ledger: when banked blood pays the save, a few drops of dark blood leave the body and pool at the feet; when
     * bones pay too, a bone chip cracks off at the off-hand side and falls.
     */
    static void bloodLedger(CueKit k) {
        double blood = k.number("blood", 0.0D);
        int bones = k.integer("bones", 0);
        boolean actor = k.firstPersonActor();
        double floor = k.ground().y();
        int red = SkillMaterial.TRAGOUL_BLOOD.packed();
        if (blood > 0.0D) {
            int drops = Math.min(5, 2 + (int) Math.ceil(blood / 4.0D));
            Vec3 chest = actor && k.handView(true) != null ? k.handView(true)
                    : k.anchor().add(0.0D, 1.1D, 0.0D).add(k.handSide(true).multiply(0.25D));
            Vec3 push = k.handSide(true).multiply(0.05D);
            double landing = landing(chest.y() - floor);
            for (int drop = 0; drop < drops; drop++) {
                double since = k.age() - drop;
                if (since < 0.0D || since > landing) {
                    continue;
                }
                Vec3 at = DiscoveryArt.fall(chest, push, since, floor);
                DiscoveryArt.bead(k, drop, at, 0.03D, red, 0.9D * (actor ? k.nearCamera(at) : 1.0D));
            }
            if (k.age() >= landing) {
                double grow = Math.min(1.0D, (k.age() - landing + 1.0D) / 4.0D);
                Vec3 under = new Vec3(k.anchor().x(), floor + 0.01D, k.anchor().z()).add(push.multiply(landing));
                DiscoveryArt.pool(k, 5, under, 0.15D + 0.15D * grow, red, 0.8D * (1.0D - DiscoveryArt.span(k.age(), 8.0D, 12.0D)));
            }
            if (k.age() == (int) Math.ceil(landing)) {
                k.sound("minecraft:block.pointed_dripstone.drip_lava", 0.6D, 0.8D);
            }
        }
        if (bones > 0) {
            Vec3 bone = k.anchor().add(0.0D, 1.0D, 0.0D).add(k.handSide(false).multiply(0.35D));
            int ivory = SkillMaterial.TRAGOUL_IVORY.packed();
            double shown = actor ? k.nearCamera(bone) : 1.0D;
            if (k.age() < 2) {
                DiscoveryArt.piece(k, 6, bone, FxPiece.SHARD, 0.12D, 0.4D, ivory, shown);
            } else {
                double alpha = shown * (1.0D - DiscoveryArt.span(k.age(), 8.0D, 12.0D));
                for (int chip = 0; chip < 2; chip++) {
                    Vec3 kick = k.handSide(false).multiply(0.03D).add(0.0D, 0.0D, chip == 0 ? 0.02D : -0.02D);
                    Vec3 at = DiscoveryArt.fall(bone, kick, k.age() - 2.0D, floor);
                    DiscoveryArt.piece(k, 6 + chip, at, FxPiece.SHARD, 0.07D, k.age() * 0.7D + chip, ivory, alpha);
                }
            }
            if (k.at(2)) {
                k.sound("minecraft:block.bone_block.break", 0.6D, 0.9D);
            }
        }
    }

    /**
     * Handhold: where the hands catch the ledge edge a brass glint flashes on the edge, a leather scuff is left on the top
     * face, and chips of the gripped block fall away down the wall with its own step sound and a leather creak.
     */
    static void handhold(CueKit k) {
        Vec3 edge = k.anchor();
        Id block = k.id("block", AgilityArt.STONE);
        Vec3 face = AgilityArt.flatUnit(k.vector("face", new Vec3(0.0D, 0.0D, 1.0D)), new Vec3(0.0D, 0.0D, 1.0D));
        double near = k.nearCamera(edge);
        DiscoveryArt.faceStar(k, 0, edge.add(face.multiply(0.02D)), face, 0.08D, near * DiscoveryArt.envelope(k.age(), 0, 1, 6, 3));
        Vec3 grip = edge.subtract(face.multiply(0.15D)).add(0.0D, 0.02D, 0.0D);
        AgilityArt.scuff(k, 1, grip, CueKit.side(face), 0.5D, 0.12D, 0.8D * near * AgilityArt.fade(k.age(), 4, 11));
        if (k.at(0)) {
            for (int chip = 0; chip < 3; chip++) {
                Vec3 from = edge.add(CueKit.side(face).multiply((chip - 1) * 0.2D)).add(0.0D, -0.05D, 0.0D);
                AgilityArt.faceChip(k, block, from, face, 0.03D + chip * 0.01D, 10);
            }
            k.scatter(k.block(block), edge, 4, 0.1D, 0.02D);
            k.sound(k.id("step", Id.minecraft("block.stone.step")), edge, 0.6D, 0.9D);
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 0.7D);
        }
    }

    /**
     * Uncharted Ground: a low ring of pale air rolls out over the ground at the feet while a small ring of brass sparks
     * lifts and fades inside it; higher levels roll the ring wider.
     */
    static void unchartedGround(CueKit k) {
        Vec3 floor = k.ground().add(0.0D, 0.02D, 0.0D);
        double reach = 0.7D + 0.1D * Math.max(1, k.integer("level", 1));
        double grow = Shells.ease((k.age() + 1.0D) / 10.0D);
        double fade = AgilityArt.fade(k.age(), 6, 14);
        double radius = 0.25D + reach * grow;
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, floor, radius * 0.82D, radius).segments(24).tint(AgilityArt.AIR)
                .alpha(0.55D * fade * k.nearCamera(floor)));
        for (int spark = 0; spark < 6; spark++) {
            double angle = spark * Math.PI / 3.0D + k.age() * 0.08D;
            Vec3 at = floor.add(Math.cos(angle) * reach * 0.55D, 0.1D + 0.3D * grow, Math.sin(angle) * reach * 0.55D);
            DiscoveryArt.star(k, 1 + spark, at, 0.05D, k.nearCamera(at) * DiscoveryArt.envelope(k.age(), 0, 2, 14, 5));
        }
        if (k.at(0)) {
            k.ring(k.brush("minecraft:cloud"), floor.add(0.0D, 0.08D, 0.0D), 0.5D, 8, 0.04D, 0.0D);
            k.sound("minecraft:entity.breeze.wind_burst", 0.3D, 1.1D);
        }
    }

    /**
     * Clean Getaway: on the save a pale air streak tears off behind the body with a puff of cloud at the heels; when the
     * escape pays the levels back, brass sparks lift from the hand for the player alone.
     */
    static void cleanGetaway(CueKit k) {
        int levels = k.integer("levels", 0);
        if (levels > 0) {
            if (!k.followsSelf()) {
                return;
            }
            Vec3 hand = DiscoveryArt.held(k);
            int sparks = Math.min(5, 2 + levels / 3);
            for (int spark = 0; spark < sparks; spark++) {
                double since = k.age() - spark;
                if (since < 0.0D) {
                    continue;
                }
                double angle = spark * 2.4D;
                Vec3 at = hand.add(Math.cos(angle) * 0.12D, 0.04D * since, Math.sin(angle) * 0.12D);
                DiscoveryArt.star(k, spark, at, 0.04D, DiscoveryArt.envelope(k.age(), spark, 2, 14, 5));
            }
            if (k.at(0)) {
                k.sound("minecraft:entity.experience_orb.pickup", 0.6D, 1.0D);
            }
            return;
        }
        Vec3 back = AgilityArt.flatUnit(k.motion().multiply(-1.0D), DiscoveryArt.facing(k).multiply(-1.0D));
        Vec3 body = k.anchor().add(0.0D, 1.0D, 0.0D).add(back.multiply(0.5D + 0.06D * k.age()));
        double alpha = 0.7D * AgilityArt.fade(k.age(), 3, 12) * (k.firstPersonActor() ? k.nearCamera(body) : 1.0D);
        if (alpha > 0.01D) {
            double length = 1.4D * Shells.ease((k.age() + 1.0D) / 4.0D);
            k.mesh(0, AgilityArt.card(AgilityArt.STREAK, body, back, Vec3.UP, length, 0.08D).tint(AgilityArt.AIR).alpha(alpha));
        }
        if (k.at(0)) {
            Vec3 heels = k.anchor().add(back.multiply(0.3D)).add(0.0D, 0.1D, 0.0D);
            k.point(k.brush("minecraft:cloud"), heels, back.multiply(0.05D));
            k.point(k.brush("minecraft:cloud"), heels.add(0.0D, 0.2D, 0.0D), back.multiply(0.04D));
            k.sound("minecraft:entity.breeze.jump", 0.8D, 1.0D);
        }
    }

    /** Ticks a drop takes to fall {@code height} blocks. */
    static double landing(double height) {
        return Math.sqrt(2.0D * Math.max(0.0D, height) / DiscoveryArt.GRAVITY);
    }
}
