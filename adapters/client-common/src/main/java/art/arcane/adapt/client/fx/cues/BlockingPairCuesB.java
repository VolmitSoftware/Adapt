package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's mutation pair cues, second part: the shield working with Brewing's potions. */
final class BlockingPairCuesB {
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final double RIM_INNER = 0.34D;
    private static final double RIM_OUTER = 0.46D;
    private static final int POUR_COLORS = 4;
    private static final int BRAMBLE_CANES = 14;
    private static final int WEB_SPOKES = 8;
    private static final double WEB_RADIUS = 0.8D;

    private BlockingPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.timed("guarded_sip", 32, BlockingPairCuesB::guardedSip);
        cues.cue("tincture_bash", 14, BlockingPairCuesB::tinctureBash);
        cues.cue("antidote_rim", 12, BlockingPairCuesB::antidoteRim);
        cues.cue("antidote_pour", 14, BlockingPairCuesB::antidotePour);
        cues.timed("stopped_clock", 50, BlockingPairCuesB::stoppedClock);
        cues.cue("clock_restart", 14, BlockingPairCuesB::clockRestart);
        cues.cue("hindsight", 16, BlockingPairCuesB::hindsight);
        cues.timed("hindsight_mend", 20, BlockingPairCuesB::hindsightMend);
        cues.cue("bramble_bash", 16, BlockingPairCuesB::brambleBash);
        cues.cue("spiders_parlour", 18, BlockingPairCuesB::spidersParlour);
        cues.cue("displacer_bash", 12, BlockingPairCuesB::displacerBash);
        cues.cue("interdiction", 10, BlockingPairCuesB::interdiction);
    }

    /**
     * Guarded Sip, on the drinking player for the length of the sped-up drink: a swirl of the potion's colour turns in
     * the off-hand shield's rim with three beads riding it. A caught thrown potion instead throws three beads into the
     * rim, which swirls once.
     */
    static void guardedSip(CueKit k) {
        int tint = k.color("potion", SkillMaterial.BREWING_GLASS).packed();
        Vec3 facing = BlockingCues.unitLevel(k.look(), NORTH);
        Vec3 rim = k.shieldPoint(false);
        double near = k.firstPersonFade(rim);
        if (k.flag("caught")) {
            if (k.at(0)) {
                k.sound("minecraft:item.bottle.fill", 0.7D, 1.1D);
            }
            double travel = Math.min(1.0D, (k.age() + 1.0D) / 5.0D);
            for (int i = 0; i < 3 && travel < 1.0D; i++) {
                Vec3 from = rim.add(facing.multiply(0.9D)).add(CueKit.side(facing).multiply((i - 1) * 0.3D)).add(0.0D, 0.2D, 0.0D);
                Vec3 at = from.add(rim.subtract(from).multiply(travel));
                k.mesh(i, WorldMeshes.sphere(MeshArt.BAND, at, 0.05D, 6, 0.0D, 1.0D).segments(8).tint(tint).alpha(0.8D * near));
            }
            GearMeshes.face(k, 3, GearMeshes.SWIRL, tint, rim, facing, RIM_INNER, RIM_OUTER, k.age() * 0.4D,
                    0.7D * near * k.envelope(2, 4));
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.drink", 0.6D, 1.5D);
        }
        double strength = k.envelope(3, 5) * near;
        GearMeshes.face(k, 0, GearMeshes.SWIRL, tint, rim, facing, RIM_INNER, RIM_OUTER, k.age() * 0.5D, 0.55D * strength);
        Vec3 side = CueKit.side(facing);
        for (int i = 0; i < 3; i++) {
            double angle = k.age() * 0.6D + i * (Math.PI * 2.0D / 3.0D);
            Vec3 bead = rim.add(side.multiply(Math.cos(angle) * RIM_OUTER)).add(0.0D, Math.sin(angle) * RIM_OUTER, 0.0D);
            k.mesh(1 + i, WorldMeshes.sphere(MeshArt.BAND, bead, 0.04D, 6, 0.0D, 1.0D).segments(8).tint(tint)
                    .alpha(0.8D * strength));
        }
    }

    /**
     * Tincture Bash, at the bashed creature's feet: blue glass chips off the shield side at the contact point, beads of
     * the potion burst out and splat on the ground, and a stain of its colour spreads to the cloud's radius.
     */
    static void tinctureBash(CueKit k) {
        int tint = k.color("potion", SkillMaterial.BREWING_GLASS).packed();
        Vec3 dir = BlockingCues.unitLevel(k.vector("direction", null), NORTH);
        double radius = Math.max(0.5D, k.number("radius", 3.0D));
        Vec3 hit = k.at(0.0D, 1.0D, 0.0D).subtract(dir.multiply(0.4D));
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.9D, 1.0D);
            k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F), hit, 4, 0.15D, 0.04D);
        }
        double floor = BrewDrops.floorY(k, hit);
        Vec3 side = CueKit.side(dir);
        for (int i = 0; i < 6; i++) {
            double angle = i * Math.PI / 3.0D + 0.3D;
            Vec3 out = side.multiply(Math.cos(angle) * 0.14D).add(dir.multiply(Math.sin(angle) * 0.14D));
            BrewDrops.fling(k, i, tint, hit, out.add(0.0D, 0.08D + 0.03D * (i % 2), 0.0D), 0.05D, 0.18D, 0, floor, 6, 0.85D);
        }
        Vec3 ground = k.ground();
        double spread = Math.min(1.0D, (k.age() + 1.0D) / 8.0D);
        k.mesh(6, WorldMeshes.disc(GearMeshes.SPLAT, ground.add(0.0D, 0.02D, 0.0D), 0.0D, radius * spread).segments(32)
                .turn(GearMeshes.lay(ground)).tint(tint).alpha(0.4D * k.envelope(2, 6)));
    }

    /**
     * Antidote Rim's catch, on the blocking player: a swirl of the caught effect's colour closes into the shield rim,
     * and a slate arc around the rim shows how full it is.
     */
    static void antidoteRim(CueKit k) {
        int tint = k.color("potion", SkillMaterial.BREWING_GLASS).packed();
        int capacity = Math.max(1, k.integer("capacity", 1));
        int held = Math.max(0, Math.min(capacity, k.integer("held", 1)));
        Vec3 facing = BlockingCues.unitLevel(k.look(), NORTH);
        Vec3 rim = k.shieldPoint(false);
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.fill", 0.7D, 1.0D);
        }
        double strength = k.envelope(2, 6) * k.firstPersonFade(rim);
        double settle = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        GearMeshes.face(k, 0, GearMeshes.SWIRL, tint, rim, facing, RIM_INNER, RIM_OUTER + 0.25D * (1.0D - settle),
                k.age() * 0.5D, 0.6D * strength);
        double full = Math.PI * 2.0D * held / capacity;
        k.mesh(1, WorldMeshes.arc(MeshArt.BAND, rim.add(facing.multiply(0.01D)), RIM_OUTER, RIM_OUTER + 0.04D, 0.0D, full)
                .axis(facing).segments(16).tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.7D * strength));
    }

    /**
     * Antidote Rim's pour, on the target: every held colour bursts off its chest as beads that fall and splat, with one
     * glass break.
     */
    static void antidotePour(CueKit k) {
        int count = Math.max(1, Math.min(POUR_COLORS, k.integer("count", 1)));
        Rgb[] colors = {k.color("c1", SkillMaterial.BREWING_GLASS), k.color("c2", SkillMaterial.BREWING_GLASS),
                k.color("c3", SkillMaterial.BREWING_GLASS), k.color("c4", SkillMaterial.BREWING_GLASS)};
        Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.splash_potion.break", 0.9D, 1.0D);
        }
        double floor = BrewDrops.floorY(k, chest);
        for (int i = 0; i < count * 2; i++) {
            double angle = i * Math.PI * 2.0D / (count * 2) + 0.4D;
            Vec3 out = new Vec3(Math.cos(angle) * 0.12D, 0.1D + 0.03D * (i % 2), Math.sin(angle) * 0.12D);
            BrewDrops.fling(k, i, colors[i % count].packed(), chest, out, 0.05D, 0.2D, i % 2, floor, 6, 0.85D);
        }
    }

    /**
     * Stopped Clock, on the stopped creature for as long as it is held: a brass dial lies still at its feet, a pale veil
     * hangs over its body and two clock hands tick round above its head, a step every few ticks, under a steady click.
     */
    static void stoppedClock(CueKit k) {
        double width = Math.max(0.4D, k.number("width", 0.6D));
        double height = Math.max(0.6D, k.number("height", 1.8D));
        boolean slowed = k.flag("slowed");
        double strength = k.envelope(3, 5);
        if (k.at(0)) {
            k.sound("minecraft:block.bell.use", 0.5D, 1.9D);
        }
        ChronosArt.clock(k, slowed ? 10 : 5, 0.5D);
        ChronosArt.heldDial(k, 0, k.ground(), width * 0.9D + 0.5D, 0.8D * strength);
        if (!slowed) {
            k.mesh(1, WorldMeshes.sphere(MeshArt.BAND, k.at(0.0D, height * 0.5D, 0.0D), Math.max(width, height * 0.5D) * 0.9D, 8, 0.0D, 1.0D)
                    .segments(12).tint(SkillMaterial.CHRONOS_SAND.packed()).alpha(0.16D * strength));
        }
        ChronosArt.hands(k, k.at(0.0D, height + 0.35D, 0.0D), 0.4D, 2, (k.age() / 4) * 30.0D);
    }

    /**
     * Stopped Clock's thaw, on the creature: one heavy anvil strike under a chime, a shell of sand swelling off its chest
     * and a burst of brass clock marks, more of them for every hit that was held.
     */
    static void clockRestart(CueKit k) {
        int hits = Math.max(0, Math.min(6, k.integer("hits", 0)));
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.8D, 1.3D);
            ChronosArt.chime(k, 0.5D, 1.6D);
            ChronosArt.sandPop(k, chest, 0.2D, 1.2D);
            k.scatter(k.brush("clock_tick").tint(SkillMaterial.CHRONOS_BRASS), chest, 6 + 2 * hits, 0.5D, 0.15D);
        }
    }

    /**
     * Hindsight on the attacker where it was struck: a brass afterimage stands there and, when it is put back, a trail
     * of afterimages runs to its old spot with a swirl of reverse portal at both ends. When it is pushed instead, one
     * brass streak shows the way.
     */
    static void hindsight(CueKit k) {
        Vec3 to = k.vector("to", Vec3.ZERO);
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 from = k.at(0.0D, 0.0D, 0.0D);
        Vec3 lift = new Vec3(0.0D, height * 0.5D, 0.0D);
        if (!k.at(0)) {
            return;
        }
        k.sound("minecraft:block.beacon.deactivate", 0.7D, 1.8D);
        CueKit.Brush swirl = k.brush(Id.minecraft("reverse_portal"), Id.minecraft("portal"));
        k.scatter(swirl, from.add(lift), 8, 0.3D, 0.08D);
        if (to.lengthSquared() < 1.0E-6D) {
            ChronosArt.ghost(k, from, height, Vec3.ZERO);
        } else if (k.flag("moved")) {
            ChronosArt.rewindTrail(k, from, from.add(to), 4, 0.05D);
            k.scatter(swirl, from.add(to).add(lift), 8, 0.3D, 0.08D);
        } else {
            ChronosArt.ghost(k, from, height, to.multiply(0.1D));
            ChronosArt.streak(k, from.add(lift), from.add(to).add(lift));
        }
    }

    /**
     * Hindsight's refund, on you while the hearts come back: two brass clock hands turn backward above your head, a
     * dial lies at your feet and gold glints rise off you, under a ticking clock.
     */
    static void hindsightMend(CueKit k) {
        double strength = k.envelope(2, 5);
        ChronosArt.clock(k, 4, 0.4D);
        ChronosArt.heldDial(k, 0, k.ground(), 0.9D, 0.6D * strength);
        ChronosArt.hands(k, k.at(0.0D, 2.2D, 0.0D), 0.3D, 2, -(k.age() * 18.0D));
        if (k.every(4)) {
            k.scatter(k.brush("xp_glint").tint(SkillMaterial.CHRONOS_BRASS), k.at(0.0D, 0.8D, 0.0D), 2, 0.3D, 0.05D);
        }
    }

    /**
     * Bramble Bash, at the bashed creature's feet: a ring of thorny canes shoots up out of the ground, the outer canes a
     * few ticks after the inner ones, with a burst of leaves and a few drops of red berry juice. The canes only draw
     * the burst of {@code size} blocks; the patch itself is real blocks.
     */
    static void brambleBash(CueKit k) {
        int size = Math.max(1, k.integer("size", 3));
        double reach = size * 0.5D;
        Vec3 ground = k.ground();
        if (k.at(0)) {
            k.sound("minecraft:block.sweet_berry_bush.place", 0.8D, 0.9D);
            k.scatter(k.dust(SkillMaterial.HERBALISM_LEAF, 0.7F), ground.add(0.0D, 0.4D, 0.0D), 8, reach, 0.05D);
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), ground.add(0.0D, 0.6D, 0.0D), 3, reach * 0.6D, 0.03D);
        }
        int canes = Math.min(BRAMBLE_CANES, 4 + size * 2);
        for (int i = 0; i < canes; i++) {
            double angle = i * Math.PI * 2.0D / canes + 0.3D * (i % 2);
            double radius = reach * (0.25D + 0.75D * ((i % 3) / 2.0D));
            Vec3 foot = ground.add(Math.cos(angle) * radius, 0.0D, Math.sin(angle) * radius);
            double lean = 0.12D * ((i % 2) * 2 - 1);
            Vec3 tip = foot.add(Math.cos(angle) * lean, 0.55D + 0.15D * (i % 3), Math.sin(angle) * lean);
            GearMeshes.streak(k, i, GearMeshes.STRAND, SkillMaterial.HERBALISM_LEAF.packed(), foot, tip, 0.07D,
                    (int) Math.round(radius / reach * 3.0D), 8);
        }
    }

    /**
     * Spider's Parlour, on the defender: white strands shoot from the shield rim to the attacker's feet and snap into a
     * web there, two rings and eight spokes lying flat that thin away over the last ticks. Anchored on the defender,
     * so the web draws at {@code target}.
     */
    static void spidersParlour(CueKit k) {
        Vec3 target = k.entity("target");
        int flight = Math.max(1, k.integer("ticks", 6));
        Vec3 facing = BlockingCues.guardFacing(k);
        Vec3 start = k.firstPersonActor() ? k.at(0.0D, 1.2D, 0.0D).add(facing.multiply(CueKit.NEAR_CAMERA))
                : BlockingCues.shieldPoint(k, facing);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F), start, 3, 0.08D, 0.02D);
        }
        if (target == null) {
            return;
        }
        Vec3 web = target.add(0.0D, 0.04D, 0.0D);
        int tint = SkillMaterial.BLOCKING_GLASS.packed();
        double share = Math.min(1.0D, (k.age() + 1.0D) / flight);
        double fade = k.nearCamera(start) * k.firstPersonFade(start);
        if (share < 1.0D && fade > 0.0D) {
            Vec3 along = web.subtract(start);
            Vec3 side = CueKit.side(BlockingCues.unitLevel(along, facing));
            for (int i = 0; i < 3; i++) {
                Vec3 end = start.add(along.multiply(share)).add(side.multiply((i - 1) * 0.12D * (1.0D - share)));
                GearMeshes.strand(k, i, GearMeshes.STRAND, tint, start, end, 0.03D, 0.8D * fade, k.age() * 0.3D);
            }
        }
        if (k.age() < flight) {
            return;
        }
        if (k.age() == flight) {
            k.sound("minecraft:block.cobweb.place", 0.8D, 1.1D);
            k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.5F), web.add(0.0D, 0.1D, 0.0D), 4, 0.4D, 0.02D);
        }
        double alpha = 0.85D * k.envelope(2, 6);
        for (int i = 0; i < WEB_SPOKES; i++) {
            double angle = i * Math.PI * 2.0D / WEB_SPOKES;
            Vec3 rim = web.add(Math.cos(angle) * WEB_RADIUS, 0.0D, Math.sin(angle) * WEB_RADIUS);
            GearMeshes.strand(k, 3 + i, GearMeshes.STRAND, tint, web, rim, 0.025D, alpha, 0.0D);
        }
        for (int ring = 0; ring < 2; ring++) {
            double outer = WEB_RADIUS * (ring + 1) * 0.5D;
            k.mesh(11 + ring, WorldMeshes.arc(MeshArt.BAND, web, outer - 0.03D, outer, 0.0D, Math.PI * 2.0D)
                    .axis(new Vec3(0.0D, 1.0D, 0.0D)).segments(16).tint(tint).alpha(alpha * 0.8D));
        }
    }

    /**
     * Displacer Bash, anchored on the bashed mob's feet where it left: a rift the mob's height opens there and a second
     * at {@code to} where it lands, each with a few portal motes, while a void after-image of the blow fades on the
     * shield face at {@code shield}.
     */
    static void displacerBash(CueKit k) {
        double tall = Math.max(0.5D, k.number("tall", 1.8D));
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from);
        Vec3 along = BlockingCues.unitLevel(to.subtract(from), NORTH);
        Vec3 middle = new Vec3(0.0D, tall * 0.5D, 0.0D);
        double open = k.age() <= 2 ? (k.age() + 1) / 3.0D : Math.max(0.0D, (11 - k.age()) / 9.0D);
        int tint = SkillMaterial.RIFT_VIOLET.packed();
        RiftArt.tear(k, from.add(middle), along, tall * 0.9D, 0.5D, open, tint);
        RiftArt.tear(k, to.add(middle), along, tall * 0.9D, 0.5D, open, tint);
        Vec3 shield = k.vector("shield", null);
        if (shield != null && k.age() < 8) {
            double fade = 0.8D * (1.0D - k.age() / 8.0D) * k.firstPersonFade(shield);
            GearMeshes.face(k, 2, GearMeshes.VEIL, SkillMaterial.RIFT_VOID.packed(), shield, along.multiply(-1.0D), 0.0D, 0.25D,
                    k.age() * 0.2D, fade);
        }
        if (k.at(0)) {
            k.scatter(k.brush(RiftArt.MOTE, "minecraft:portal"), from.add(middle), 4, 0.25D, 0.03D);
            k.scatter(k.brush(RiftArt.MOTE, "minecraft:portal"), to.add(middle), 4, 0.25D, 0.03D);
            k.sound(Id.minecraft("entity.enderman.teleport"), from, 0.8D, 1.1D);
        }
    }

    /**
     * Interdiction. Attached to the blocking holder: a thin violet ring of {@code radius} lies on the ground around
     * them, fading in over 4 ticks and out when the shield drops. One-shot with {@code fail}, at a teleport that failed:
     * a rift the teleporter's {@code tall} height snaps shut with the anchor's depleted note.
     */
    static void interdiction(CueKit k) {
        int tint = SkillMaterial.RIFT_VIOLET.packed();
        if (k.flag("fail")) {
            double tall = Math.max(0.5D, k.number("tall", 1.8D));
            Vec3 center = k.anchor().add(0.0D, tall * 0.5D, 0.0D);
            double shut = Math.max(0.0D, 1.0D - k.age() / 6.0D);
            RiftArt.tear(k, center, BlockingCues.unitLevel(k.look(), NORTH), tall, 0.45D, shut, tint);
            if (k.at(0)) {
                k.scatter(k.brush(RiftArt.MOTE, "minecraft:reverse_portal"), center, 3, 0.2D, 0.02D);
                k.sound(Id.minecraft("block.respawn_anchor.deplete"), center, 0.8D, 1.2D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 12.0D));
        Vec3 floor = new Vec3(k.anchor().x(), k.ground().y() + 0.05D, k.anchor().z());
        double alpha = 0.5D * Math.min(1.0D, (k.age() + 1) / 4.0D);
        k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, floor, radius - 0.08D, radius).axis(Vec3.UP)
                .segments(96).tint(tint).alpha(alpha));
    }
}
