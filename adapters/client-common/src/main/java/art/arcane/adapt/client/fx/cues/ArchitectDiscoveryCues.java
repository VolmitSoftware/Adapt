package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the mutation Architect leads with Discovery: Salvage Rights, Field Sketches and Village Founder. */
final class ArchitectDiscoveryCues {
    static final int SALVAGE_TICKS = 40;
    static final int RUN_TICKS = 12;
    static final int SKETCH_TICKS = 30;
    static final int FOUNDER_TICKS = 20;
    static final int MAX_CHIPS = 12;
    private static final int EDGE_SLOT = 10;
    private static final int CORNER_SLOT = 30;
    private static final double EDGE = 0.04D;
    private static final double SKETCH_EDGE = 0.1D;
    private static final double MAX_SIDE = 160.0D;
    private static final int CHALK = SkillMaterial.ARCHITECT_CHALK.packed();
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final Id STONE = Id.minecraft("stone");
    private static final Vec3 UNIT = new Vec3(1.0D, 1.0D, 1.0D);

    private ArchitectDiscoveryCues() {
    }

    static void register(CueSet cues) {
        cues.cue("salvage_rights", SALVAGE_TICKS, ArchitectDiscoveryCues::salvageRights);
        cues.cue("field_sketches", SKETCH_TICKS, ArchitectDiscoveryCues::fieldSketches);
        cues.cue("village_founder", FOUNDER_TICKS, ArchitectDiscoveryCues::villageFounder);
    }

    /**
     * Salvage Rights. Mode {@code open}: the structure's box, {@code size} from the anchor corner, flashes as thin
     * chalk edges with a brass plate at each corner, faded in over four ticks and out over eight, with a spyglass note.
     * Mode {@code run}: chips of the struck {@code block} collapse inward onto it from around, {@code count} sets how
     * many, one cyan glint marks the take, and the stone break sounds once.
     */
    static void salvageRights(CueKit k) {
        if ("run".equals(k.args().text("mode", "open"))) {
            run(k);
            return;
        }
        Vec3 size = clampSize(k.vector("size", UNIT));
        Vec3 min = k.anchor();
        double alpha = 0.4D * k.envelope(4, 8);
        outline(k, min, min.add(size), alpha);
        for (int corner = 0; corner < 8; corner++) {
            DiscoveryArt.piece(k, CORNER_SLOT + corner, corner(min, min.add(size), corner), FxPiece.PLATE, 0.3D,
                    k.age() * 0.05D, BRASS, alpha);
        }
        if (k.at(0)) {
            k.sound("minecraft:item.spyglass.use", 0.6D, 1.0D);
        }
    }

    private static void run(CueKit k) {
        if (k.age() >= RUN_TICKS) {
            return;
        }
        Vec3 center = k.anchor();
        Id block = k.id("block", STONE);
        if (k.at(0)) {
            CueKit.Brush crumbs = k.block(block);
            int chips = k.count(Math.min(MAX_CHIPS, 2 + k.integer("count", 1) / 2));
            for (int chip = 0; chip < chips; chip++) {
                Vec3 out = new Vec3(k.gauss(1.0D), k.gauss(0.6D), k.gauss(1.0D));
                Vec3 from = center.add(out.lengthSquared() > 1.0E-6D ? out.normalize().multiply(1.2D) : Vec3.UP);
                k.point(crumbs, from, center.subtract(from).multiply(0.2D));
            }
            k.sound("minecraft:block.stone.break", 0.8D, 1.0D);
        }
        TradeArt.chipsOut(k, 0, center.add(0.0D, -0.45D, 0.0D), Vec3.UP, block,
                TradeArt.Chips.settle(4, 0.05D, 0.08D, center.y() - 0.5D), k.age(), RUN_TICKS);
        if (k.at(3)) {
            k.point(k.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F), center, Vec3.ZERO);
        }
    }

    /**
     * Field Sketches. Mode {@code sketch}: a chalk line draws itself along two top edges of the sketched box, {@code size}
     * from the anchor corner, with a brass nib at its tip and a page turn, louder with flag {@code first}. Mode
     * {@code load}: a chalk blueprint frame as wide as the loaded piece lies at the feet, with the cartography table's
     * take sound.
     */
    static void fieldSketches(CueKit k) {
        Vec3 size = clampSize(k.vector("size", UNIT));
        if ("load".equals(k.args().text("mode", "sketch"))) {
            double half = Math.clamp(Math.max(size.x(), size.z()) / 2.0D, 0.5D, 4.0D);
            TradeArt.blueprint(k, 0, k.anchor().add(0.0D, -0.47D, 0.0D), Vec3.UP, half, 0.45D * k.envelope(4, 8), CHALK);
            if (k.at(0)) {
                k.sound("minecraft:ui.cartography_table.take_result", 0.6D, 1.0D);
            }
            return;
        }
        Vec3 from = k.anchor().add(0.0D, size.y(), 0.0D);
        double drawn = Math.min(1.0D, k.age() / (double) (SKETCH_TICKS / 2));
        double alpha = 0.85D * k.envelope(2, 8);
        Vec3 bend = from.add(size.x() * Math.min(1.0D, drawn * 2.0D), 0.0D, 0.0D);
        Vec3 tip = bend.add(0.0D, 0.0D, size.z() * Math.max(0.0D, drawn * 2.0D - 1.0D));
        bar(k, EDGE_SLOT, from, bend, SKETCH_EDGE, alpha);
        bar(k, EDGE_SLOT + 1, bend, tip, SKETCH_EDGE, alpha);
        DiscoveryArt.piece(k, CORNER_SLOT, tip, FxPiece.SHARD, 0.3D, 0.0D, BRASS, alpha);
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", k.flag("first") ? 0.7D : 0.4D, 1.0D);
        }
    }

    /**
     * Village Founder. A chalk frame lies under the villager's feet at the anchor, a few happy-villager sparks rise
     * {@code height} above them and one brass glint follows, under a soft villager yes.
     */
    static void villageFounder(CueKit k) {
        double height = Math.clamp(k.number("height", 2.1D), 1.0D, 3.0D);
        TradeArt.blueprint(k, 0, k.anchor().add(0.0D, 0.03D, 0.0D), Vec3.UP, 0.6D, 0.35D * k.envelope(3, 8), CHALK);
        if (k.at(0)) {
            k.scatter(k.brush("minecraft:happy_villager"), k.anchor().add(0.0D, height, 0.0D), k.count(5), 0.3D, 0.02D);
            k.sound("minecraft:entity.villager.yes", 0.4D, 1.0D);
        }
        if (k.at(3)) {
            k.point(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), k.anchor().add(0.0D, height + 0.2D, 0.0D), Vec3.ZERO);
        }
    }

    private static Vec3 clampSize(Vec3 size) {
        return new Vec3(Math.clamp(size.x(), 1.0D, MAX_SIDE), Math.clamp(size.y(), 1.0D, MAX_SIDE),
                Math.clamp(size.z(), 1.0D, MAX_SIDE));
    }

    /** The twelve edges of the box from {@code min} to {@code max} as thin chalk bars. */
    private static void outline(CueKit k, Vec3 min, Vec3 max, double alpha) {
        if (alpha <= 0.01D) {
            return;
        }
        int slot = EDGE_SLOT;
        for (int bits = 0; bits < 8; bits++) {
            Vec3 from = corner(min, max, bits);
            for (int axis = 0; axis < 3; axis++) {
                if ((bits & (1 << axis)) == 0) {
                    bar(k, slot++, from, corner(min, max, bits | (1 << axis)), EDGE, alpha);
                }
            }
        }
    }

    /** A chalk bar {@code thickness} wide between two points that differ along one axis. */
    private static void bar(CueKit k, int slot, Vec3 from, Vec3 to, double thickness, double alpha) {
        Vec3 span = to.subtract(from);
        if (alpha <= 0.01D || span.lengthSquared() < 1.0E-6D) {
            return;
        }
        Vec3 scale = new Vec3(Math.max(thickness, Math.abs(span.x())), Math.max(thickness, Math.abs(span.y())),
                Math.max(thickness, Math.abs(span.z())));
        k.mesh(slot, WorldMeshes.box(from.add(span.multiply(0.5D)), new Transform(Vec3.ZERO, Quat.IDENTITY, scale,
                Quat.IDENTITY)).tint(CHALK).alpha(alpha));
    }

    private static Vec3 corner(Vec3 low, Vec3 high, int bits) {
        return new Vec3((bits & 1) == 0 ? low.x() : high.x(), (bits & 2) == 0 ? low.y() : high.y(),
                (bits & 4) == 0 ? low.z() : high.z());
    }
}
