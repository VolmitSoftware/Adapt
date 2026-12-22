package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** Nether leading Architect: Lava Casting's cast blocks, Hellroad's bore and the Cooling Field front. */
final class NetherPairCuesB {
    static final int CAST_TICKS = 50;
    static final int BORE_TICKS = 24;
    static final int COOL_TICKS = 18;
    /** Ticks a cast or cooled block takes to go from glowing to grey. */
    private static final int COOLING = 16;
    private static final double SHELL = 1.03D;
    private static final Id BASALT = Id.minecraft("basalt");
    private static final Id NETHERRACK = Id.minecraft("netherrack");

    private NetherPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("lava_casting", CAST_TICKS, NetherPairCuesB::lavaCasting);
        cues.cue("hellroad", BORE_TICKS, NetherPairCuesB::hellroad);
        cues.cue("cooling_field", COOL_TICKS, NetherPairCuesB::coolingField);
    }

    /**
     * Lava Casting. On the bucket, a lava drip falls from the off hand as the bucket clinks empty. On a cast block, a
     * drip lands on it and a shell over the block cools from ember to mortar grey while steam lifts off, after the
     * block's place in the build's stagger.
     */
    static void lavaCasting(CueKit k) {
        if (k.flag("bucket")) {
            Vec3 hand = k.handPoint(false);
            if (k.at(0)) {
                k.point(k.brush("minecraft:dripping_lava", "minecraft:lava"), hand, new Vec3(0.0D, -0.05D, 0.0D));
                k.sound("minecraft:item.bucket.empty_lava", 0.5D, 1.1D);
            }
            if (k.at(3)) {
                k.point(k.brush("adapt:ember", "minecraft:small_flame"), hand.add(0.0D, -0.2D, 0.0D), new Vec3(0.0D, -0.08D, 0.0D));
            }
            return;
        }
        int age = k.age() - Math.max(0, k.integer("delay", 0));
        if (age < 0 || age >= COOLING + 6) {
            return;
        }
        Vec3 block = k.anchor();
        cooling(k, 0, block, age);
        if (age == 0) {
            k.point(k.brush("minecraft:dripping_lava", "minecraft:lava"), block.add(0.0D, 0.7D, 0.0D), new Vec3(0.0D, -0.1D, 0.0D));
            k.sound("minecraft:block.lava.extinguish", 0.15D, 1.4D);
        }
        if (age % 4 == 1) {
            k.point(k.brush("minecraft:white_ash"), block.add(k.gauss(0.3D), 0.55D, k.gauss(0.3D)), new Vec3(0.0D, 0.04D, 0.0D));
        }
    }

    /**
     * Hellroad. A crack is a red-hot seam along the guide on the stone it runs through, showing a few ticks after the
     * one before it so the cracks run down the guide. A slice is the cleared cells crumbling: netherrack chips that
     * fall to the new floor, ash and a few soul sparks, with chalk dust where the guide was.
     */
    static void hellroad(CueKit k) {
        if (k.flag("crack")) {
            crack(k);
            return;
        }
        int cleared = Math.max(1, k.integer("cleared", 1));
        Vec3 at = k.anchor();
        Vec3 floor = k.ground();
        TradeArt.chipsOut(k, 0, at, null, NETHERRACK, TradeArt.Chips.settle(Math.min(6, 2 + cleared / 4), 0.08D, 0.05D, floor.y())
                .size(0.06D, 0.1D), k.age(), 16);
        if (k.at(0)) {
            k.scatter(k.brush("adapt:ash_fall", "minecraft:white_ash"), at, k.count(Math.min(10, 3 + cleared / 3)), 0.8D, 0.02D);
            k.scatter(k.brush("adapt:soul_wisp", "minecraft:soul_fire_flame"), at, k.count(2), 0.5D, 0.03D);
            k.point(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), floor.add(0.0D, 0.05D, 0.0D), Vec3.ZERO);
            k.sound("minecraft:block.netherrack.break", 0.35D, 0.8D);
        }
    }

    private static void crack(CueKit k) {
        int age = k.age() - Math.max(0, k.integer("delay", 0));
        if (age < 0 || age >= 12) {
            return;
        }
        Vec3 ahead = CueKit.flat(k.vector("ahead", new Vec3(1.0D, 0.0D, 0.0D)));
        boolean alongX = Math.abs(ahead.x()) >= Math.abs(ahead.z());
        double grow = Shells.ease((age + 1.0D) / 4.0D);
        Vec3 size = alongX ? new Vec3(1.0D * grow, 0.04D, 0.12D) : new Vec3(0.12D, 0.04D, 1.0D * grow);
        double strength = Math.min(1.0D, (12 - age) / 6.0D);
        Vec3 top = k.anchor().add(0.0D, 0.52D, 0.0D);
        k.mesh(0, WorldMeshes.box(top, new Transform(Vec3.ZERO, Quat.IDENTITY, size, Quat.IDENTITY))
                .tint(SkillMaterial.NETHER_EMBER.packed()).alpha(0.9D * strength * k.firstPersonFade(top)));
        if (age == 0) {
            k.point(k.brush("adapt:ember", "minecraft:small_flame"), top, new Vec3(0.0D, 0.04D, 0.0D));
            k.sound("minecraft:block.fire.ambient", 0.2D, 1.4D);
        }
    }

    /**
     * Cooling Field. The newest cooled block of the front: a shell that cools from ember to mortar grey, steam rising
     * off it, a lava pop beside it and the hiss and the stone's place sound under it. Chips of the chosen stone settle
     * as the front passes; a busier tick throws more steam.
     */
    static void coolingField(CueKit k) {
        int laid = Math.max(1, k.integer("laid", 1));
        Id stone = k.id("block", BASALT);
        Vec3 block = k.anchor();
        cooling(k, 0, block, k.age());
        if (k.age() < 8 && k.every(2)) {
            for (int puff = 0; puff < k.count(Math.min(4, 1 + laid / 4)); puff++) {
                k.point(k.brush("minecraft:cloud"), block.add(k.gauss(0.8D), 0.6D, k.gauss(0.8D)), new Vec3(0.0D, 0.06D, 0.0D));
            }
        }
        TradeArt.chipsOut(k, 1, block.add(0.0D, 0.5D, 0.0D), Vec3.UP, stone, TradeArt.Chips.settle(2, 0.06D, 0.04D, block.y() + 0.5D)
                .size(0.05D, 0.07D), k.age(), 10);
        if (k.at(0)) {
            k.point(k.brush("minecraft:lava"), block.add(k.gauss(0.4D), 0.6D, k.gauss(0.4D)), Vec3.ZERO);
            k.sound("minecraft:block.lava.extinguish", 0.3D, 1.1D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.basalt.place", 0.5D, 0.9D);
        }
    }

    /** A shell a little larger than the block, cooling from ember to mortar grey and fading over {@link #COOLING} ticks. */
    private static void cooling(CueKit k, int slot, Vec3 block, int age) {
        double cooled = Math.min(1.0D, age / (double) COOLING);
        int tint = NetherFootCues.mix(SkillMaterial.NETHER_EMBER, SkillMaterial.ARCHITECT_MORTAR, cooled).packed();
        double fade = age < COOLING ? 1.0D : Math.max(0.0D, 1.0D - (age - COOLING) / 6.0D);
        k.mesh(slot, WorldMeshes.box(block, new Transform(Vec3.ZERO, Quat.IDENTITY, new Vec3(SHELL, SHELL, SHELL), Quat.IDENTITY))
                .tint(tint).alpha(0.55D * (1.0D - cooled * 0.6D) * fade * k.firstPersonFade(block)));
    }
}
