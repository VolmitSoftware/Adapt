package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's secondary cues: hit sparks, procs, crafting flourishes and the pair mutations' touches. */
final class BlockingHitCues {
    private static final Rgb PALE = new Rgb(228, 234, 246);
    private static final Rgb FOG = new Rgb(120, 122, 128);
    private static final Id GLASS_TEXTURE = TradeArt.blockTexture(Id.minecraft("glass"));
    private static final Id DRAPE = Shells.texture("veil");
    private static final int SNARE_TICKS = 16;
    /** The holder's last eased ghost board fill, so a refill rises instead of jumping. Only this client's player draws one. */
    private static volatile GhostFill lastGhostFill;

    private record GhostFill(int entityId, double fill) {
    }

    private BlockingHitCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hard_parry", 1, BlockingHitCues::hardParry);
        cues.cue("soften", 10, BlockingHitCues::soften);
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
        cues.cue("ghost_fill", 1, BlockingHitCues::ghostFill);
        cues.cue("held_shot", 9, BlockingHitCues::heldShot);
        cues.cue("marrow_rim", 12, BlockingHitCues::marrowRim);
        cues.cue("hunker", 1, BlockingHitCues::hunker);
        cues.cue("ricochet", 10, BlockingHitCues::ricochet);
        cues.cue("snare", SNARE_TICKS, BlockingHitCues::snare);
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

    /**
     * A softened arrow: the blue-glass ward on the shield face flexes back and three slate chips spill off its lower rim;
     * in first person only a small flex at the shield's place low on the screen.
     */
    static void soften(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.75D, 0.75D);
            k.sound("minecraft:block.wool.fall", 0.4D, 1.2D);
        }
        Vec3 facing = level(k);
        boolean firstPerson = k.firstPersonActor();
        Vec3 point = firstPerson ? BlockingCues.lowHand(k) : BlockingCues.shieldPoint(k, facing);
        double flex = k.age() <= 3 ? 0.06D * Math.sin(k.age() * Math.PI / 3.0D) : 0.0D;
        GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, point.subtract(facing.multiply(flex)), facing, 0.0D,
                firstPerson ? 0.15D : 0.4D, 0.0D, 0.5D * k.envelope(1, 4));
        if (!firstPerson && k.age() >= 1) {
            Vec3 rim = point.add(0.0D, -0.38D, 0.0D);
            TradeArt.chipsOut(k, 1, rim, facing.add(0.0D, 0.6D, 0.0D), BlockingCues.SLATE_BLOCK,
                    TradeArt.Chips.settle(3, 0.06D, 0.04D, k.ground().y()).size(0.06D, 0.08D), k.age() - 1, 9);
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

    /**
     * Crafting at the table, heard through the open GUI: metal horse armour rings two anvil strikes and its metal's
     * equip sound, leather armour a strap and a stitch; a saddle buckles as before.
     */
    static void harnessCraft(CueKit k) {
        if (!k.flag("horse")) {
            if (k.at(0)) {
                k.sound("minecraft:entity.horse.saddle", 0.7D, 1.0D);
            }
            if (k.at(8)) {
                k.sound("minecraft:item.armor.equip_leather", 0.4D, 1.2D);
            }
            return;
        }
        String equip = metalEquip(k.id("result", null));
        if (equip == null) {
            if (k.at(0)) {
                k.sound("minecraft:item.armor.equip_leather", 0.6D, 1.0D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.wool.place", 0.4D, 1.1D);
            }
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.use", 0.4D, 1.1D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.anvil.use", 0.35D, 1.2D);
        }
        if (k.at(8)) {
            k.sound(equip, 0.6D, 1.0D);
        }
    }

    /** The equip sound of a crafted metal horse armour, or null for leather and anything else. */
    static String metalEquip(Id result) {
        if (result == null) {
            return null;
        }
        return switch (result.path()) {
            case "iron_horse_armor" -> "minecraft:item.armor.equip_iron";
            case "golden_horse_armor" -> "minecraft:item.armor.equip_gold";
            case "diamond_horse_armor" -> "minecraft:item.armor.equip_diamond";
            default -> null;
        };
    }

    /** A basic shield sounds of wood and wool set together; a netherite reinforcement of a low anvil and netherite plate. */
    static void shieldCraft(CueKit k) {
        if (k.flag("netherite")) {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.use", 0.5D, 0.7D);
            }
            if (k.at(4)) {
                k.sound("minecraft:block.anvil.use", 0.4D, 0.75D);
            }
            if (k.at(8)) {
                k.sound("minecraft:item.armor.equip_netherite", 0.7D, 0.9D);
            }
            return;
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.5D, 1.1D);
        }
        if (k.at(4)) {
            k.sound("minecraft:block.wool.place", 0.5D, 1.0D);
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

    /**
     * Ghost Board, drawn only for its holder: a faint glass board on the shield face whose frosted fill rises toward the
     * buffer's {@code fill}. One attached run lasts the whole blocking spell; it fades in once and out when it ends.
     */
    static void ghostFill(CueKit k) {
        if (!k.followsSelf()) {
            return;
        }
        double target = Math.max(0.0D, Math.min(1.0D, k.number("fill", 0.0D)));
        GhostFill last = lastGhostFill;
        double fill = k.age() == 0 || last == null || last.entityId() != k.entityId() ? target : last.fill() + (target - last.fill()) / 6.0D;
        lastGhostFill = new GhostFill(k.entityId(), fill);
        double alpha = Math.min(1.0D, (k.age() + 1) / 6.0D);
        Vec3 facing = level(k);
        Vec3 board = BlockingCues.guardPoint(k, facing).add(facing.multiply(0.05D));
        Vec3 across = CueKit.side(facing);
        k.mesh(0, WorldMeshes.card(GLASS_TEXTURE, board, new double[]{0.16D, 0.16D}, new double[]{0.21D, -0.21D}).across(across)
                .alpha(0.25D * alpha));
        double height = 0.4D * fill;
        if (height > 0.005D) {
            Vec3 base = board.add(facing.multiply(0.01D)).add(0.0D, -0.2D, 0.0D);
            k.mesh(1, WorldMeshes.card(DRAPE, base, new double[]{0.15D, 0.15D}, new double[]{height, 0.0D}).across(across)
                    .tint(SkillMaterial.STEALTH_WOOL.packed()).alpha(0.3D * alpha));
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

    /** A bone presses into the shield's lower rim with a dry knock; an ivory chip breaks off and falls with a blood drop. */
    static void marrowRim(CueKit k) {
        Vec3 facing = level(k);
        boolean firstPerson = k.firstPersonActor();
        Vec3 point = firstPerson ? BlockingCues.innerRim(k) : BlockingCues.shieldPoint(k, facing);
        double scale = firstPerson ? 0.4D : 1.0D;
        Vec3 side = CueKit.side(facing);
        Quat along = DisplayRig.basis(side, Vec3.UP, side.cross(Vec3.UP).normalize());
        BlockingCues.Press press = BlockingCues.rimPress(k, point, scale);
        int ivory = SkillMaterial.TRAGOUL_IVORY.packed();
        if (press != null && press.size() > 0.0D) {
            double s = press.size();
            k.mesh(0, WorldMeshes.box(press.at(), new Transform(Vec3.ZERO, along, new Vec3(0.32D * s, 0.07D * s, 0.07D * s), Quat.IDENTITY))
                    .tint(ivory));
            for (int end = -1; end <= 1; end += 2) {
                k.mesh(end < 0 ? 1 : 2, WorldMeshes.box(press.at().add(side.multiply(end * 0.16D * s)),
                        new Transform(Vec3.ZERO, along, new Vec3(0.1D * s, 0.1D * s, 0.1D * s), Quat.IDENTITY)).tint(ivory));
            }
        }
        Vec3 rim = point.add(0.0D, -BlockingCues.RIM_OUTER * scale, 0.0D);
        if (k.at(3)) {
            k.sound("minecraft:block.bone_block.hit", 0.6D, 1.0D);
        }
        if (k.age() >= 3) {
            double floor = k.ground().y();
            TradeArt.chipsOut(k, 3, rim, facing, Id.minecraft("bone_block"),
                    TradeArt.Chips.settle(1, 0.03D, 0.02D, floor).size(0.06D, 0.06D).tint(ivory), k.age() - 3, 9);
            if (!firstPerson) {
                double t = k.age() - 3;
                double y = Math.max(floor, rim.y() - 0.5D * 0.045D * t * t);
                Vec3 tip = new Vec3(rim.x(), y, rim.z()).add(facing.multiply(0.02D));
                double alpha = y <= floor ? Math.max(0.0D, 1.0D - (t - 4.0D) / 4.0D) : 1.0D;
                if (alpha > 0.0D) {
                    k.mesh(4, WorldMeshes.lathe(DRAPE, tip, new double[]{0.0D, 0.02D, 0.012D, 0.0D}, new double[]{0.0D, 0.015D, 0.04D, 0.07D})
                            .segments(8).tint(SkillMaterial.TRAGOUL_BLOOD.packed()).alpha(alpha));
                }
            }
        }
    }

    /** A low skirt of dust drawn in round the crouched player. */
    private static void hunker(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.gravel.step", 0.4D, 0.6D);
        }
    }

    /** The sent-back Stormshot arrow jumps to the next target as a kinked blue bead of light and strikes with a spark burst. */
    private static void ricochet(CueKit k) {
        Vec3 to = k.vector("to", k.anchor());
        Vec3 along = to.subtract(k.anchor());
        Vec3 kink = CueKit.side(along).multiply(0.2D);
        for (int leg = 0; leg < 4; leg++) {
            Vec3 from = k.anchor().add(along.multiply(leg / 4.0D)).add(kink.multiply(leg == 0 ? 0.0D : leg % 2 == 0 ? 1.0D : -1.0D));
            Vec3 next = k.anchor().add(along.multiply((leg + 1) / 4.0D)).add(kink.multiply(leg == 3 ? 0.0D : leg % 2 == 0 ? -1.0D : 1.0D));
            GearMeshes.streak(k, leg, GearMeshes.STRAND, BlockingCues.GUARD.packed(), from, next, 0.07D, leg, 6);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.chain.hit", 0.5D, 1.5D);
            k.sound("minecraft:item.trident.thunder", 0.2D, 1.6D);
        }
        if (k.at(4)) {
            k.cone(k.brush("guard_spark").tint(BlockingCues.GUARD), to, along, 35.0D, 6, 0.15D, 0.3D);
            k.sound("minecraft:entity.arrow.hit", 0.6D, 1.4D);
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

    /** A loose end catches the ankle. A shorter length pulls taut across it a beat later. */
    static void snare(CueKit k) {
        if (k.at(0)) k.sound("minecraft:entity.leash_knot.place", .62, .9);
        if (k.at(6)) k.sound("minecraft:block.note_block.basedrum", .5, .6);
        Vec3 forward = level(k);
        Vec3 side = CueKit.side(forward);
        Vec3 ankle = new Vec3(0, .32, 0).subtract(forward.multiply(.36));
        double pull = Math.min(1, k.age() / 6.0);
        double slack = (1 - pull) * (1 - pull);
        double fade = Math.min(1, (SNARE_TICKS - 1 - k.age()) / 4.0);
        MeshArt.taper(k, 0, 0xE7BF80, .12, fade,
                ankle.add(side.multiply(-.83)).add(0, -.27, 0),
                ankle.add(side.multiply(-.44)).add(0, -.16 + .48 * slack, 0),
                ankle.add(forward.multiply(-.18 * slack)),
                ankle.add(side.multiply(.32)).add(0, .14 + .22 * slack, 0),
                ankle.add(side.multiply(.42 + .4 * slack)).add(forward.multiply(.48)).add(0, .1, 0));
        if (k.age() >= 2) {
            MeshArt.taper(k, 1, 0xAB7242, .11, fade,
                    ankle.add(side.multiply(.67)).add(0, -.28, 0),
                    ankle.add(side.multiply(.21)).add(0, -.09, 0),
                    ankle.subtract(forward.multiply(.05)),
                    ankle.add(side.multiply(-.34)).add(0, .21 + .38 * slack, 0),
                    ankle.add(side.multiply(-.39)).add(forward.multiply(.4)).add(0, .14, 0));
        }
    }

    /** The caught potion drains from the shield face into the player in a narrowing swirl. */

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
