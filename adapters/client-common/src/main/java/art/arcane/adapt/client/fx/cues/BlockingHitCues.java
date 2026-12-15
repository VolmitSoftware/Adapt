package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's secondary cues: hit sparks, procs, crafting flourishes and the pair mutations' touches. */
final class BlockingHitCues {
    private static final Rgb PALE = new Rgb(228, 234, 246);
    private static final Rgb FOG = new Rgb(120, 122, 128);

    private BlockingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hard_parry", 1, BlockingHitCues::hardParry);
        cues.cue("soften", 7, BlockingHitCues::soften);
        cues.cue("bash_hit", 6, BlockingHitCues::bashHit);
        cues.cue("chain_craft", 6, BlockingHitCues::chainCraft);
        cues.cue("harness_craft", 9, BlockingHitCues::harnessCraft);
        cues.cue("shield_craft", 9, BlockingHitCues::shieldCraft);
        cues.cue("counter_pip", 12, BlockingHitCues::counterPip);
        cues.cue("ward_catch", 10, BlockingHitCues::wardCatch);
        cues.cue("mirror_dull", 10, BlockingHitCues::mirrorDull);
        cues.cue("mirror_mastery", 11, BlockingHitCues::mirrorMastery);
        cues.cue("armor_split", 1, BlockingHitCues::armorSplit);
        cues.cue("armor_refuse", 12, BlockingHitCues::armorRefuse);
        cues.cue("armor_fuse", 7, BlockingHitCues::armorFuse);
        cues.cue("stagger", 6, BlockingHitCues::stagger);
        cues.cue("wall_brace", 10, BlockingHitCues::wallBrace);
        cues.cue("sheltered", 12, BlockingHitCues::sheltered);
        cues.cue("plant_ready", 6, BlockingHitCues::plantReady);
        cues.cue("wall_fall", 14, BlockingHitCues::wallFall);
        cues.cue("wall_absorb", 1, BlockingHitCues::wallAbsorb);
        cues.cue("breach", 7, BlockingHitCues::breach);
        cues.cue("tidal_ward", 8, BlockingHitCues::tidalWard);
        cues.cue("volley_crit", 8, BlockingHitCues::volleyCrit);
        cues.cue("rampart_sink", 12, BlockingHitCues::rampartSink);
        cues.cue("ember_catch", 1, BlockingHitCues::emberCatch);
        cues.cue("ghost_fill", 1, BlockingHitCues::ghostFill);
        cues.cue("bark_shed", 3, BlockingHitCues::barkShed);
        cues.cue("held_shot", 9, BlockingHitCues::heldShot);
        cues.cue("hide_fade", 1, BlockingHitCues::hideFade);
        cues.cue("hunker", 1, BlockingHitCues::hunker);
        cues.cue("read_focus", 10, BlockingHitCues::readFocus);
        cues.cue("ricochet", 10, BlockingHitCues::ricochet);
        cues.cue("cover_dash", 7, BlockingHitCues::coverDash);
        cues.cue("sand_burst", 12, BlockingHitCues::sandBurst);
        cues.cue("draught_share", 11, BlockingHitCues::draughtShare);
        cues.cue("hop_spring", 8, BlockingHitCues::hopSpring);
        cues.cue("snare", 12, BlockingHitCues::snare);
        cues.cue("splash_drain", 9, BlockingHitCues::splashDrain);
        cues.cue("cleave_arc", 8, BlockingHitCues::cleaveArc);
        cues.cue("sunder", 3, BlockingHitCues::sunder);
        cues.cue("study_glyph", 13, BlockingHitCues::studyGlyph);
        cues.cue("wither_bash", 16, BlockingHitCues::witherBash);
    }

    /** Attached to the braced player: sparks off the shield, a ward ring that tightens and sinks into the ground. */
    private static void hardParry(CueKit k) {
        Vec3 facing = level(k);
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.cone(k.brush("steel_spark").tint(BlockingCues.STEEL), chest.add(facing.multiply(0.5D)), facing, 28.0D, 6, 0.18D, 0.32D);
            k.sound("minecraft:item.shield.block", 1.0D, 0.9D);
            k.sound("minecraft:block.anvil.land", 0.3D, 1.6D);
        }
    }

    /** A cushion of air flattening on the shield face and spilling round its edges. */
    private static void soften(CueKit k) {
        Vec3 facing = direction(k);
        double share = GearMeshes.window(k, 0, 7);
        GearMeshes.face(k, 0, GearMeshes.SWIRL, GearMeshes.WHITE, k.anchor(), facing, 0.1D + 0.3D * share, 0.3D + 0.4D * share, share * 2.0D,
                GearMeshes.flare(share));
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.75D, 0.75D);
            k.sound("minecraft:block.wool.fall", 0.4D, 1.2D);
        }
    }

    /** The struck mob: a ring on the side the shield hit, sparks thrown out the far side, streaks along the shove. */
    private static void bashHit(CueKit k) {
        Vec3 push = direction(k);
        double share = GearMeshes.window(k, 0, 6);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, 0xE0D8C8, k.anchor().subtract(push.multiply(0.35D)), push, 0.1D + 0.3D * share, 0.25D + 0.35D * share,
                0.0D, GearMeshes.flare(share));
        if (k.at(0)) {
            k.cone(k.brush("guard_spark").tint(BlockingCues.GUARD), k.anchor(), push, 30.0D, 6, 0.2D, 0.4D);
            k.sound("minecraft:entity.player.attack.knockback", 0.5D, 1.2D);
        }
    }

    /** Chain links forged one by one, alternating face, climbing out of the hands. */
    private static void chainCraft(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.use", 0.4D, 1.2D);
        }
        if (k.at(5)) {
            k.sound("minecraft:item.armor.equip_chain", 0.6D, 1.0D);
        }
    }

    /** A saddle stitched in a zig-zag of leather, or with {@code horse} a horseshoe hammered out over three strikes. */
    private static void harnessCraft(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.horse.saddle", 0.7D, 1.0D);
        }
        if (k.at(8)) {
            k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.2D);
        }
    }

    /** Wool and plank shavings settling onto a round shield face, or with {@code netherite} a dark rim hammered on. */
    private static void shieldCraft(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.use", 0.4D, 1.2D);
        }
        if (k.at(8)) {
            k.sound("minecraft:item.armor.equip_leather", 0.5D, 1.0D);
        }
    }

    /**
     * A counter pip lighting on the shield face: motes home into its notch; {@code maxed} lights every notch in turn and
     * rings the rim.
     */
    private static void counterPip(CueKit k) {
        Vec3 facing = direction(k);
        Vec3 face = k.anchor().add(facing.multiply(0.5D)).add(0.0D, 0.2D, 0.0D);
        int slots = Math.max(1, Math.min(8, k.integer("max", 3)));
        int lit = Math.max(1, Math.min(slots, k.integer("stacks", 1)));
        if (k.flag("maxed")) {
            if (k.during(0, slots - 1)) {
                k.point(k.brush("guard_spark").tint(new Rgb(255, 255, 255)), notch(face, facing, k.age(), slots), Vec3.ZERO);
            }
            GearMeshes.face(k, 0, GearMeshes.STRAND, BlockingCues.WARD.packed(), face, facing, 0.25D, 0.45D, 0.0D,
                    GearMeshes.flare(Math.max(0.0D, GearMeshes.window(k, slots, k.lifetime() - slots))));
            if (k.at(slots)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.4D, 1.6D);
            }
            return;
        }
        Vec3 notch = notch(face, facing, lit - 1, slots);
        if (k.at(0)) {
            for (int mote = 0; mote < 4; mote++) {
                Vec3 from = notch.add(k.gauss(0.2D), k.gauss(0.2D), k.gauss(0.2D));
                k.point(k.brush("guard_spark").tint(BlockingCues.GUARD), from, notch.subtract(from).multiply(0.3D));
            }
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, k.number("pitch", 1.0D));
        }
        if (k.at(3)) {
            k.point(k.brush("guard_spark").tint(new Rgb(255, 255, 255)), notch, Vec3.ZERO);
        }
    }

    /** The redirected blow caught on a ward plate at the ally, its weight carried back along a bead to the guard. */
    private static void wardCatch(CueKit k) {
        Vec3 to = k.vector("to", k.anchor());
        Vec3 along = to.subtract(k.anchor());
        GearMeshes.targe(k, 0, BlockingCues.WARD.packed(), k.anchor(), along, 0.35D, 0, 6);
        GearMeshes.streak(k, 2, GearMeshes.STRAND, BlockingCues.GUARD.packed(), k.anchor(), to, 0.05D, 1, 6);
        GearMeshes.shock(k, 3, GearMeshes.STRAND, BlockingCues.WARD.packed(), to, 0.1D, 0.4D, 6, 4);
        if (k.at(0)) {
            k.cone(k.brush("guard_spark").tint(BlockingCues.GUARD), k.anchor(), along.multiply(-1.0D), 45.0D, 4, 0.1D, 0.2D);
            k.sound("minecraft:item.shield.block", 0.5D, 1.2D);
        }

    }

    /** A spent mirror: the shield face fogs grey and a thin wisp curls off it. */
    private static void mirrorDull(CueKit k) {
        Vec3 facing = direction(k);
        GearMeshes.face(k, 0, GearMeshes.VEIL, FOG.packed(), k.anchor(), facing, 0.0D, 0.35D, k.age() * 0.1D, 0.7D * GearMeshes.life(k, 2, 6));
        if (k.at(0)) {
            k.sound("minecraft:block.fire.extinguish", 0.15D, 1.8D);
        }
    }

    /** Three mirror shards orbit the player, tighten and flash outward. */
    private static void mirrorMastery(CueKit k) {
        Vec3 chest = k.anchor();
        if (k.during(0, 10)) {
            double radius = 1.0D - k.age() * 0.06D;
            for (int shard = 0; shard < 3; shard++) {
                Vec3 spoke = CueKit.turn(new Vec3(radius, 0.0D, 0.0D), k.age() * 30.0D + shard * 120.0D);
                Vec3 at = chest.add(spoke);
                GearMeshes.face(k, shard, GearMeshes.WARD, BlockingCues.WARD.packed(), at, spoke, 0.0D, 0.18D, 0.0D, GearMeshes.life(k, 2, 3));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:ui.toast.challenge_complete", 0.7D, 1.0D);
        }
    }

    /** The bound armor springs apart: two plates fly off to the sides and drop. */
    private static void armorSplit(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.2D, 0.0D);
        Vec3 side = CueKit.side(level(k));
        if (k.at(0)) {
            k.point(k.brush("impact_ring"), chest, Vec3.ZERO);
            for (int wing = -1; wing <= 1; wing += 2) {
                k.cone(k.brush("steel_spark").tint(BlockingCues.STEEL), chest, side.multiply(wing), 25.0D, 4, 0.2D, 0.35D);
            }
            k.sound("minecraft:entity.iron_golem.death", 0.25D, 0.77D);
            k.sound("minecraft:block.anvil.destroy", 0.3D, 1.1D);
        }
    }

    /** A refused binding: a grey cross drawn over the chest that sags away. */
    private static void armorRefuse(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.2D, 0.0D).add(level(k).multiply(0.4D));
        Vec3 side = CueKit.side(level(k));
        double sag = k.age() * 0.02D;
        GearMeshes.streak(k, 0, GearMeshes.STRAND, FOG.packed(), chest.add(side.multiply(-0.2D)).add(0.0D, 0.2D - sag, 0.0D),
                chest.add(side.multiply(0.2D)).add(0.0D, -0.2D - sag, 0.0D), 0.05D, 0, 12);
        GearMeshes.streak(k, 1, GearMeshes.STRAND, FOG.packed(), chest.add(side.multiply(0.2D)).add(0.0D, 0.2D - sag, 0.0D),
                chest.add(side.multiply(-0.2D)).add(0.0D, -0.2D - sag, 0.0D), 0.05D, 1, 11);
        if (k.at(0)) {
            k.sound("minecraft:block.beacon.deactivate", 1.0D, 0.77D);
        }
    }

    /** Two plates slide in from the sides and fuse at the chest with a rim flash. */
    private static void armorFuse(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.2D, 0.0D);
        Vec3 side = CueKit.side(level(k));
        if (k.during(0, 5)) {
            double t = k.age() / 5.0D;
            for (int wing = -1; wing <= 1; wing += 2) {
                Vec3 plate = chest.add(side.multiply(wing * 0.9D * (1.0D - t)));
                GearMeshes.face(k, wing < 0 ? 0 : 1, GearMeshes.TARGE, BlockingCues.STEEL.packed(), plate, side, 0.0D, 0.22D, 0.0D, 0.9D);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_elytra", 1.0D, 0.77D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.4D);
        }
    }

    /** The parried attacker reels: a ring on the struck face, sparks thrown behind it, streaks as it slides back. */
    private static void stagger(CueKit k) {
        Vec3 push = direction(k);
        double share = GearMeshes.window(k, 0, 6);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, 0xE0D8C8, k.anchor().subtract(push.multiply(0.3D)), push, 0.1D + 0.3D * share, 0.25D + 0.35D * share,
                0.0D, GearMeshes.flare(share));
        if (k.at(0)) {
            k.cone(k.brush("guard_spark").tint(BlockingCues.GUARD), k.anchor(), push, 40.0D, 8, 0.15D, 0.35D);
            k.sound("minecraft:item.shield.block", 1.0D, 0.7D);
            k.sound("minecraft:block.anvil.land", 0.35D, 1.5D);
        }
    }

    /** The braced shield throws a widening arc of ward behind its bearer, over the allies there. */
    private static void wallBrace(CueKit k) {
        Vec3 facing = direction(k);
        double share = GearMeshes.window(k, 0, 10);
        GearMeshes.wall(k, 0, GearMeshes.WARD, BlockingCues.WARD.packed(), k.at(0.0D, -1.0D, 0.0D), facing.multiply(-1.0D), 0.6D + 1.4D * share, 90.0D, 0.0D, 2.0D,
                0.5D * GearMeshes.flare(share), 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.6D, 1.3D);
        }
    }

    /** The sheltered ally: a ward dome over the head with sparks glancing off it. */
    private static void sheltered(CueKit k) {
        k.mesh(0, Shells.dome(GearMeshes.WARD, k.at(0.0D, 0.3D, 0.0D), 0.6D).tint(BlockingCues.WARD.packed()).alpha(0.6D * GearMeshes.life(k, 3, 6)));
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.hit", 0.5D, 1.5D);
        }
    }

    /** Ready to plant: a ring of ward drops from the chest to the feet, marking the spot with a scuff. */
    private static void plantReady(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.4D, 1.6D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.stone.step", 0.5D, 0.8D);
        }
    }

    /** The planted wall comes down: sparks across its top, then a curtain of glass shards falling along its width. */
    private static void wallFall(CueKit k) {
        Vec3 facing = CueKit.flat(k.vector("facing", k.look()));
        Vec3 side = CueKit.side(facing.lengthSquared() > 1.0E-6D ? facing : new Vec3(0.0D, 0.0D, 1.0D));
        double half = Math.max(1, k.integer("width", 3)) / 2.0D;
        double height = 0.5D - Math.min(6, k.age()) * 0.25D;
        GearMeshes.strand(k, 0, GearMeshes.STRAND, BlockingCues.WARD.packed(), k.anchor().add(side.multiply(-half)).add(0.0D, height, 0.0D),
                k.anchor().add(side.multiply(half)).add(0.0D, height, 0.0D), 0.08D, GearMeshes.life(k, 1, 8), 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.2D);
        }
        if (k.during(1, 6) && k.every(2)) {
            k.scatter(k.block(Id.minecraft("tinted_glass")), k.anchor().add(0.0D, height, 0.0D), 3, half, 0.02D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.glass.break", 0.5D, 1.3D);
        }
    }

    /** A blow soaked by a shield or wall: ward motes gather in to the body and close in a small ring. */
    private static void wallAbsorb(CueKit k) {
        if (k.at(0)) {
            for (int mote = 0; mote < 6; mote++) {
                Vec3 spoke = CueKit.turn(new Vec3(0.6D, (mote % 2) * 0.3D - 0.15D, 0.0D), mote * 60.0D);
                k.point(k.brush("guard_spark").tint(BlockingCues.GUARD), k.anchor().add(spoke), spoke.multiply(-0.25D));
            }
            k.sound("minecraft:item.shield.block", 0.5D, 1.2D);
        }
    }

    /** The bashed stone face breaks: chips spray back out of the face, cracks spread across it, grit settles. */
    private static void breach(CueKit k) {
        Vec3 into = direction(k);
        Id block = k.id("block", null);
        double share = GearMeshes.window(k, 0, 7);
        GearMeshes.face(k, 0, GearMeshes.SHOCK, 0xC8C0B0, k.anchor().subtract(into.multiply(0.51D)), into, 0.05D, 0.25D + 0.35D * share, 0.0D,
                GearMeshes.flare(share));
        if (k.at(0)) {
            k.cone(k.block(block), k.anchor().subtract(into.multiply(0.5D)), into.multiply(-1.0D), 35.0D, 10, 0.12D, 0.3D);

            k.sound("minecraft:block.stone.break", 1.0D, 0.7D);
        }
        if (k.at(6)) {
            k.sound("minecraft:block.gravel.break", 0.5D, 0.8D);
        }
    }

    /** Water beads spiral up the body and spread into a film over the shield face. */
    private static void tidalWard(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:entity.generic.splash", 0.3D, 1.6D);
        }
        if (k.at(7)) {
            k.sound("minecraft:block.bubble_column.upwards_inside", 0.3D, 1.4D);
        }
    }

    /** The caught-volley shot leaves the bow in a tight corkscrew of sparks. */
    private static void volleyCrit(CueKit k) {
        Vec3 aim = direction(k);
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, BlockingCues.GUARD.packed(), k.anchor().add(aim.multiply(0.4D + k.age() * 0.4D)), aim, 0.16D, 0.7D,
                k.age() * 1.2D, GearMeshes.life(k, 1, 4));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.5D, 1.3D);
        }
    }

    /** A rampart block sinks back: its crumbs slide down the faces and a dust ring spreads at the base. */
    private static void rampartSink(CueKit k) {
        Id block = k.id("block", null);
        if (k.during(0, 5)) {
            double height = 0.5D - k.age() * 0.2D;
            for (int face = 0; face < 4; face++) {
                Vec3 spoke = CueKit.turn(new Vec3(0.52D, 0.0D, 0.0D), face * 90.0D + 45.0D);
                k.point(k.block(block), k.anchor().add(spoke).add(0.0D, height, 0.0D), new Vec3(0.0D, -0.08D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 0.4D, 0.8D);
        }
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, 0xD0C8B8, k.at(0.0D, -0.45D, 0.0D), 0.3D, 0.9D, 6, 6);
    }

    /** The attacker catches fire: a flare, then flames winding up round it. */
    private static void emberCatch(CueKit k) {
        if (k.at(0)) {
            k.cone(k.brush("ember").tint(BlockingCues.FORGE), k.at(0.0D, -0.4D, 0.0D), Vec3.UP, 30.0D, 6, 0.05D, 0.15D);
            k.sound("minecraft:item.firecharge.use", 0.5D, 1.2D);
        }
    }

    /** A breath of ash where the ghost shield takes shape. */
    private static void ghostFill(CueKit k) {
        if (k.at(0)) {
            Vec3 board = feet(k, 1.12D).add(level(k).multiply(0.55D));
            k.point(k.dust(PALE, 0.45F), board, new Vec3(0D, 0.009D, 0D));
        }
    }

    /** Bark plates peel off the forearm and their sap winds up into the chest. */
    private static void barkShed(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.8D, 0.7D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.wood.break", 0.5D, 0.9D);
        }
    }

    /** A frozen shot ticks in place: a clock hand stepping round it to a tick-tock. */
    private static void heldShot(CueKit k) {
        if (k.at(0)) {
            k.point(k.brush("xp_glint", "minecraft:end_rod").tint(BlockingCues.CHRONO), k.anchor(), Vec3.ZERO);
            k.sound("minecraft:block.note_block.hat", 0.3D, 1.8D);
        }
        if (k.at(8)) {
            k.sound("minecraft:block.note_block.hat", 0.3D, 1.5D);
        }
    }

    /** The braced silhouette dissolves from the head down, wisps drifting off its outline. */
    private static void hideFade(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.3D, 0.7D);
        }
    }

    /** A low skirt of dust drawn in round the crouched player. */
    private static void hunker(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.step", 0.4D, 0.6D);
        }
    }

    /** Read the arc: ward motes ahead draw in toward the eye and stop just short of it. */
    private static void readFocus(CueKit k) {
        Vec3 look = direction(k);
        if (k.at(0)) {
            Vec3 ring = k.anchor().add(look.multiply(1.6D));
            Vec3 first = CueKit.side(look);
            Vec3 second = look.cross(first).normalize();
            Vec3 stop = k.anchor().add(look.multiply(0.7D));
            for (int mote = 0; mote < 6; mote++) {
                double angle = Math.PI * 2.0D * mote / 6.0D;
                Vec3 at = ring.add(first.multiply(Math.cos(angle) * 0.6D)).add(second.multiply(Math.sin(angle) * 0.6D));
                k.point(k.brush("ward_glyph").tint(BlockingCues.WARD), at, stop.subtract(at).multiply(1.0D / 6.0D));
            }
            k.sound("minecraft:block.amethyst_block.resonate", 0.3D, 1.8D);
        }
    }

    /** The reflected shot jumps to the next target as a kinked bead of light and strikes with a spark burst. */
    private static void ricochet(CueKit k) {
        Vec3 to = k.vector("to", k.anchor());
        Vec3 along = to.subtract(k.anchor());
        Vec3 kink = CueKit.side(along).multiply(0.2D);
        for (int leg = 0; leg < 4; leg++) {
            Vec3 from = k.anchor().add(along.multiply(leg / 4.0D)).add(kink.multiply(leg == 0 ? 0.0D : leg % 2 == 0 ? 1.0D : -1.0D));
            Vec3 next = k.anchor().add(along.multiply((leg + 1) / 4.0D)).add(kink.multiply(leg == 3 ? 0.0D : leg % 2 == 0 ? -1.0D : 1.0D));
            GearMeshes.streak(k, leg, GearMeshes.STRAND, 0xF4F8FF, from, next, 0.05D, leg, 6);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.chain.hit", 0.5D, 1.5D);
        }
        if (k.at(4)) {
            k.cone(k.brush("guard_spark").tint(BlockingCues.GUARD), to, along, 35.0D, 6, 0.15D, 0.3D);
            k.sound("minecraft:entity.arrow.hit", 0.6D, 1.4D);
        }
    }

    /** Pushing off for cover: dust kicked back from the feet and streaks trailing the dash. */
    private static void coverDash(CueKit k) {
        Vec3 dash = direction(k);
        GearMeshes.slash(k, 0, 0xE0D8C8, k.at(0.0D, 0.05D, 0.0D), Vec3.UP, dash.multiply(-1.0D), 0.6D, 90.0D, 30.0D, 0, 7);
        if (k.at(0)) {
            k.cone(k.brush("gust"), k.at(0.0D, 0.1D, 0.0D), dash.multiply(-1.0D).add(0.0D, 0.3D, 0.0D), 35.0D, 5, 0.1D, 0.2D);
            k.sound("minecraft:item.shield.block", 0.7D, 1.4D);
        }
    }

    /** Two fractures travel outward across the face of the block behind the target. */
    static void wallSlam(CueKit k) {
        if (k.at(0)) k.sound("minecraft:block.deepslate.break", .58, .74);
        Vec3 side = CueKit.side(level(k));
        double fade = Math.min(1, (9 - k.age()) / 5.0);
        double spread = Math.min(1, (k.age() + 1) * .32);
        Vec3 seam = Vec3.ZERO;
        MeshArt.taper(k, 0, 0xF7D79A, .055, fade,
                seam, seam.add(side.multiply(-.14)).add(0, -.13, 0),
                seam.add(side.multiply(-.31)).add(0, -.09, 0),
                seam.add(side.multiply(-.48 * spread)).add(0, -.56 * spread, 0));
        MeshArt.taper(k, 1, 0xD8D4C6, .043, fade,
                seam, seam.add(side.multiply(.22)).add(0, .12, 0),
                seam.add(side.multiply(.17)).add(0, .21, 0),
                seam.add(side.multiply(.56 * spread)).add(0, .28 * spread, 0));
    }

    /** Two low skips of loose ground thrown beyond the point of contact. */
    static void sandBurst(CueKit k) {
        Vec3 forward = level(k);
        Vec3 ground = new Vec3(0, -.42, 0);
        Id block = k.id("block", Id.minecraft("sand"));
        if (k.at(0)) {
            k.cone(k.block(block), k.anchor().add(ground), forward.add(0, .65, 0).normalize(), 38, 5, .12, .24);
            k.sound("minecraft:block.sand.break", .65, .88);
        }
        double reach = Math.clamp(k.number("radius", 2) * .65, .65, 2);
        for (int i = 0; i < 2; i++) {
            double time = (k.age() - i * 2) / 8.0;
            if (time < 0 || time >= 1) continue;
            Vec3 travel = forward.multiply(reach * (1 - .38 * i)).add(CueKit.side(forward).multiply(i == 0 ? .52 : -.68));
            Vec3[] path = new Vec3[6];
            for (int j = 0; j < path.length; j++) {
                double t = Math.max(0, time + .18 - .08 * (5 - j));
                path[j] = ground.add(travel.multiply(t)).add(0, Math.max(0, t * (1 - t)) * (i == 0 ? .96 : 1.8), 0);
            }
            MeshArt.taper(k, i, i == 0 ? 0xD6AF71 : 0xF5E1A2, .072, .8 * (1 - time), path);
        }
    }

    /** Shared draught: bubbles in the shared effects' colour wind up the ally and pop at the top. */
    private static void draughtShare(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.brewing_stand.brew", 0.4D, 1.6D);
        }
        if (k.at(10)) {
            k.sound("minecraft:block.bubble_column.bubble_pop", 0.5D, 1.2D);
        }
    }

    /** A coil sprung at the feet against the hop, with a puff ring. */
    private static void hopSpring(CueKit k) {
        Vec3 back = direction(k);
        double share = GearMeshes.window(k, 0, 8);
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, 0xA8E890, k.at(0.0D, 0.1D, 0.0D), back.multiply(-1.0D).add(0.0D, 0.4D, 0.0D), 0.2D,
                0.5D * (1.0D - 0.5D * share), share * 3.0D, GearMeshes.flare(share));
        GearMeshes.shock(k, 1, GearMeshes.SHOCK, 0xF0F0F0, k.anchor(), 0.15D, 0.6D, 0, 8);
        if (k.at(0)) {
            k.sound("minecraft:block.piston.extend", 0.3D, 1.8D);
        }
    }

    /** A loose end catches the ankle. A shorter length pulls taut across it a beat later. */
    static void snare(CueKit k) {
        if (k.at(0)) k.sound("minecraft:block.tripwire.click_on", .62, .8);
        if (k.at(6)) k.sound("minecraft:block.tripwire.attach", .48, 1.16);
        Vec3 forward = level(k);
        Vec3 side = CueKit.side(forward);
        Vec3 ankle = new Vec3(0, .32, 0).subtract(forward.multiply(.36));
        double pull = Math.min(1, k.age() / 6.0);
        double slack = (1 - pull) * (1 - pull);
        double fade = Math.min(1, (11 - k.age()) / 4.0);
        MeshArt.taper(k, 0, 0xE7BF80, .068, fade,
                ankle.add(side.multiply(-.83)).add(0, -.27, 0),
                ankle.add(side.multiply(-.44)).add(0, -.16 + .48 * slack, 0),
                ankle.add(forward.multiply(-.18 * slack)),
                ankle.add(side.multiply(.32)).add(0, .14 + .22 * slack, 0),
                ankle.add(side.multiply(.42 + .4 * slack)).add(forward.multiply(.48)).add(0, .1, 0));
        if (k.age() >= 2) {
            MeshArt.taper(k, 1, 0xAB7242, .063, fade,
                    ankle.add(side.multiply(.67)).add(0, -.28, 0),
                    ankle.add(side.multiply(.21)).add(0, -.09, 0),
                    ankle.subtract(forward.multiply(.05)),
                    ankle.add(side.multiply(-.34)).add(0, .21 + .38 * slack, 0),
                    ankle.add(side.multiply(-.39)).add(forward.multiply(.4)).add(0, .14, 0));
        }
    }

    /** The caught potion drains from the shield face into the player in a narrowing swirl. */
    private static void splashDrain(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.5D, 1.2D);
        }
        if (k.at(8)) {
            k.sound("minecraft:entity.generic.drink", 0.4D, 1.3D);
        }
    }

    /** Cleave carried through: a sweep arc swung across each struck mob, chips falling from its far edge. */
    private static void cleaveArc(CueKit k) {
        Vec3 swing = direction(k);
        GearMeshes.slash(k, 0, BlockingCues.STEEL.packed(), k.anchor().subtract(swing.multiply(0.5D)), GearMeshes.lean(swing, 20.0D), swing, 0.8D,
                90.0D, 90.0D, 0, 6);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.6D, 1.1D);
        }
        if (k.at(2)) {
            k.cone(k.brush("woodchip"), k.anchor(), swing, 40.0D, 3, 0.08D, 0.15D);
        }
    }

    /** Sundered armor: sparks off the face the guard struck and steel flakes peeling down the attacker. */
    private static void sunder(CueKit k) {
        Vec3 push = direction(k);
        if (k.at(0)) {
            k.cone(k.brush("steel_spark").tint(BlockingCues.STEEL), k.anchor().subtract(push.multiply(0.3D)), push.multiply(-1.0D), 35.0D, 6, 0.15D, 0.3D);
            k.sound("minecraft:item.axe.strip", 0.5D, 0.8D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.item.break", 0.3D, 1.4D);
        }
    }

    /** Study glyphs circle above the attacker's head like notes being taken, then lift away. */
    private static void studyGlyph(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.4D, 1.2D);
        }
        if (k.at(12)) {
            k.cone(k.brush("glyph", "minecraft:enchant").tint(BlockingCues.ENCHANT), k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 20.0D, 3, 0.08D, 0.14D);
        }
    }

    /** A crooked black shoot forks at the ribs. The tip droops and crumbles first. */
    static void witherBash(CueKit k) {
        if (k.at(0)) k.sound("minecraft:entity.wither.ambient", .14, 1.4);
        Vec3 forward = level(k);
        Vec3 side = CueKit.side(forward);
        double height = Math.clamp(k.number("height", 1.8), .45, 2.5);
        Vec3 stem = new Vec3(0, height * .38, 0).subtract(forward.multiply(.39));
        double rise = Math.min(1, (k.age() + 1) / 7.0);
        double wilt = Math.max(0, (k.age() - 7) / 8.0);
        Vec3 fork = stem.add(0, .23 * height * rise, 0).add(side.multiply(-.16));
        MeshArt.taper(k, 0, 0x241B2B, .102, 1 - wilt,
                stem.add(side.multiply(.36)), stem.add(0, -.08, 0), fork,
                fork.add(side.multiply(.17)).add(0, .13 * height * rise, 0),
                fork.add(side.multiply(.44)).add(0, .23 * height * rise - .25 * wilt, 0),
                fork.add(side.multiply(.57)).add(0, .14 * height * rise - .48 * wilt, 0));
        if (k.age() >= 3) {
            MeshArt.taper(k, 1, 0x513855, .064, 1 - wilt * 1.5,
                    fork, fork.add(side.multiply(-.21)).add(0, .04, 0),
                    fork.add(side.multiply(-.33)).add(0, .18 * rise, 0),
                    fork.add(side.multiply(-.27)).add(0, .37 * rise - wilt * .46, 0));
        }
    }

    private static Vec3 notch(Vec3 face, Vec3 facing, int index, int slots) {
        Vec3 side = CueKit.side(facing);
        double angle = Math.toRadians(slots <= 1 ? 90.0D : 160.0D - 140.0D * index / (slots - 1));
        return face.add(side.multiply(Math.cos(angle) * 0.3D)).add(0.0D, Math.sin(angle) * 0.3D - 0.1D, 0.0D);
    }

    /** A point {@code dy} above the feet of a player whose cue is anchored at the chest. */
    private static Vec3 feet(CueKit k, double dy) {
        return k.at(0.0D, dy - 1.0D, 0.0D);
    }

    /** Vector argument {@code direction} as a unit, else the cue's look. */
    private static Vec3 direction(CueKit k) {
        Vec3 direction = k.vector("direction", null);
        if (direction != null && direction.lengthSquared() > 1.0E-6D) {
            return direction.normalize();
        }
        return k.look();
    }

    /** The level look of the cue, else its heading. */
    private static Vec3 level(CueKit k) {
        Vec3 look = CueKit.flat(direction(k));
        return look.lengthSquared() > 1.0E-6D ? look.normalize() : k.heading();
    }
}
