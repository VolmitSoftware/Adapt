package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Pickaxe cues drawn on the held tool or the hand that holds it: pacts, rewinds, tears, mends and the blood the pick
 * drinks. Every one is an entity cue on the miner, so {@link CueKit#toolHead()} and the first-person checks know who
 * holds the pick.
 */
final class PickaxeToolCues {
    static final Id STAR = Shells.texture("star");
    static final Id STONE = Id.minecraft("stone");
    private static final Id HAND_CARD = Shells.texture("chrono_hand");
    private static final Id IRON_BAND = TradeArt.blockTexture(Id.minecraft("iron_block"));
    private static final Rgb IRON_ORE_FLECK = Rgb.of(0xD8AF93);
    private static final Rgb ORE_GOLD = Rgb.of(0xF2D35A);
    private static final double EYE_HEIGHT = 1.62D;
    static final int REWIND_TICKS = 20;
    static final int TEAR_SWAP_TICKS = 8;
    static final int SHARED_PACT_TICKS = 12;
    static final int PACT_SNAP_TICKS = 12;
    static final int BLOOD_TICKS = 12;
    static final int HEAL_TICKS = 16;
    static final int DUST_ARMS_TICKS = 10;
    static final int ETERNAL_MEND_TICKS = 8;
    static final int ORB_GATHER_TICKS = 10;

    private PickaxeToolCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rewind", REWIND_TICKS, PickaxeToolCues::rewind);
        cues.cue("tear_swap", TEAR_SWAP_TICKS, PickaxeToolCues::tearSwap);
        cues.cue("shared_pact", SHARED_PACT_TICKS, PickaxeToolCues::sharedPact);
        cues.cue("pact_snap", PACT_SNAP_TICKS, PickaxeToolCues::pactSnap);
        cues.cue("pact_band", 6, PickaxeToolCues::pactBand);
        cues.cue("blood_thread", BLOOD_TICKS, PickaxeToolCues::bloodThread);
        cues.cue("heal_thread", HEAL_TICKS, PickaxeToolCues::healThread);
        cues.cue("stone_dust_arms", DUST_ARMS_TICKS, PickaxeToolCues::stoneDustArms);
        cues.cue("eternal_mend", ETERNAL_MEND_TICKS, PickaxeToolCues::eternalMend);
        cues.cue("orb_gather", ORB_GATHER_TICKS, PickaxeToolCues::orbGather);
    }

    /** Whether {@code point} sits within {@code degrees} of where the cue's entity looks, seen from its eyes. */
    static boolean nearLook(CueKit k, Vec3 point, double degrees) {
        Vec3 toward = point.subtract(k.anchor().add(0.0D, EYE_HEIGHT, 0.0D));
        if (toward.lengthSquared() < 1.0E-9D) {
            return true;
        }
        double cos = toward.normalize().dot(k.look());
        return cos >= Math.cos(Math.toRadians(degrees));
    }

    /** Rewound Pick: a brass dial round the pick head whose hand turns once backwards while sand rises into the head. */
    static void rewind(CueKit k) {
        Vec3 head = k.toolHead();
        int age = k.age();
        boolean dial = !(k.firstPersonActor() && nearLook(k, head, 20.0D));
        if (dial && age <= 16) {
            double strength = Math.min(Shells.ease((age + 1.0D) / 3.0D), Shells.ease((17.0D - age) / 5.0D));
            ChronosArt.heldDial(k, 0, head, 0.13D, strength);
            if (age >= 2) {
                Vec3 along = ChronosArt.spoke(rewindHandDegrees(age));
                k.mesh(1, WorldMeshes.card(HAND_CARD, head.add(0.0D, 0.035D, 0.0D), new double[]{0.012D, 0.012D},
                        new double[]{0.11D, 0.0D}).axis(along).across(CueKit.side(along)).alpha(strength));
            }
        }
        int grains = rewindGrains(k.integer("restored", 0));
        if (age >= 2 && age % 2 == 0 && (age - 2) / 2 < grains && k.firstPersonFade(head) > 0.0D) {
            double below = 0.12D + k.random().nextDouble() * 0.08D;
            k.point(k.brush(ChronosArt.SAND).tint(SkillMaterial.CHRONOS_SAND), head.add(k.gauss(0.03D), -below, k.gauss(0.03D)),
                    new Vec3(0.0D, 0.02D + k.random().nextDouble() * 0.01D, 0.0D));
        }
        if (age >= 15) {
            double glint = Math.min(1.0D, (age - 14.0D) / 1.0D) * Shells.ease((REWIND_TICKS - age) / 4.0D);
            k.mesh(2, WorldMeshes.sprite(STAR, head, 0.1D, 0.1D).tint(SkillMaterial.CHRONOS_AMETHYST.packed()).alpha(glint));
        }
        if (k.every(5)) {
            k.sound("minecraft:block.lever.click", 0.4D, 1.8D - k.progress() * 0.6D);
        }
        if (k.at(15)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.35D, 1.6D);
        }
    }

    /** Where the rewind's hand points at {@code age}: 0 before tick 2, a full turn backwards (-360) by tick 14. */
    static double rewindHandDegrees(int age) {
        double share = Math.max(0.0D, Math.min(1.0D, (age - 2.0D) / 12.0D));
        return -360.0D * share;
    }

    /** Sand grains a rewind of {@code restored} durability shows: one per 4 points, 3 to 6. */
    static int rewindGrains(int restored) {
        return Math.max(3, Math.min(6, restored / 4));
    }

    /** Spare Pick Pull: a slit opens just under the held pick as the pick changes and pinches shut. */
    static void tearSwap(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 tear = head.add(0.0D, -0.25D, 0.0D);
        RiftArt.tear(k, tear, k.look(), 0.4D, 0.16D, tearSwapOpen(k.age()));
        if (k.at(1) && !k.firstPersonActor()) {
            ItemFlight.launch(k, k.id("worn", Id.minecraft("iron_pickaxe")), head, tear, 3, 0.0D, 0.0D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.ender_chest.open", 0.5D, 1.4D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.enderman.teleport", 0.35D, 1.7D);
        }
    }

    /** How far the swap tear is open at {@code age}: opens over ticks 0 to 2, holds to 4, closes by 7. */
    static double tearSwapOpen(int age) {
        if (age <= 2) {
            return Shells.ease((age + 1.0D) / 3.0D);
        }
        if (age <= 4) {
            return 1.0D;
        }
        return Math.max(0.0D, (7.0D - age) / 3.0D);
    }

    /** Shared Pact: a stone band with an ore fleck clamps the held sword above the guard and a gold glint runs up it. */
    static void sharedPact(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 facing = flatLook(k);
        Vec3 lean = swordLean(k.handSide(true), facing);
        Vec3 grip = head.subtract(lean.multiply(0.25D));
        Vec3 tip = grip.add(lean.multiply(0.75D));
        Vec3 guard = grip.add(lean.multiply(0.2D));
        int age = k.age();
        double radius = closingRadius(age, 0.16D, 0.07D);
        double strength = age <= 7 ? 1.0D : Math.max(0.0D, (11.0D - age) / 4.0D);
        double alpha = strength * k.firstPersonFade(guard);
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.band(TradeArt.blockTexture(STONE), guard, radius, -0.025D, 0.025D).axis(lean)
                    .segments(16).repeat(2.0D).alpha(alpha));
            Vec3 out = CueKit.side(lean).multiply(radius + 0.005D);
            k.mesh(1, WorldMeshes.sprite(STAR, guard.add(out), 0.02D, 0.02D).tint(IRON_ORE_FLECK.packed()).alpha(alpha));
        }
        if (k.at(3)) {
            MeshArt.streak(k, MeshArt.BAND, grip, tip, 0.015D, 6, SkillMaterial.SWORDS_GOLD.packed());
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.place", 0.4D, 1.8D);
        }
    }

    /** The held sword's blade line: out to the main-hand side, tilted 35 degrees up and 20 degrees forward. */
    static Vec3 swordLean(Vec3 handSide, Vec3 facing) {
        double up = Math.toRadians(35.0D);
        double forward = Math.toRadians(20.0D);
        return handSide.multiply(Math.cos(up) * Math.cos(forward)).add(facing.multiply(Math.cos(up) * Math.sin(forward)))
                .add(0.0D, Math.sin(up), 0.0D).normalize();
    }

    /** A band that eases shut from {@code from} to {@code to} over ticks 0 to 3 and holds there. */
    static double closingRadius(int age, double from, double to) {
        double share = Math.min(1.0D, age / 3.0D);
        double eased = 1.0D - (1.0D - share) * (1.0D - share);
        return from + (to - from) * eased;
    }

    /**
     * Unbreakable Pact's last-point save: an iron band clamps round the held pick head and grit drops off it. With
     * {@code eternal} (Eternal Pick) two stone plates close on the head over the band.
     */
    static void pactSnap(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 axis = k.toolAxis();
        int age = k.age();
        double radius = closingRadius(age, 0.2D, 0.09D);
        double strength = age <= 8 ? 1.0D : Math.max(0.0D, (11.0D - age) / 3.0D);
        double alpha = strength * k.firstPersonFade(head);
        boolean eternal = k.flag("eternal");
        if (alpha > 0.0D) {
            k.mesh(0, WorldMeshes.band(IRON_BAND, head, radius, -0.035D, 0.035D).axis(axis).segments(16).repeat(2.0D)
                    .alpha(eternal ? alpha * 0.5D : alpha));
            if (eternal) {
                Vec3 across = axis.cross(flatLook(k));
                Vec3 out = across.lengthSquared() < 1.0E-6D ? CueKit.side(axis) : across.normalize();
                Quat face = DisplayRig.basis(axis.cross(out).normalize(), axis, out);
                for (int side = 0; side < 2; side++) {
                    Vec3 at = head.add(out.multiply(side == 0 ? radius : -radius));
                    k.mesh(1 + side, WorldMeshes.piece(at, FxPiece.PLATE, new Transform(Vec3.ZERO, face,
                            new Vec3(0.14D, 0.1D, 0.03D), Quat.IDENTITY)).tint(SkillMaterial.PICKAXE_STONE.packed()).alpha(alpha));
                }
            }
        }
        if (k.at(3)) {
            CueKit.Brush grit = k.dust(SkillMaterial.PICKAXE_STONE, 0.45F);
            for (int fleck = 0; fleck < 2; fleck++) {
                k.point(grit, head.add(k.gauss(0.03D), -0.03D, k.gauss(0.03D)), new Vec3(0.0D, -0.06D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.chain.place", 0.5D, 1.0D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.anvil.land", 0.25D, 1.6D);
        }
    }

    /** Unbreakable Pact ignoring wear: one small steel glint on the head. */
    static void pactBand(CueKit k) {
        Vec3 head = k.toolHead();
        if (k.age() <= 3) {
            double alpha = (1.0D - k.age() / 4.0D) * k.firstPersonFade(head);
            k.mesh(0, WorldMeshes.sprite(STAR, head, 0.06D, 0.06D).tint(SkillMaterial.SWORDS_STEEL.packed()).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.chain.place", 0.6D, 0.9D);
        }
    }

    /** Blooded Pick: three blood droplets climb the handle into the head, which glints ivory as it mends. */
    static void bloodThread(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 grip = head.subtract(k.toolAxis().multiply(0.35D));
        double fade = k.firstPersonFade(head);
        for (int drop = 0; drop < 3; drop++) {
            double share = dropletShare(drop, k.age());
            if (share < 0.0D || fade <= 0.0D) {
                continue;
            }
            double radius = 0.03D * (1.0D - share * share);
            if (radius > 0.002D) {
                k.mesh(drop, Shells.sphere(MeshArt.BAND, grip.add(head.subtract(grip).multiply(share)), radius)
                        .tint(SkillMaterial.TRAGOUL_BLOOD.packed()).alpha(0.9D * fade));
            }
        }
        if (k.during(7, 11) && fade > 0.0D) {
            double glint = Math.min(Shells.ease((k.age() - 6.0D) / 1.0D), Shells.ease((12.0D - k.age()) / 3.0D));
            k.mesh(3, WorldMeshes.sprite(STAR, head, 0.1D, 0.1D).tint(SkillMaterial.TRAGOUL_IVORY.packed()).alpha(glint * fade));
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.player.hurt_sweet_berry_bush", 0.3D, 1.6D);
        }
    }

    /** How far droplet {@code drop} has climbed from grip to head at {@code age}: 0 on leaving, 1 on arrival, -1 when not live. */
    static double dropletShare(int drop, int age) {
        int start = drop * 2;
        if (age < start || age > start + 2) {
            return -1.0D;
        }
        return (age - start) / 2.0D;
    }

    /**
     * Rhythm Mend: a hide thread with a gold sheen draws out from the pick to the healed pet, sagging like a lead;
     * stone dust drops at the pet's feet and a gold band settles round its body.
     */
    static void healThread(CueKit k) {
        Vec3 from = k.toolHead();
        Vec3 pet = k.entity("target");
        int age = k.age();
        if (pet == null) {
            if (age <= 4) {
                k.mesh(0, WorldMeshes.sprite(STAR, from, 0.05D, 0.05D).tint(SkillMaterial.TAMING_GOLD.packed())
                        .alpha((1.0D - age / 5.0D) * k.firstPersonFade(from)));
            }
            return;
        }
        double height = k.number("height", 0.85D);
        Vec3 to = pet.add(0.0D, height * 0.6D, 0.0D);
        Vec3 end = healThreadEnd(from, to, age);
        double strength = age <= 10 ? 1.0D : Math.max(0.0D, (14.0D - age) / 4.0D);
        if (strength > 0.0D) {
            Vec3 middle = from.add(end.subtract(from).multiply(0.5D)).add(0.0D, -0.25D * end.subtract(from).length()
                    / Math.max(0.5D, to.subtract(from).length()), 0.0D);
            thread(k, 0, from, middle, 0.02D, SkillMaterial.TAMING_HIDE.packed(), strength);
            thread(k, 1, middle, end, 0.02D, SkillMaterial.TAMING_HIDE.packed(), strength);
            thread(k, 2, from.add(0.0D, 0.012D, 0.0D), middle.add(0.0D, 0.012D, 0.0D), 0.008D,
                    SkillMaterial.TAMING_GOLD.packed(), strength * 0.8D);
            thread(k, 3, middle.add(0.0D, 0.012D, 0.0D), end.add(0.0D, 0.012D, 0.0D), 0.008D,
                    SkillMaterial.TAMING_GOLD.packed(), strength * 0.8D);
        }
        if (k.at(6)) {
            CueKit.Brush dust = k.dust(SkillMaterial.PICKAXE_STONE, 0.5F);
            for (int fleck = 0; fleck < 3; fleck++) {
                k.point(dust, pet.add(k.gauss(0.15D), 0.15D, k.gauss(0.15D)), new Vec3(0.0D, -0.05D, 0.0D));
            }
            k.sound(Id.minecraft("block.tripwire.attach"), pet, 0.5D, 1.3D);
        }
        if (k.during(6, 12)) {
            double settle = Shells.ease((age - 5.0D) / 7.0D);
            double width = k.number("width", 0.6D);
            double band = Math.min(Shells.ease((age - 5.0D) / 2.0D), Shells.ease((13.0D - age) / 4.0D));
            k.mesh(4, WorldMeshes.band(MeshArt.BAND, pet.add(0.0D, height * 0.5D, 0.0D), width * 0.7D * (1.0D - 0.1D * settle),
                    -0.03D, 0.03D).segments(16).tint(SkillMaterial.TAMING_GOLD.packed()).alpha(0.5D * band));
        }
    }

    /** Where the drawn-out thread ends at {@code age}: eased from the pick to the pet over ticks 0 to 6. */
    static Vec3 healThreadEnd(Vec3 from, Vec3 to, int age) {
        double share = Shells.ease(Math.min(1.0D, age / 6.0D));
        return from.add(to.subtract(from).multiply(share));
    }

    private static void thread(CueKit k, int slot, Vec3 from, Vec3 to, double radius, int tint, double alpha) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 0.02D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(MeshArt.BAND, from, radius, 0.0D, length).axis(span).segments(6).tint(tint).alpha(alpha));
    }

    /** Warmed Grip opening: chalky stone dust and two linen fibres shake off the bare fist at the main-hand side. */
    static void stoneDustArms(CueKit k) {
        Vec3 fist = k.handPoint(true);
        Vec3 out = k.handSide(true);
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.PICKAXE_STONE, 0.5F), fist, out.add(0.0D, -1.0D, 0.0D), 50.0D, 4, 0.03D, 0.06D);
            k.sound("minecraft:block.wool.hit", 0.45D, 0.8D);
        }
        if (k.age() <= 7) {
            double alpha = (k.age() <= 5 ? 1.0D : (8.0D - k.age()) / 3.0D) * k.firstPersonFade(fist);
            for (int fibre = 0; fibre < 2; fibre++) {
                double drift = k.age() * 0.04D;
                Vec3 at = fist.add(out.multiply(0.05D + fibre * 0.06D)).add(0.0D, -drift - fibre * 0.03D, 0.0D);
                Vec3 along = CueKit.turn(out, k.age() * 25.0D + fibre * 70.0D).add(0.0D, 0.3D, 0.0D);
                k.mesh(fibre, WorldMeshes.card(MeshArt.BAND, at, new double[]{0.01D, 0.01D}, new double[]{0.04D, -0.04D})
                        .axis(along).tint(SkillMaterial.UNARMED_LINEN.packed()).alpha(alpha));
            }
        }
    }

    /** Eternal Pick's mining repair: two grit chips of the mined block fly from its face into the pick head, ending on an ore glint. */
    static void eternalMend(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 from = k.vector("from", head.add(flatLook(k).multiply(2.0D)));
        TradeArt.chipTrail(k, 0, from, head, k.id("block", STONE), 2, (k.age() + 1.0D) / 5.0D, 0.15D);
        if (k.during(6, 7)) {
            k.mesh(2, WorldMeshes.sprite(STAR, head, 0.08D, 0.08D).tint(ORE_GOLD.packed())
                    .alpha((k.age() == 6 ? 1.0D : 0.5D) * k.firstPersonFade(head)));
        }
        if (k.at(5)) {
            k.sound("minecraft:block.stone.hit", 0.2D, 1.6D);
        }
    }

    /**
     * Mending Pact: green experience sparks run into the worn pick head, from the feet where pulled orbs gather or, with
     * {@code bar} (the draw from the experience bar), from the hotbar side; grit falls off the head as it mends.
     */
    static void orbGather(CueKit k) {
        Vec3 head = k.toolHead();
        Vec3 from = k.flag("bar") ? k.handPoint(true).add(0.0D, -0.35D, 0.0D) : k.at(0.0D, 0.5D, 0.0D);
        double fade = k.firstPersonFade(head);
        for (int spark = 0; spark < 3; spark++) {
            int start = spark * 2;
            if (k.age() < start || k.age() > start + 3 || fade <= 0.0D) {
                continue;
            }
            double share = (k.age() - start) / 3.0D;
            Vec3 off = CueKit.turn(k.handSide(true), spark * 120.0D).multiply(0.15D * (1.0D - share));
            Vec3 at = from.add(head.subtract(from).multiply(share)).add(off);
            double size = 0.035D * (1.0D - 0.6D * share);
            k.mesh(spark, WorldMeshes.sprite(STAR, at, size, size).tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(fade));
        }
        if (k.at(7)) {
            CueKit.Brush grit = k.dust(SkillMaterial.PICKAXE_STONE, 0.4F);
            for (int fleck = 0; fleck < 2; fleck++) {
                k.point(grit, head.add(k.gauss(0.03D), -0.02D, k.gauss(0.03D)), new Vec3(0.0D, -0.05D, 0.0D));
            }
            k.sound("minecraft:entity.experience_orb.pickup", 0.3D, 1.4D);
        }
    }

    /** The cue's level look, south when it looks straight up or down. */
    static Vec3 flatLook(CueKit k) {
        Vec3 flat = CueKit.flat(k.look());
        return flat.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : flat.normalize();
    }
}
