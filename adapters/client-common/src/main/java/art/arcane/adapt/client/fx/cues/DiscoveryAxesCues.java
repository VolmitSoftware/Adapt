package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Axes: brass on the read and the carry, bark, steel and amber on what the axe leaves. */
final class DiscoveryAxesCues {
    private static final Id LINE = Shells.texture("line");
    private static final Id SAWDUST = Id.minecraft("oak_planks");
    private static final int BARK = SkillMaterial.AXES_BARK.packed();
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();
    private static final int AMBER = SkillMaterial.AXES_AMBER.packed();

    private DiscoveryAxesCues() {
    }

    /**
     * Pack Cleave on one struck creature: a brass line runs from the first target to this one, a brass glint flashes at
     * the contact, oak sawdust crumbles off and bark splinters fall away from the blow and settle. The overkill carry
     * draws the line in amber with more splinters.
     */
    static void packCleave(CueKit k) {
        Vec3 at = k.anchor();
        Vec3 from = k.vector("from", at);
        boolean carry = k.flag("carry");
        double grow = Shells.ease((k.age() + 1.0D) / 3.0D);
        double line = 0.7D * (1.0D - DiscoveryArt.span(k.age(), 4.0D, 9.0D));
        seam(k, 0, from, from.add(at.subtract(from).multiply(grow)), carry ? AMBER : DiscoveryArt.BRASS,
                line * k.nearCamera(at));
        DiscoveryArt.star(k, 1, at, 0.08D, k.nearCamera(at) * DiscoveryArt.envelope(k.age(), 0, 1, 5, 3));
        Vec3 away = CueKit.flat(at.subtract(from));
        Vec3 push = away.lengthSquared() < 1.0E-6D ? Vec3.ZERO : away.normalize().multiply(0.04D);
        double floor = k.ground().y();
        double settle = 1.0D - DiscoveryArt.span(k.age(), 6.0D, 10.0D);
        int splinters = carry ? 4 : 3;
        for (int splinter = 0; splinter < splinters; splinter++) {
            Vec3 side = CueKit.side(away.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : away.normalize())
                    .multiply((splinter - (splinters - 1) * 0.5D) * 0.03D);
            Vec3 piece = DiscoveryArt.fall(at, push.add(side).add(0.0D, 0.03D, 0.0D), k.age(), floor);
            DiscoveryArt.piece(k, 2 + splinter, piece, FxPiece.SHARD, 0.09D, k.age() * 0.6D + splinter,
                    carry && splinter == 0 ? AMBER : BARK, settle * k.nearCamera(piece));
        }
        if (k.at(0)) {
            k.scatter(k.block(SAWDUST), at, carry ? 3 : 5, 0.2D, 0.02D);
            if (k.flag("lead")) {
                k.sound("minecraft:item.axe.strip", 0.7D, 1.0D);
            }
        }
    }

    /**
     * Read the Grain: a brass glint lands where the axe bit, and grey flecks of the armor peel off the body, one more for
     * each stack the read landed, fall and settle, with a low splintering crack.
     */
    static void readTheGrain(CueKit k) {
        Vec3 at = k.anchor();
        int stacks = Math.max(1, k.integer("stacks", 3));
        DiscoveryArt.star(k, 0, at, 0.08D, k.nearCamera(at) * DiscoveryArt.envelope(k.age(), 0, 1, 6, 3));
        int flecks = Math.min(6, 1 + stacks);
        double floor = k.ground().y();
        double settle = 1.0D - DiscoveryArt.span(k.age(), 8.0D, 12.0D);
        for (int fleck = 0; fleck < flecks; fleck++) {
            double angle = fleck * (Math.PI * 2.0D / flecks);
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            Vec3 seat = at.add(out.multiply(0.25D)).add(0.0D, (fleck % 3 - 1) * 0.15D, 0.0D);
            Vec3 piece = DiscoveryArt.fall(seat, out.multiply(0.03D), k.age() - fleck * 0.5D, floor);
            DiscoveryArt.piece(k, 1 + fleck, piece, FxPiece.PLATE, 0.08D, k.age() * 0.5D + fleck, STEEL,
                    settle * k.nearCamera(piece));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.item.break", 0.6D, 0.6D);
        }
    }

    /**
     * Seeking Throw. On the axe while it turns: a faint cyan glint rides the axe and a short pale trail streams behind
     * it. When a kill refills the throw: brass glints lift from the hand.
     */
    static void seekingThrow(CueKit k) {
        Vec3 at = k.anchor();
        if (k.flag("ready")) {
            for (int glint = 0; glint < 2; glint++) {
                Vec3 lift = at.add((glint == 0 ? -0.06D : 0.06D), 0.03D * k.age(), 0.0D);
                DiscoveryArt.star(k, glint, lift, 0.04D, k.nearCamera(lift) * DiscoveryArt.envelope(k.age(), glint, 2, 8, 4));
            }
            if (k.at(0)) {
                k.sound("minecraft:item.book.page_turn", 0.4D, 1.2D);
            }
            return;
        }
        double fade = Math.min(1.0D, (k.lifetime() - k.age()) / 5.0D) * Math.min(1.0D, (k.age() + 1.0D) / 3.0D);
        k.mesh(0, WorldMeshes.sprite(DiscoveryArt.STAR, at, 0.12D, 0.12D).tint(DiscoveryArt.GLINT)
                .alpha(0.5D * fade * k.nearCamera(at)));
        Vec3 motion = k.motion();
        if (motion.lengthSquared() < 1.0E-4D) {
            return;
        }
        Vec3 back = motion.normalize().multiply(-1.0D);
        Vec3[] points = {Vec3.ZERO, back.multiply(0.4D), back.multiply(0.9D)};
        k.mesh(1, WorldMeshes.ribbon(MeshArt.BAND, at, points, new double[]{0.05D, 0.03D, 0.001D})
                .tint(DiscoveryArt.GLINT).alpha(0.35D * fade * k.nearCamera(at)));
    }

    /** A thin card from {@code from} to {@code to} in {@code tint}. */
    private static void seam(CueKit k, int slot, Vec3 from, Vec3 to, int tint, double alpha) {
        Vec3 span = to.subtract(from);
        double length = span.length();
        if (length < 1.0E-3D || alpha <= 0.01D) {
            return;
        }
        Vec3 axis = span.multiply(1.0D / length);
        Vec3 across = Math.abs(axis.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : CueKit.side(axis);
        Vec3 middle = from.add(span.multiply(0.5D));
        k.mesh(slot, WorldMeshes.card(LINE, middle, new double[]{0.03D, 0.03D}, new double[]{length * 0.5D, -length * 0.5D})
                .axis(axis).across(across).tint(tint).alpha(alpha));
    }
}
