package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking leading Pickaxe: rubble chips flying into the shield and cracking off it, the ceiling slab that drops on a
 * parried attacker and lifts back, and the off-hand clank of a guard held while mining. Slate and glass carry the
 * shield, the mined rock carries the result.
 */
final class BlockingPickaxeCues {
    static final int RUBBLE_TICKS = 12;
    static final int CEILING_TICKS = 70;
    static final int WORKING_TICKS = 8;
    private static final Id COBBLESTONE = Id.minecraft("cobblestone");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final int STAGE_CHIP = 0;
    private static final int STAGE_BLOCK = 1;
    private static final int FALL_TICKS = 5;
    private static final int LIFT_TICKS = 8;

    private BlockingPickaxeCues() {
    }

    static void register(CueSet cues) {
        cues.cue("rubble_guard", RUBBLE_TICKS, BlockingPickaxeCues::rubbleGuard);
        cues.cue("ceiling_debt", CEILING_TICKS, BlockingPickaxeCues::ceilingDebt);
        cues.cue("working_guard", WORKING_TICKS, BlockingPickaxeCues::workingGuard);
    }

    /**
     * Rubble Guard. Stage 0, at the mined block: two chips of the rock flick out toward the miner. Stage 1, on the
     * player: a side block cracks off behind them, chips of rubble and a puff of grey dust thrown back at the hit. Stage
     * 2, on the player: a rubble chunk presses into the shield's lower rim as it pays the wear. {@code fill} widens the
     * stone seam on the rim as the shield fills.
     */
    static void rubbleGuard(CueKit k) {
        int stage = k.integer("stage", STAGE_CHIP);
        Vec3 dir = unit(k.vector("direction", null));
        Id block = k.id("block", COBBLESTONE);
        double fill = Math.max(0.0D, Math.min(1.0D, k.number("fill", 0.0D)));
        if (stage == STAGE_CHIP) {
            TradeArt.chipsOut(k, 0, k.anchor(), dir.add(0.0D, 0.4D, 0.0D), block, TradeArt.Chips.thrown(2, 0.12D), k.age(), RUBBLE_TICKS);
            if (k.at(0)) {
                k.sound("minecraft:block.stone.hit", 0.3D, 1.2D);
            }
            return;
        }
        Vec3 facing = dir;
        boolean firstPerson = k.firstPersonActor();
        Vec3 point = firstPerson ? BlockingCues.innerRim(k) : BlockingCues.shieldPoint(k, facing);
        double scale = firstPerson ? 0.4D : 1.0D;
        if (stage == STAGE_BLOCK) {
            Vec3 back = k.at(0.0D, 1.0D, 0.0D).add(dir.multiply(0.45D));
            TradeArt.chipsOut(k, 0, back, dir.add(0.0D, 0.3D, 0.0D), block, TradeArt.Chips.thrown(4, 0.16D), k.age(), RUBBLE_TICKS);
            TradeArt.fracture(k, 8, back, dir.multiply(-1.0D), 0.35D, k.envelope(1, 6) * k.firstPersonFade(back));
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.PICKAXE_STONE, 0.6F), back, 4, 0.25D, 0.02D);
                k.sound("minecraft:block.stone.break", 0.7D, 0.9D);
            }
            return;
        }
        BlockingCues.Press press = BlockingCues.rimPress(k, point, scale);
        if (press != null) {
            double half = 0.1D * press.size() * (0.8D + 0.4D * fill);
            k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(block), press.at(), new double[]{0.0D, half, half, 0.0D},
                    new double[]{half, half, -half, -half}).segments(4).turn(Math.PI / 4.0D + GearMeshes.angle(Vec3.UP, facing)));
        }
        if (k.at(3)) {
            k.scatter(k.block(block), point.add(0.0D, -BlockingCues.RIM_OUTER * scale, 0.0D), 3, 0.08D, 0.04D);
            k.sound("minecraft:block.stone.hit", 0.35D, 1.3D);
        }
    }

    /**
     * Ceiling Debt, on the attacker. A square of the ceiling's own rock drops from {@code drop} blocks up onto its head
     * in five ticks, bursts into chips and dust and leaves a mound of the rock round its feet; near {@code ticks} the
     * slab rises back up into the ceiling and fades.
     */
    static void ceilingDebt(CueKit k) {
        Id block = k.id("block", COBBLESTONE);
        int size = Math.max(1, k.integer("size", 2));
        double drop = Math.max(1.0D, k.number("drop", 3.0D));
        int ticks = Math.max(FALL_TICKS + LIFT_TICKS, Math.min(CEILING_TICKS, k.integer("ticks", 40)));
        double radius = size * 0.5D * Math.sqrt(2.0D);
        double head = Math.min(drop - 0.5D, 1.8D);
        int age = k.age();
        double y;
        double alpha;
        if (age < FALL_TICKS) {
            double t = (age + 1.0D) / FALL_TICKS;
            y = drop - 0.5D - (drop - 0.5D - head) * t * t;
            alpha = 1.0D;
        } else if (age >= ticks - LIFT_TICKS) {
            double t = Math.min(1.0D, (age - (ticks - LIFT_TICKS) + 1.0D) / LIFT_TICKS);
            y = head + (drop - 0.5D - head) * t;
            alpha = 0.8D * (1.0D - t * 0.5D);
        } else {
            y = head;
            alpha = Math.max(0.0D, 1.0D - (age - FALL_TICKS) / 4.0D);
        }
        if (alpha > 0.0D && age < ticks) {
            Vec3 center = k.at(0.0D, y, 0.0D);
            k.mesh(0, WorldMeshes.lathe(TradeArt.blockTexture(block), center, new double[]{0.0D, radius, radius, 0.0D},
                    new double[]{0.5D, 0.5D, -0.5D, -0.5D}).segments(4).turn(Math.PI / 4.0D)
                    .alpha(alpha * k.firstPersonFade(center)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.pointed_dripstone.fall", 0.6D, 0.8D);
        }
        if (k.at(FALL_TICKS)) {
            Vec3 top = k.at(0.0D, head, 0.0D);
            k.scatter(k.dust(SkillMaterial.PICKAXE_STONE, 0.8F), top, 6, size * 0.4D, 0.02D);
            k.sound("minecraft:block.stone.break", 1.0D, 0.7D);
        }
        if (age >= FALL_TICKS) {
            TradeArt.chipsOut(k, 2, k.at(0.0D, head, 0.0D), Vec3.UP, block, TradeArt.Chips.settle(5, 0.12D, 0.12D, k.ground().y()),
                    age - FALL_TICKS, 14);
            TradeArt.heave(k, 20, k.ground(), 0.6D, 0.55D, 0.35D, k.envelope(2, 8) * (age < ticks ? 1.0D : 0.0D), block);
        }
        if (k.at(ticks - LIFT_TICKS)) {
            k.sound("minecraft:block.stone.place", 0.4D, 0.8D);
        }
    }

    /**
     * Working Guard, on the miner. The off-hand shield clanks: a short slate band on the side the hit came from, a few
     * steel sparks off the shield face, and with {@code rubble} two chips of stone knocked off the rim.
     */
    static void workingGuard(CueKit k) {
        Vec3 dir = unit(k.vector("direction", null));
        boolean firstPerson = k.firstPersonActor();
        Vec3 point = firstPerson ? BlockingCues.lowHand(k) : BlockingCues.shieldPoint(k, dir);
        double own = firstPerson ? 0.5D : 1.0D;
        double middle = TradeArt.angle(dir);
        Vec3 body = k.at(0.0D, 0.0D, 0.0D);
        k.mesh(0, WorldMeshes.arcBand(MeshArt.BAND, body.add(0.0D, 0.9D, 0.0D), 0.75D, -0.35D, 0.35D, middle - 0.5D, middle + 0.5D)
                .segments(8).tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(0.6D * own * k.envelope(1, 5)));
        if (k.at(0)) {
            k.cone(k.brush("steel_spark").tint(BlockingCues.STEEL), point, dir, 30.0D, 4, 0.15D, 0.3D);
            k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
        }
        if (k.flag("rubble")) {
            TradeArt.chipsOut(k, 4, point, dir.add(0.0D, 0.3D, 0.0D), COBBLESTONE, TradeArt.Chips.thrown(2, 0.12D), k.age(), WORKING_TICKS);
        }
    }

    private static Vec3 unit(Vec3 vector) {
        Vec3 flat = CueKit.flat(vector == null ? NORTH : vector);
        return flat.lengthSquared() < 1.0E-6D ? NORTH : flat.normalize();
    }
}
