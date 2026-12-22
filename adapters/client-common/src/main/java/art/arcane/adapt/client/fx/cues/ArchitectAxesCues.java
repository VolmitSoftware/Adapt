package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Axes: Felling Line, Stake Ring and Clearcut. */
final class ArchitectAxesCues {
    static final int FELL_TICKS = 12;
    static final int STAKE_TICKS = 10;
    static final int CLEAR_TICKS = 14;
    static final int MAX_LINE = 32;
    static final int MAX_RING = 40;
    static final int MAX_EDGE = 64;
    private static final Id LINE = Shells.texture("line");
    private static final Id OAK_LOG = Id.minecraft("oak_log");
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();

    private ArchitectAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("felling_line", FELL_TICKS, ArchitectAxesCues::fellingLine);
        cues.cue("stake_ring", STAKE_TICKS, ArchitectAxesCues::stakeRing);
        cues.cue("clearcut", CLEAR_TICKS, ArchitectAxesCues::clearcut);
    }

    /**
     * Felling Line at the stump's floor, falling along {@code direction} for {@code length} logs of {@code block}. As the
     * trunk tips, a chalk line snaps out along the fall line on the ground, so anyone can see where it will land, with a
     * low creak. With flag {@code land} bark chips burst from every landed log and a ring of wood bits kicks up at the
     * crown end, with the heavy wood fall. With flag {@code crush} a bark dust puff spreads at the struck creature's feet.
     */
    static void fellingLine(CueKit k) {
        if (k.flag("crush")) {
            Vec3 feet = k.ground();
            k.disc(k.dust(SkillMaterial.AXES_BARK, 0.9F), feet.add(0.0D, 0.05D, 0.0D), Vec3.UP, 0.45D, k.count(8), 0.05D, 0.02D);
            TradeArt.chipsOut(k, 0, feet.add(0.0D, 0.3D, 0.0D), null, OAK_LOG, TradeArt.Chips.scatter(5, 0.08D, 0.1D, feet.y() + 0.02D),
                    k.age(), FELL_TICKS);
            return;
        }
        Vec3 along = CueKit.flat(k.vector("direction", k.heading()));
        if (along.lengthSquared() < 1.0E-6D) {
            return;
        }
        along = along.normalize();
        int length = Math.max(1, Math.min(MAX_LINE, k.integer("length", 1)));
        Id block = k.id("block", OAK_LOG);
        Vec3 floor = k.anchor();
        if (!k.flag("land")) {
            Vec3 across = CueKit.side(along);
            int shown = Math.min(length, 4 * (k.age() + 1));
            double alpha = 0.7D * Math.max(0.0D, Math.min(1.0D, (k.lifetime() - k.age()) / 6.0D));
            for (int step = 1; step <= shown; step++) {
                Vec3 card = floor.add(along.multiply(step + 0.5D)).add(0.0D, 0.03D, 0.0D);
                k.mesh(step - 1, WorldMeshes.card(LINE, card, new double[]{0.06D, 0.06D}, new double[]{0.5D, -0.5D})
                        .axis(along).across(across).tint(CHALK).alpha(alpha));
            }
            if (k.at(0)) {
                k.sound("minecraft:item.axe.strip", 0.6D, 0.55D);
            }
            return;
        }
        for (int step = 0; step < length; step += 2) {
            Vec3 log = floor.add(along.multiply(step + 1.5D)).add(0.0D, 0.6D, 0.0D);
            TradeArt.chipsOut(k, step * 2, log, Vec3.UP, block, TradeArt.Chips.settle(2, 0.07D, 0.12D, floor.y() + 0.02D),
                    k.age(), FELL_TICKS);
        }
        if (k.at(0)) {
            Vec3 crown = floor.add(along.multiply(length + 0.5D)).add(0.0D, 0.1D, 0.0D);
            k.ring(k.block(block), crown, 0.7D, k.count(12), 0.1D, 0.06D);
            k.sound(Id.minecraft("block.wood.fall"), crown, 1.0D, 0.7D);
        }
    }

    /**
     * Stake Ring at the landing point's floor, {@code radius} out, stakes {@code height} tall of {@code block}. Rising, a
     * chalk ring runs out to the stake line, then the stakes punch up in a ripple round it, each kicking its own chips;
     * with flag {@code fold} every stake sheds its crumbs as the ring sinks. With flag {@code hit} bark splinters burst
     * where a mob struck a stake, with a dull thunk.
     */
    static void stakeRing(CueKit k) {
        if (k.flag("hit")) {
            TradeArt.chipsOut(k, 0, k.anchor(), null, OAK_LOG, TradeArt.Chips.scatter(6, 0.09D, 0.12D, k.anchor().y() - 0.6D),
                    k.age(), STAKE_TICKS);
            if (k.at(0)) {
                k.sound("minecraft:block.wood.hit", 0.8D, 0.6D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        int height = Math.max(1, k.integer("height", 2));
        Id block = k.id("block", OAK_LOG);
        CueKit.Brush grit = k.block(block);
        Vec3 floor = k.anchor();
        int stakes = Math.min(MAX_RING, (int) Math.round(2.0D * Math.PI * radius));
        if (k.flag("fold")) {
            if (k.at(0)) {
                for (int i = 0; i < stakes; i++) {
                    Vec3 stake = floor.add(spoke(i, stakes).multiply(radius)).add(0.0D, height * 0.5D, 0.0D);
                    k.point(grit, stake, new Vec3(0.0D, -0.06D, 0.0D));
                }
                k.sound("minecraft:block.wood.place", 0.6D, 0.8D);
            }
            return;
        }
        ElementLooks.ring(k, 0, floor.add(0.0D, 0.03D, 0.0D), Vec3.UP, radius * 0.3D, radius, CHALK);
        int rippleTicks = 4;
        for (int i = 0; i < stakes; i++) {
            if (k.at((i * rippleTicks) / stakes)) {
                Vec3 base = floor.add(spoke(i, stakes).multiply(radius)).add(0.0D, 0.05D, 0.0D);
                k.point(grit, base, new Vec3(0.0D, 0.18D, 0.0D));
                k.point(grit, base.add(0.0D, height, 0.0D), new Vec3(0.0D, 0.08D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.break", 0.8D, 0.8D);
        }
    }

    /**
     * Clearcut. At its start the chalk guide's footprint, {@code min} to {@code max} at the chopped log's floor, flashes
     * once along its edges and fades. With flag {@code fell}, at a cleared stump's floor, bark chips fall down the
     * {@code height} of the trunk of {@code block} that stood there and settle round the stump, with the wood break.
     */
    static void clearcut(CueKit k) {
        if (k.flag("fell")) {
            Id block = k.id("block", OAK_LOG);
            int height = Math.max(1, Math.min(MAX_LINE, k.integer("height", 4)));
            Vec3 stump = k.anchor();
            for (int up = 0; up < height; up += 3) {
                TradeArt.chipsOut(k, up * 2, stump.add(0.0D, up + 0.5D, 0.0D), null, block,
                        TradeArt.Chips.settle(2, 0.06D, 0.02D, stump.y() + 0.02D), k.age(), CLEAR_TICKS);
            }
            if (k.at(0)) {
                k.sound("minecraft:block.wood.break", 0.7D, 0.9D);
            }
            return;
        }
        Vec3 min = k.vector("min", k.anchor());
        Vec3 max = k.vector("max", k.anchor());
        double y = k.anchor().y() + 0.03D;
        double alpha = 0.8D * k.envelope(2, 8);
        Vec3[] corners = {new Vec3(min.x(), y, min.z()), new Vec3(max.x(), y, min.z()), new Vec3(max.x(), y, max.z()),
                new Vec3(min.x(), y, max.z())};
        int slot = 0;
        for (int edge = 0; edge < 4 && slot < MAX_EDGE; edge++) {
            Vec3 from = corners[edge];
            Vec3 to = corners[(edge + 1) % 4];
            Vec3 span = to.subtract(from);
            double length = span.length();
            if (length < 1.0E-6D) {
                continue;
            }
            Vec3 along = span.multiply(1.0D / length);
            int pieces = Math.max(1, Math.min(MAX_EDGE / 4, (int) Math.ceil(length / 4.0D)));
            double piece = length / pieces;
            for (int i = 0; i < pieces; i++) {
                Vec3 center = from.add(along.multiply((i + 0.5D) * piece));
                k.mesh(slot++, WorldMeshes.card(LINE, center, new double[]{0.06D, 0.06D}, new double[]{piece * 0.5D, -piece * 0.5D})
                        .axis(along).across(CueKit.side(along)).tint(CHALK).alpha(alpha));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.scaffolding.step", 0.5D, 1.0D);
        }
    }

    private static Vec3 spoke(int index, int count) {
        double angle = (Math.PI * 2.0D * index) / count;
        return new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
    }
}
