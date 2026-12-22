package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Excavation leading Blocking: Counter Heave's Braces and the slam they feed, the rampart Living Wall raises from the
 * ground, and the rim of the shield that guards a digger. Soil carries the action, slate and glass the shield.
 */
final class ExcavationBlockingCues {
    static final int BANK_TICKS = 8;
    static final int HEAVE_TICKS = 14;
    static final int RAMPART_TICKS = 16;
    static final int RISE_STEP = 5;
    static final int DUG_TICKS = 8;
    static final int DUG_FIRST_PERSON = 4;
    private static final Id DIRT = Id.minecraft("dirt");
    private static final double RING = 0.9D;
    private static final double CRACK_STEP = 1.5D;
    private static final int RAMPART_CHIP_CAP = 24;

    private ExcavationBlockingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("counter_heave", HEAVE_TICKS, ExcavationBlockingCues::counterHeave);
        cues.cue("rampart", RAMPART_TICKS, ExcavationBlockingCues::rampart);
        cues.cue("dug_in", DUG_TICKS, ExcavationBlockingCues::dugIn);
    }

    /**
     * Counter Heave. A blocked hit (flag {@code bank}): a ring of soil chips jumps off the ground at the feet, one more
     * chip pair round it for every Brace held, with a short thud on the shield. The release: a crack runs out along the
     * line to its end with soil thrown up where it stops, under a deep shield thud, and a full bank throws more.
     */
    static void counterHeave(CueKit k) {
        Id block = k.id("block", DIRT);
        Vec3 ground = k.ground();
        int braces = Math.max(1, Math.min(8, k.integer("braces", 1)));
        if (k.flag("bank")) {
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.6D, 0.7D + (0.08D * braces));
            }
            for (int brace = 0; brace < braces; brace++) {
                double turn = (Math.PI * 2.0D * brace) / braces;
                Vec3 at = ground.add(Math.cos(turn) * RING, 0.05D, Math.sin(turn) * RING);
                TradeArt.chipsOut(k, brace, at, Vec3.UP, block, TradeArt.Chips.settle(2, 0.05D, 0.14D, ground.y()), k.age(),
                        BANK_TICKS);
            }
            TradeArt.fracture(k, 8, ground, RING + 0.3D, 0.5D * k.envelope(1, 5));
            return;
        }
        Vec3 heading = k.heading();
        int length = Math.max(1, Math.min(24, k.integer("length", 6)));
        boolean full = k.flag("full");
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 1.0D, 0.5D);
            k.sound("minecraft:block.gravel.break", 0.9D, 0.6D);
        }
        int cracks = (int) Math.ceil(length / CRACK_STEP);
        int shown = Math.min(cracks, k.age() + 1);
        double fade = k.envelope(1, 6);
        for (int index = 0; index < shown; index++) {
            Vec3 at = ground.add(heading.multiply((index + 0.5D) * CRACK_STEP));
            TradeArt.fracture(k, index, at, 0.6D, fade);
            if (index % 2 == 0) {
                TradeArt.chipsOut(k, 12 + index, at.add(0.0D, 0.1D, 0.0D), Vec3.UP, block,
                        TradeArt.Chips.settle(2 + braces / 2, 0.08D, 0.2D, ground.y()), Math.max(0, k.age() - index), HEAVE_TICKS);
            }
        }
        if (shown >= cracks) {
            Vec3 end = ground.add(heading.multiply(length)).add(0.0D, 0.1D, 0.0D);
            TradeArt.chipsOut(k, 40, end, Vec3.UP, block,
                    TradeArt.Chips.settle(full ? 8 : 4, 0.12D, 0.24D, ground.y()), k.age() - (cracks - 1), HEAVE_TICKS);
        }
    }

    /**
     * Rampart. The ground buckles in a line across the wall and lifts in two quick steps: soil bursts off the base on
     * the first, off the top on the second, and a deep grind rolls under both. Where creatures were heaved out, more
     * soil flies off the far side.
     */
    static void rampart(CueKit k) {
        Vec3 heading = k.heading();
        Vec3 across = new Vec3(-heading.z(), 0.0D, heading.x());
        Id block = k.id("block", DIRT);
        int width = Math.max(1, Math.min(15, k.integer("width", 5)));
        int height = Math.max(1, Math.min(6, k.integer("height", 2)));
        double distance = Math.max(1.0D, k.number("distance", 2.0D));
        Vec3 ground = k.ground();
        Vec3 base = ground.add(heading.multiply(distance));
        if (k.at(0)) {
            k.sound("minecraft:block.rooted_dirt.break", 1.0D, 0.6D);
            k.sound("minecraft:block.gravel.break", 0.8D, 0.5D);
        }
        if (k.at(RISE_STEP)) {
            k.sound("minecraft:block.gravel.break", 0.9D, 0.4D);
        }
        double fade = k.envelope(2, 6);
        for (int part = 0; part * 2 < width; part++) {
            for (int side = -1; side <= 1; side += 2) {
                if (part == 0 && side > 0) {
                    continue;
                }
                TradeArt.fracture(k, (part * 2) + (side > 0 ? 1 : 0), base.add(across.multiply(side * part * 2.0D)), 1.1D, fade);
            }
        }
        int columns = Math.min(width, RAMPART_CHIP_CAP / 2);
        for (int column = 0; column < columns; column++) {
            double offset = columns == 1 ? 0.0D : ((column / (columns - 1.0D)) - 0.5D) * (width - 1);
            Vec3 at = base.add(across.multiply(offset)).add(0.0D, 0.1D, 0.0D);
            TradeArt.chipsOut(k, 20 + column, at, Vec3.UP, block, TradeArt.Chips.settle(2, 0.06D, 0.18D, ground.y()), k.age(),
                    RISE_STEP);
            if (k.age() >= RISE_STEP) {
                TradeArt.chipsOut(k, 40 + column, at.add(0.0D, height, 0.0D), Vec3.UP, block,
                        TradeArt.Chips.settle(2, 0.05D, 0.12D, ground.y()), k.age() - RISE_STEP, RAMPART_TICKS - RISE_STEP);
            }
        }
        if (k.integer("heaved", 0) > 0) {
            TradeArt.chipsOut(k, 60, base.add(heading.multiply(1.2D)).add(0.0D, 0.3D, 0.0D), heading.add(0.0D, 0.5D, 0.0D), block,
                    TradeArt.Chips.thrown(5, 0.2D).floor(ground.y()), k.age(), RAMPART_TICKS);
        }
    }

    /** The level way from the player to the shield's rim: the off-hand side turned toward the shot. */
    static Vec3 rimSide(Vec3 offHand, Vec3 shot) {
        Vec3 flat = CueKit.flat(shot);
        Vec3 side = flat.lengthSquared() < 1.0E-6D ? offHand : offHand.add(flat.normalize());
        return side.lengthSquared() < 1.0E-6D ? offHand : side.normalize();
    }

    /**
     * Dug In. A stopped shot clangs off a brief slate rim with a blue-glass inner band on the off-hand side facing it,
     * and a few chips of the freshly dug soil hop off the ground at the shield's foot. The digger's own view keeps the
     * rim at half strength, further out and for {@link #DUG_FIRST_PERSON} ticks.
     */
    static void dugIn(CueKit k) {
        Vec3 shot = k.vector("shot", k.heading());
        Vec3 side = rimSide(k.handSide(false), shot);
        boolean own = k.firstPersonActor();
        double out = own ? 0.6D : 0.5D;
        int ticks = own ? DUG_FIRST_PERSON : DUG_TICKS;
        if (k.at(0)) {
            k.sound("minecraft:item.shield.block", 0.8D, 1.0D);
        }
        if (k.age() < ticks) {
            double strength = Math.min(1.0D, (ticks - k.age()) / (own ? 3.0D : 5.0D)) * (own ? 0.5D : 1.0D);
            Vec3 body = k.at(0.0D, 1.1D, 0.0D);
            double middle = TradeArt.angle(side);
            double half = 0.35D / out;
            k.mesh(0, WorldMeshes.arcBand(MeshArt.BAND, body, out, -0.3D, 0.3D, middle - half, middle + half).segments(10)
                    .tint(SkillMaterial.BLOCKING_SLATE.packed()).alpha(strength));
            k.mesh(1, WorldMeshes.arcBand(MeshArt.BAND, body, out - 0.03D, -0.22D, 0.22D, middle - half * 0.8D, middle + half * 0.8D)
                    .segments(10).tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(strength * 0.7D));
        }
        Vec3 foot = ExcavationArt.floor(k, k.anchor().add(side.multiply(0.5D)).add(0.0D, 0.5D, 0.0D), k.ground());
        TradeArt.chipsOut(k, 2, foot, CueKit.flat(shot).add(0.0D, 0.5D, 0.0D), k.id("block", DIRT),
                TradeArt.Chips.settle(3, 0.05D, 0.14D, foot.y()), k.age(), DUG_TICKS);
    }
}
