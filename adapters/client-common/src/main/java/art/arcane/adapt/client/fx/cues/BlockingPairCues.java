package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Blocking's mutation pair cues: the blocker's shield working with another skill's tool, beast or trick. */
final class BlockingPairCues {
    private static final Id CRACK = Shells.texture("crack");
    private static final Id LINE = Shells.texture("line");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);

    private BlockingPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("iron_counter", 12, BlockingPairCues::ironCounter);
        cues.cue("anvil_throw", 12, BlockingPairCues::anvilThrow);
        cues.cue("pet_interpose", 10, BlockingPairCues::petInterpose);
        cues.cue("pack_counter", 10, BlockingPairCues::packCounter);
        cues.timed("hive_guard", 10, BlockingPairCues::hiveGuard);
        cues.timed("overvault", 14, BlockingPairCues::overvault);
        cues.cue("overvault_land", 8, BlockingPairCues::overvaultLand);
        cues.cue("overvault_ready", 1, BlockingPairCues::overvaultReady);
        cues.cue("guarded_stride", 8, BlockingPairCues::guardedStride);
        cues.timed("linebreaker", 10, BlockingPairCues::linebreaker);
        cues.cue("linebreaker_hit", 8, BlockingPairCues::linebreakerHit);
        cues.cue("redoubt", 12, BlockingPairCues::redoubt);
        cues.cue("redoubt_fold", 10, BlockingPairCues::redoubtFold);
        cues.cue("mortar_bash", 10, BlockingPairCues::mortarBash);
        cues.cue("warden_shimmer", 10, BlockingPairCues::wardenShimmer);
        cues.cue("guard_split", 10, BlockingPairCues::guardSplit);
        cues.cue("guard_felled", 10, BlockingPairCues::guardFelled);
        cues.cue("felling_bash", 14, BlockingPairCues::fellingBash);
        cues.cue("heartwood_bark", 8, BlockingPairCues::heartwoodBark);
        cues.cue("heartwood_harden", 12, BlockingPairCues::heartwoodHarden);
    }

    /**
     * Redoubt, anchored on the foot of one parapet column the tick it is laid: the column's block throws chips up the
     * wall, a chalk line of dust climbs it, and the first column also rings the shield once.
     */
    static void redoubt(CueKit k) {
        Id block = k.id("block", BlockingCues.SLATE_BLOCK);
        int rows = Math.max(1, k.integer("rows", 2));
        Vec3 foot = k.at(0.0D, 0.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.place", 0.7D, 0.9D);
            if (!k.flag("repeat")) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.2D);
            }
            k.line(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), foot.add(0.0D, 0.1D, 0.0D), foot.add(0.0D, rows, 0.0D), 6 * rows,
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
        TradeArt.chipsOut(k, 0, foot.add(0.0D, rows * 0.5D, 0.0D), new Vec3(0.0D, 1.0D, 0.0D), block,
                TradeArt.Chips.settle(3, 0.08D, 0.1D, k.ground().y()).size(0.06D, 0.09D), k.age(), 10);
    }

    /** Redoubt folding: a soft stone break and a handful of chips falling from the block as it leaves. */
    static void redoubtFold(CueKit k) {
        Id block = k.id("block", BlockingCues.SLATE_BLOCK);
        Vec3 at = k.at(0.0D, 0.5D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.stone.break", 0.35D, 1.2D);
            k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.6F), at, 3, 0.25D, 0.02D);
        }
        TradeArt.chipsOut(k, 0, at, new Vec3(0.0D, 0.6D, 0.0D), block,
                TradeArt.Chips.settle(2, 0.05D, 0.02D, k.ground().y()).size(0.06D, 0.09D), k.age(), 8);
    }

    /**
     * Mortar Bash, anchored on the slammed target: a ring of block chips thuds out from the contact along the push,
     * a puff of white mortar dust follows, and the shield rings once.
     */
    static void mortarBash(CueKit k) {
        Id block = k.id("block", BlockingCues.SLATE_BLOCK);
        Vec3 push = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 contact = k.at(0.0D, 0.9D, 0.0D).add(push.multiply(0.4D));
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.0D);
            k.sound("minecraft:block.stone.place", 0.7D, 0.8D);
            k.ring(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), contact, 0.5D, 10, 0.12D, 0.01D);
            k.scatter(k.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), contact, 5, 0.2D, 0.03D);
        }
        TradeArt.chipsOut(k, 0, contact, push.add(0.0D, 0.4D, 0.0D), block,
                TradeArt.Chips.settle(5, 0.1D, 0.05D, k.ground().y()).size(0.06D, 0.1D), k.age(), 10);
    }

    /**
     * Splitting Guard, on the attacker's chest the tick a blocked hit splits its armor: wood chips and iron flakes burst
     * back along the blow, a parry throwing twice as many, to a low axe scrape.
     */
    static void guardSplit(CueKit k) {
        Vec3 back = BlockingCues.unitLevel(k.vector("direction", null), k.heading()).multiply(-1.0D);
        boolean parry = k.flag("parry");
        Vec3 chest = k.at(0.0D, 0.2D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.axe.strip", 0.4D, 0.8D);
            if (parry) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.3D);
            }
        }
        int count = parry ? 6 : 3;
        TradeArt.chipsOut(k, 0, chest, back.add(0.0D, 0.3D, 0.0D), Id.minecraft("oak_planks"),
                TradeArt.Chips.thrown(count, 0.12D).size(0.05D, 0.09D), k.age(), 8);
        TradeArt.chipsOut(k, 12, chest, back.add(0.0D, 0.3D, 0.0D), Id.minecraft("iron_block"),
                TradeArt.Chips.thrown(count, 0.14D).size(0.04D, 0.07D), k.age(), 8);
    }

    /** Splitting Guard's cashing swing, on the struck target: iron flakes burst from the split plates and the shield breaks low. */
    static void guardFelled(CueKit k) {
        Vec3 push = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 chest = k.at(0.0D, 0.3D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.break", 0.7D, 0.6D);
            k.ring(k.dust(SkillMaterial.AXES_STEEL, 0.7F), chest, 0.5D, 10, 0.1D, 0.01D);
        }
        TradeArt.chipsOut(k, 0, chest, push.add(0.0D, 0.4D, 0.0D), Id.minecraft("iron_block"),
                TradeArt.Chips.thrown(8, 0.16D).size(0.05D, 0.1D), k.age(), 10);
    }

    /**
     * Felling Bash, on the bashed target and running down the line: the first thud rings the shield, then bark chips
     * and a dust line race down the corridor one block per tick as each creature in it is struck, to a crack of timber.
     */
    static void fellingBash(CueKit k) {
        Vec3 along = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        double length = Math.max(1.0D, k.number("length", 5.0D));
        Vec3 from = k.at(0.0D, 0.15D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.6D, 1.0D);
            k.sound("minecraft:entity.zombie.break_wooden_door", 0.3D, 1.3D);
            k.sound("minecraft:block.wood.break", 0.6D, 0.9D);
            k.line(k.dust(SkillMaterial.AXES_BARK, 0.7F), from, from.add(along.multiply(length)), (int) (length * 3.0D),
                    new Vec3(0.0D, 0.02D, 0.0D));
        }
        Id log = k.id("block", Id.minecraft("oak_log"));
        for (int step = 0; step < (int) length; step++) {
            int local = k.age() - step;
            if (local >= 0 && local < 8) {
                TradeArt.chipsOut(k, 10 + step * 6, from.add(along.multiply(step + 0.5D)), along.add(0.0D, 0.6D, 0.0D), log,
                        TradeArt.Chips.settle(3, 0.1D, 0.05D, k.ground().y()).size(0.05D, 0.09D), local, 8);
            }
        }
    }

    /** Heartwood's growing bark, on the player: bark chips cling to the shield side and a soft wood thud sounds. */
    static void heartwoodBark(CueKit k) {
        Vec3 hand = k.handPoint(false);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.4D, 0.8D);
            k.scatter(k.dust(SkillMaterial.AXES_BARK, 0.6F), hand, 2 + Math.min(4, k.integer("stacks", 1)), 0.15D, 0.005D);
        }
        TradeArt.chipsOut(k, 0, hand, new Vec3(0.0D, 0.5D, 0.0D), Id.minecraft("oak_log"),
                TradeArt.Chips.settle(2, 0.04D, 0.03D, k.ground().y()).size(0.04D, 0.07D), k.age(), 8);
    }

    /** Heartwood hardening, on the player: the bark breaks away with a wood crack and golden flecks rise as the hearts form. */
    static void heartwoodHarden(CueKit k) {
        Vec3 chest = k.at(0.0D, 1.0D, 0.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.7D, 0.9D);
            k.ring(k.dust(SkillMaterial.AXES_AMBER, 0.7F), k.at(0.0D, 0.1D, 0.0D), 0.6D, 12, 0.05D, 0.05D);
            k.scatter(k.dust(SkillMaterial.AXES_AMBER, 0.6F), chest, 6, 0.4D, 0.03D);
        }
        TradeArt.chipsOut(k, 0, chest, null, Id.minecraft("oak_log"),
                TradeArt.Chips.settle(4 + Math.min(6, k.integer("stacks", 1)), 0.1D, 0.05D, k.ground().y()).size(0.05D, 0.09D), k.age(), 10);
    }

    /**
     * Warden of Works, over the placed blocks a blast was kept from: a shield-shaped face of pale glass flares above
     * them and fades, with white glass specks, and the shield sounds once softly.
     */
    static void wardenShimmer(CueKit k) {
        Vec3 over = k.at(0.0D, 0.6D, 0.0D);
        Vec3 facing = BlockingCues.unitLevel(k.vector("direction", null), NORTH);
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.4D, 1.4D);
            k.scatter(k.dust(SkillMaterial.BLOCKING_GLASS, 0.7F), over, 6, 0.4D, 0.01D);
        }
        GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, over, facing, 0.0D, BlockingCues.FACE_RADIUS * 1.6D, 0.0D,
                0.6D * k.envelope(3, 6));
    }

    /**
     * Overvault, on the vaulting player for the arc: the blue-glass ward flashes on the shield as the parry turns into
     * the jump, and three pale air streaks trail the body against its motion until the landing.
     */
    static void overvault(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.6D, 1.5D);
            k.sound("minecraft:entity.breeze.jump", 0.5D, 1.0D);
        }
        Vec3 dir = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        if (k.during(0, 3) && !k.firstPersonActor()) {
            GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, BlockingCues.shieldPoint(k, dir), dir, 0.0D,
                    BlockingCues.FACE_RADIUS, 0.0D, 0.6D * (1.0D - k.age() / 4.0D));
        }
        Vec3 motion = k.motion();
        Vec3 back = motion.lengthSquared() > 1.0E-4D ? motion.normalize().multiply(-1.0D) : dir.multiply(-1.0D);
        double fade = GearMeshes.life(k, 2, 4);
        for (int i = 0; i < 3; i++) {
            Vec3 from = k.at(0.0D, 0.4D + i * 0.55D, 0.0D).add(CueKit.side(dir).multiply((i - 1) * 0.2D));
            Vec3 to = from.add(back.multiply(0.7D + 0.25D * i));
            GearMeshes.strand(k, 1 + i, AgilityArt.STREAK, AgilityArt.AIR, from, to, 0.05D, 0.7D * fade * k.firstPersonFade(from),
                    k.age() * 0.2D);
        }
    }

    /** Overvault's landing behind the attacker: a leather dust ring blown out along the ground and a soft thump. */
    static void overvaultLand(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:block.wool.fall", 0.6D, 1.0D);
        }
        MotionArt.gust(k, 0, k.ground(), 0.2D, 0.8D, 0, 8, AgilityArt.LEATHER);
    }

    /** The crit an Overvault readied: a faint sweep glint that runs along the weapon every second until it is spent. */
    static void overvaultReady(CueKit k) {
        int into = k.age() % 20;
        if (into >= 8) {
            return;
        }
        double open = Math.sin(Math.PI * (into + 1) / 9.0D);
        Vec3 head = k.toolHead();
        k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), head, 0.16D * open, 0.16D * open).turn(into * 0.2D)
                .tint(AgilityArt.AIR).alpha(0.6D * open * k.firstPersonFade(head)));
    }

    /** Guarded Stride as the shield comes up: a leather scuff laid under the leading foot and a soft strap creak. */
    static void guardedStride(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_leather", 0.35D, 1.1D);
        }
        Vec3 ahead = k.heading();
        AgilityArt.scuff(k, 0, k.at(0.0D, 0.0D, 0.0D).add(ahead.multiply(0.3D)), ahead, 0.4D, 0.14D, 0.7D * GearMeshes.life(k, 1, 5));
    }

    /**
     * Linebreaker, on the charging player: white speed lines stream off the shield rim and a low dust wake of the floor
     * block is kicked up behind the feet every other tick.
     */
    static void linebreaker(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.armor.equip_iron", 0.7D, 0.9D);
        }
        Vec3 dir = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 rim = BlockingCues.guardPoint(k, dir);
        double fade = GearMeshes.life(k, 2, 4);
        for (int i = 0; i < 2; i++) {
            Vec3 from = rim.add(CueKit.side(dir).multiply((i == 0 ? -1.0D : 1.0D) * BlockingCues.RIM_OUTER));
            GearMeshes.strand(k, i, AgilityArt.STREAK, AgilityArt.AIR, from, from.subtract(dir.multiply(0.9D)), 0.04D,
                    0.8D * fade * k.firstPersonFade(from), k.age() * 0.3D);
        }
        if (k.every(2)) {
            AgilityArt.kick(k, k.id("floor", AgilityArt.STONE), k.ground(), dir.multiply(-1.0D), 0.9D, 0.3D, 0.2D, 8);
        }
    }

    /**
     * A creature Linebreaker struck: slate chips knocked off the shield rim at the contact, and the creature's feet
     * kicking a dust tongue along vector {@code direction}, the side it was shoved to.
     */
    static void linebreakerHit(CueKit k) {
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.7D, 1.0D);
            k.sound("minecraft:entity.player.attack.knockback", 0.6D, 1.0D);
        }
        Vec3 aside = BlockingCues.unitLevel(k.vector("direction", null), k.heading());
        Vec3 contact = k.at(0.0D, 0.9D, 0.0D).subtract(aside.multiply(0.3D));
        TradeArt.chipsOut(k, 0, contact, aside.add(0.0D, 0.5D, 0.0D), BlockingCues.SLATE_BLOCK,
                TradeArt.Chips.settle(3, 0.08D, 0.05D, k.ground().y()).size(0.06D, 0.09D), k.age(), 8);
        if (k.at(0)) {
            AgilityArt.kick(k, AgilityArt.STONE, k.ground(), aside, 0.7D, 0.25D, 0.15D, 8);
        }
    }

    /**
     * Iron Counter, anchored on the defender: the golem's chest rune lights while a riveted plate fist sized by
     * {@code pips} drives out of the defender's shield face into {@code target} over ticks 1 to 5, where it breaks
     * metal chips off and the golem's {@code body} sounds the blow. {@code tall} is the target's height.
     */
    static void ironCounter(CueKit k) {
        boolean firstPerson = k.firstPersonActor();
        Vec3 facing = BlockingCues.guardFacing(k);
        Vec3 shield = BlockingCues.guardPoint(k, facing);
        if (!k.flag("repeat")) {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 1.2D);
            }
            GearMeshes.face(k, 6, GearMeshes.WARD, BlockingCues.GLASS, shield.add(facing.multiply(0.06D)), facing, 0.0D,
                    firstPerson ? 0.15D : 0.35D, 0.0D, 0.6D * Math.max(0.0D, 1.0D - k.age() / 3.0D));
        }
        Vec3 golem = k.entity("golem");
        Vec3 target = k.entity("target");
        Body body = Body.of(k.id("body", null));
        Vec3 hit = target == null ? null : target.add(0.0D, k.number("tall", 1.9D) * 0.55D, 0.0D);
        if (golem != null) {
            Vec3 toward = BlockingCues.unitLevel((hit == null ? k.anchor() : hit).subtract(golem), NORTH);
            double rune = GearMeshes.window(k, 0, 7);
            if (rune >= 0.0D) {
                k.mesh(0, GolemArt.runeDisc(golem.add(0.0D, body.height() * 0.6D, 0.0D).add(toward.multiply(0.35D)), toward,
                        0.04D, 0.2D, k.age() * 0.2D, SkillMaterial.GOLEMANCY_RUNE.packed(), k.envelope(1, 4)));
            }
        }
        if (hit == null) {
            return;
        }
        Vec3 toward = hit.subtract(shield).lengthSquared() < 1.0E-6D ? facing : hit.subtract(shield).normalize();
        double edge = Math.min(0.5D, 0.3D + 0.04D * Math.max(0, k.integer("pips", 0)));
        double size = firstPerson ? (k.age() <= 5 ? 1.0D : 0.0D) : (k.age() <= 5 ? 1.0D : Math.max(0.0D, (8 - k.age()) / 3.0D));
        if (k.age() >= 1 && size > 0.0D) {
            double share = Math.min(1.0D, Shells.ease(k.age() / 5.0D));
            Vec3 at = lerp(shield, hit.subtract(toward.multiply(edge * 0.5D)), share);
            double fade = firstPerson ? k.nearCamera(at) : 1.0D;
            double s = edge * size * (firstPerson && k.age() == 5 ? 0.5D : 1.0D);
            if (fade > 0.0D) {
                Quat pose = facingQuat(toward);
                k.mesh(1, WorldMeshes.box(at, new Transform(Vec3.ZERO, pose, new Vec3(s, s, s), Quat.IDENTITY))
                        .tint(body.plate()).alpha(fade));
                Vec3 side = CueKit.side(toward);
                Vec3 up = side.cross(toward).normalize();
                for (int rivet = 0; rivet < 4; rivet++) {
                    double sx = (rivet % 2 == 0 ? -1.0D : 1.0D) * s * 0.35D;
                    double sy = (rivet < 2 ? -1.0D : 1.0D) * s * 0.35D;
                    Vec3 spot = at.add(toward.multiply(s * 0.5D)).add(side.multiply(sx)).add(up.multiply(sy));
                    k.mesh(2 + rivet, WorldMeshes.box(spot, new Transform(Vec3.ZERO, pose, new Vec3(0.05D, 0.05D, 0.02D), Quat.IDENTITY))
                            .tint(SkillMaterial.GOLEMANCY_COPPER.packed()).alpha(fade));
                }
                k.mesh(7, WorldMeshes.piece(at.add(toward.multiply(s * 0.51D)), FxPiece.SEAM,
                                new Transform(Vec3.ZERO, pose, new Vec3(s * 0.8D, 0.03D, 0.02D), Quat.IDENTITY))
                        .tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(fade));
            }
        }
        if (k.at(5)) {
            k.sound(body.impact(), hit, body.volume(), body.pitch());
        }
        if (k.age() >= 5 && k.firstPersonFade(hit) > 0.0D) {
            Vec3 floor = k.groundAt(hit);
            double floorY = floor == null ? target.y() : floor.y();
            Vec3 front = hit.subtract(toward.multiply(edge));
            TradeArt.chipsOut(k, 8, front, toward.multiply(-1.0D), body.chip(),
                    TradeArt.Chips.settle(3, 0.08D, 0.05D, floorY).size(0.06D, 0.09D), k.age() - 5, 7);
            TradeArt.chipsOut(k, 11, front, toward.multiply(-1.0D), Id.minecraft("copper_block"),
                    TradeArt.Chips.settle(2, 0.06D, 0.05D, floorY).size(0.03D, 0.05D), k.age() - 5, 7);
        }
    }

    /**
     * Anvil Throw, anchored on the thrown mob. The throw phase kicks a dust ring off the ground under it and lights the
     * golem's chest rune; the {@code slam} phase draws a crack over the ground from the golem to the mob, a dust trail along
     * the flight from {@code from}, and on tick 4 the slam lands in a low ring with chips of {@code ground}.
     */
    static void anvilThrow(CueKit k) {
        Vec3 golem = k.entity("golem");
        Body body = Body.of(k.id("body", null));
        Vec3 groundHere = k.ground();
        boolean slam = k.flag("slam");
        if (!slam) {
            double burst = GearMeshes.window(k, 0, 6);
            if (burst >= 0.0D) {
                double radius = 0.2D + 0.6D * Shells.ease(burst);
                k.mesh(3, WorldMeshes.disc(BlockingCues.EDGE_RING, groundHere.add(0.0D, 0.02D, 0.0D), radius * 0.8D, radius).segments(32)
                        .tint(SkillMaterial.GOLEMANCY_IRON.packed()).alpha(0.6D * (1.0D - burst)));
            }
            if (golem != null && k.age() <= 6) {
                Vec3 toward = BlockingCues.unitLevel(golem.subtract(k.anchor()), NORTH);
                k.mesh(0, GolemArt.runeDisc(golem.add(0.0D, body.height() * 0.6D, 0.0D).add(toward.multiply(-0.35D)), toward.multiply(-1.0D),
                        0.04D, 0.2D, k.age() * 0.2D, SkillMaterial.GOLEMANCY_RUNE.packed(), k.envelope(1, 4)));
            }
            if (k.at(0)) {
                k.sound(body.impact(), k.anchor(), body.volume() * 0.6D, 1.2D);
            }
            return;
        }
        Vec3 from = k.vector("from", null);
        if (from != null && k.age() <= 6) {
            double alpha = 0.7D * Math.max(0.0D, (7 - k.age()) / 7.0D);
            Vec3 start = from.add(0.0D, 0.9D, 0.0D);
            Vec3 end = k.anchor().add(0.0D, 0.9D, 0.0D);
            if (end.subtract(start).lengthSquared() > 0.04D) {
                GearMeshes.strand(k, 4, GearMeshes.STRAND, SkillMaterial.GOLEMANCY_IRON.packed(), start, end, 0.07D, alpha, 0.0D);
            }
        }
        if (golem != null) {
            Vec3 chest = golem.add(0.0D, body.height() * 0.6D, 0.0D);
            Vec3 toward = BlockingCues.unitLevel(k.anchor().subtract(golem), NORTH);
            if (k.age() <= 6) {
                k.mesh(0, GolemArt.runeDisc(chest.add(toward.multiply(0.35D)), toward, 0.04D, 0.2D, k.age() * 0.2D,
                        SkillMaterial.GOLEMANCY_RUNE.packed(), k.envelope(1, 4)));
            }
            Vec3 groundThere = k.groundAt(golem);
            if (groundThere != null && Math.abs(groundThere.y() - groundHere.y()) <= 1.0D) {
                double run = GearMeshes.window(k, 0, 5);
                double share = run >= 0.0D ? Shells.ease(run) : 1.0D;
                double alpha = k.age() <= 4 ? 0.85D : Math.max(0.0D, 0.85D * (10 - k.age()) / 6.0D);
                Vec3 span = groundHere.subtract(groundThere);
                double length = span.length() * share;
                if (length > 0.05D && alpha > 0.0D) {
                    Vec3 mid = groundThere.add(span.multiply(share * 0.5D)).add(0.0D, 0.01D, 0.0D);
                    k.mesh(1, WorldMeshes.card(CRACK, mid, new double[]{0.12D, 0.12D}, new double[]{length * 0.5D, -length * 0.5D})
                            .axis(toward).across(CueKit.side(toward)).tint(SkillMaterial.GOLEMANCY_IRON.packed()).alpha(alpha));
                    k.mesh(2, WorldMeshes.card(LINE, mid.add(0.0D, 0.005D, 0.0D), new double[]{0.02D, 0.02D},
                                    new double[]{length * 0.5D, -length * 0.5D}).axis(toward).across(CueKit.side(toward))
                            .tint(SkillMaterial.GOLEMANCY_RUNE.packed()).alpha(alpha * 0.8D));
                }
            }
        }
        double impact = GearMeshes.window(k, 4, 6);
        if (impact >= 0.0D) {
            double radius = 0.2D + 0.8D * Shells.ease(impact);
            k.mesh(3, WorldMeshes.disc(BlockingCues.EDGE_RING, groundHere.add(0.0D, 0.02D, 0.0D), radius * 0.8D, radius).segments(32)
                    .tint(SkillMaterial.GOLEMANCY_IRON.packed()).alpha(0.8D * (1.0D - impact)));
        }
        if (k.age() >= 4) {
            TradeArt.chipsOut(k, 4, groundHere, null, k.id("ground", Id.minecraft("dirt")),
                    TradeArt.Chips.settle(5, 0.08D, 0.08D, groundHere.y()).size(0.07D, 0.1D), k.age() - 4, 8);
        }
        if (k.at(4)) {
            k.sound(body.impact(), groundHere, body.volume(), 0.8D);
            k.sound(Id.minecraft("block.anvil.land"), groundHere, 0.3D, 1.4D);
        }
    }

    /**
     * Pet Interpose, anchored on the guard: a glass plate rimmed in slate stands on the flank of {@code pet} facing the
     * blow from {@code from}, takes it and shatters on tick 3, while a gold glint marks the guard's shield.
     */
    static void petInterpose(CueKit k) {
        Vec3 facing = BlockingCues.guardFacing(k);
        GearMeshes.glint(k, 0, SkillMaterial.TAMING_GOLD.packed(), BlockingCues.guardPoint(k, facing), 0.22D, 1, 5);
        Vec3 pet = k.entity("pet");
        if (pet == null) {
            return;
        }
        double tall = k.number("tall", 0.85D);
        double wide = k.number("wide", 0.6D);
        Vec3 from = k.vector("from", null);
        Vec3 threat = from == null ? BlockingCues.unitLevel(pet.subtract(k.anchor()), NORTH) : BlockingCues.unitLevel(from.subtract(pet), NORTH);
        Vec3 plate = pet.add(0.0D, tall * 0.5D, 0.0D).add(threat.multiply(wide * 0.5D + 0.1D));
        double radius = Math.max(0.25D, Math.min(0.45D, tall * 0.45D));
        if (k.age() <= 3) {
            double alpha = 0.75D * Math.min(1.0D, (k.age() + 1) / 2.0D);
            k.mesh(1, WorldMeshes.card(GearMeshes.WARD, plate, new double[]{radius, radius}, new double[]{radius, -radius})
                    .across(CueKit.side(threat)).tint(BlockingCues.GLASS).alpha(alpha));
            k.mesh(2, WorldMeshes.disc(BlockingCues.EDGE_RING, plate.add(threat.multiply(0.01D)), radius * 0.9D, radius).axis(threat)
                    .segments(24).tint(BlockingCues.SLATE).alpha(alpha));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("item.shield.block"), plate, 0.5D, 1.2D);
        }
        if (k.at(3)) {
            k.sound(Id.minecraft("block.glass.break"), plate, 0.4D, 1.4D);
        }
        if (k.age() >= 3) {
            Vec3 floor = k.groundAt(pet);
            TradeArt.chipsOut(k, 3, plate, threat, BlockingCues.GLASS_BLOCK,
                    TradeArt.Chips.settle(4, 0.06D, 0.04D, floor == null ? pet.y() : floor.y()).size(0.05D, 0.08D), k.age() - 3, 7);
        }
    }

    /**
     * Pack Counter, anchored on the pet: a ward lights on the pet's flank toward {@code target}, the pet's claws rake
     * across it, and on tick 4 a gold ring marks the blow landing, with the {@code species}'s angry voice.
     */
    static void packCounter(CueKit k) {
        Vec3 target = k.entity("target");
        double tall = k.number("tall", 0.85D);
        Vec3 toward = target == null ? BlockingCues.unitLevel(k.look(), NORTH) : BlockingCues.unitLevel(target.subtract(k.anchor()), NORTH);
        Vec3 flank = k.at(0.0D, tall * 0.5D, 0.0D).add(toward.multiply(0.4D));
        double ward = GearMeshes.window(k, 0, 4);
        if (ward >= 0.0D) {
            GearMeshes.face(k, 0, GearMeshes.WARD, BlockingCues.GLASS, flank, toward, 0.0D, Math.max(0.2D, tall * 0.35D), 0.0D,
                    0.7D * GearMeshes.flare(ward));
        }
        if (k.at(0)) {
            k.sound(Id.minecraft("item.shield.block"), flank, 0.4D, 1.5D);
            Id voice = angry(k.id("species", null));
            if (voice != null) {
                k.sound(voice, flank, 0.6D, 1.0D);
            }
        }
        if (target == null) {
            return;
        }
        Vec3 contact = target.add(0.0D, Math.min(1.0D, tall * 0.7D), 0.0D).subtract(toward.multiply(0.3D));
        GearMeshes.slash(k, 1, SkillMaterial.TAMING_HIDE.packed(), contact, CueKit.side(toward), toward, 0.45D, 70.0D, 90.0D, 1, 4);
        double ring = GearMeshes.window(k, 4, 5);
        if (ring >= 0.0D && k.firstPersonFade(contact) > 0.0D) {
            double radius = 0.15D + 0.4D * Shells.ease(ring);
            k.mesh(2, WorldMeshes.disc(BlockingCues.EDGE_RING, contact, radius * 0.8D, radius).axis(toward).segments(24)
                    .tint(SkillMaterial.TAMING_GOLD.packed()).alpha(0.8D * (1.0D - ring)));
        }
        if (k.at(4)) {
            k.sound(Id.minecraft("entity.player.attack.strong"), contact, 0.5D, 1.0D);
        }
    }

    /**
     * Hive Guard's release, anchored on the defender and lasting {@code ticks}: an amber bee bows out of the off-hand
     * shield rim and weaves to {@code target}, sinking in on the last tick with a puff of pollen. Silent; the real bee
     * and the server play the buzz and the sting.
     */
    static void hiveGuard(CueKit k) {
        Vec3 target = k.entity("target");
        Vec3 facing = BlockingCues.guardFacing(k);
        Vec3 start = k.firstPersonActor() ? k.at(0.0D, 1.2D, 0.0D).add(facing.multiply(CueKit.NEAR_CAMERA))
                : BlockingCues.shieldPoint(k, facing);
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), start, 3, 0.08D, 0.02D);
        }
        if (target == null) {
            return;
        }
        Vec3 hit = target.add(0.0D, 1.0D, 0.0D);
        int life = Math.max(1, k.lifetime());
        double share = Math.min(1.0D, (k.age() + 1.0D) / life);
        double offHand = k.handSide(false).dot(CueKit.side(BlockingCues.unitLevel(k.look(), NORTH))) >= 0.0D ? 1.0D : -1.0D;
        Vec3 line = hit.subtract(start);
        Vec3 bowSide = CueKit.side(BlockingCues.unitLevel(line, facing)).multiply(offHand);
        Vec3 at = start.add(line.multiply(share)).add(bowSide.multiply(0.6D * Math.sin(Math.PI * share)))
                .add(0.0D, 0.05D * Math.sin(k.age() * 1.7D), 0.0D);
        Vec3 next = start.add(line.multiply(Math.min(1.0D, share + 0.1D))).add(bowSide.multiply(0.6D * Math.sin(Math.PI * Math.min(1.0D, share + 0.1D))));
        Vec3 heading = next.subtract(at).lengthSquared() < 1.0E-6D ? (line.lengthSquared() < 1.0E-6D ? facing : line.normalize())
                : next.subtract(at).normalize();
        double size = k.age() >= life - 1 ? 0.4D : 1.0D;
        double fade = k.nearCamera(at) * k.firstPersonFade(at);
        if (fade > 0.0D) {
            Quat pose = facingQuat(heading);
            k.mesh(0, WorldMeshes.box(at, new Transform(Vec3.ZERO, pose, new Vec3(0.05D * size, 0.05D * size, 0.14D * size), Quat.IDENTITY))
                    .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(fade));
            k.mesh(1, WorldMeshes.box(at.add(heading.multiply(0.09D * size)),
                            new Transform(Vec3.ZERO, pose, new Vec3(0.025D * size, 0.025D * size, 0.05D * size), Quat.IDENTITY))
                    .tint(0x1A1A1A).alpha(fade));
        }
        if (k.age() == life - 1) {
            k.scatter(k.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), hit, 3, 0.12D, 0.03D);
            k.scatter(k.dust(SkillMaterial.HERBALISM_LEAF, 0.5F), hit, 2, 0.12D, 0.03D);
        }
    }

    /** A wolf's growl or a cat's hiss for the pet's {@code species}; null for others. */
    static Id angry(Id species) {
        if (species == null) {
            return null;
        }
        return switch (species.path()) {
            case "wolf" -> Id.minecraft("entity.wolf.growl");
            case "cat", "ocelot" -> Id.minecraft("entity.cat.hiss");
            default -> null;
        };
    }

    /** A rotation that turns a box's z axis along {@code forward}. */
    private static Quat facingQuat(Vec3 forward) {
        Vec3 ahead = forward.lengthSquared() < 1.0E-6D ? NORTH : forward.normalize();
        Vec3 side = Math.abs(ahead.y()) > 0.999D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP.cross(ahead).normalize();
        Vec3 up = ahead.cross(side).normalize();
        return DisplayRig.basis(side, up, ahead);
    }

    private static Vec3 lerp(Vec3 from, Vec3 to, double share) {
        return from.add(to.subtract(from).multiply(share));
    }

    /** How a golem's body reads: its plate colour, the block its chips break from, and the sound its blows make. */
    private enum Body {
        IRON(SkillMaterial.GOLEMANCY_IRON.packed(), "iron_block", "entity.iron_golem.attack", 0.7D, 1.0D, 2.7D),
        COPPER(SkillMaterial.GOLEMANCY_COPPER.packed(), "copper_block", "block.copper.place", 0.8D, 0.8D, 1.0D),
        BONE(SkillMaterial.HUNTER_BONE.packed(), "bone_block", "block.bone_block.break", 0.7D, 0.9D, 2.0D),
        FROST(0xD8F0FF, "packed_ice", "block.powder_snow.break", 0.8D, 0.9D, 1.9D);

        private final int plate;
        private final Id chip;
        private final Id impact;
        private final double volume;
        private final double pitch;
        private final double height;

        Body(int plate, String chip, String impact, double volume, double pitch, double height) {
            this.plate = plate;
            this.chip = Id.minecraft(chip);
            this.impact = Id.minecraft(impact);
            this.volume = volume;
            this.pitch = pitch;
            this.height = height;
        }

        static Body of(Id body) {
            if (body == null) {
                return IRON;
            }
            String path = body.path();
            if (path.contains("copper")) {
                return COPPER;
            }
            if (path.contains("bone")) {
                return BONE;
            }
            if (path.contains("frost") || path.contains("snow") || path.contains("ice")) {
                return FROST;
            }
            return IRON;
        }

        int plate() {
            return plate;
        }

        Id chip() {
            return chip;
        }

        Id impact() {
            return impact;
        }

        double volume() {
            return volume;
        }

        double pitch() {
            return pitch;
        }

        double height() {
            return height;
        }
    }
}
