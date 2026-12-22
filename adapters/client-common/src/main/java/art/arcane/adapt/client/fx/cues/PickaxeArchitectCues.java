package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.fx.ItemFlight;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The Pickaxes and Architect abilities: Tunnel Builder's cobble flying from the hand into each placed block, Cut to
 * Plan's chalk rectangle and foot-height dust wave, and Spanwork's rubble sliding out along the span. Pickaxe stone
 * does the work and Architect's chalk marks the result.
 */
final class PickaxeArchitectCues {
    static final int TUNNEL_BUILDER_TICKS = 16;
    static final int CUT_TO_PLAN_TICKS = 40;
    static final int SPANWORK_TICKS = 40;
    private static final Id COBBLESTONE = Id.minecraft("cobblestone");
    private static final int FADE_IN = 3;
    private static final int FADE_OUT = 5;
    private static final double EDGE_RADIUS = 0.03D;
    private static final double EDGE_LIFT = 0.02D;

    private PickaxeArchitectCues() {
    }

    static void register(CueSet cues) {
        cues.cue("tunnel_builder", TUNNEL_BUILDER_TICKS, PickaxeArchitectCues::tunnelBuilder);
        cues.cue("cut_to_plan", CUT_TO_PLAN_TICKS, PickaxeArchitectCues::cutToPlan);
        cues.cue("spanwork", SPANWORK_TICKS, PickaxeArchitectCues::spanwork);
    }

    /** One placed block: the cobble arcs from the hand, lands with a puff of chalk dust, and stairs settle with a step. */
    static void tunnelBuilder(CueKit k) {
        Id block = k.id("block", COBBLESTONE);
        Vec3 at = k.anchor();
        int land = 4 + Math.min(8, k.integer("index", 0) / 2);
        if (k.at(0)) {
            ItemFlight.launch(k, block, k.handPoint(true), at, land, 0.5D, 0.0D);
        }
        if (k.at(land)) {
            if (k.flag("first")) {
                k.sound("minecraft:block.stone.place", 0.5D, 0.9D);
            }
            if (k.flag("stair")) {
                k.sound("minecraft:block.stone.step", 0.4D, 1.1D);
            }
            for (int puff = 0; puff < 3; puff++) {
                k.point(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), at.add(k.gauss(0.3D), 0.5D, k.gauss(0.3D)),
                        new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
    }

    /** The chalk rectangle pulses white round the layer while a wave of block dust rolls out from the swung block. */
    static void cutToPlan(CueKit k) {
        Vec3 min = k.vector("min", k.anchor());
        Vec3 max = k.vector("max", k.anchor());
        double top = max.y() + EDGE_LIFT;
        double strength = Math.min(Shells.ease((k.age() + 1.0D) / FADE_IN), Shells.ease((k.lifetime() - k.age()) / (double) FADE_OUT))
                * (0.75D + 0.25D * Math.sin(k.age() * 0.5D));
        Vec3 a = new Vec3(min.x(), top, min.z());
        Vec3 b = new Vec3(max.x(), top, min.z());
        Vec3 c = new Vec3(max.x(), top, max.z());
        Vec3 d = new Vec3(min.x(), top, max.z());
        edge(k, 0, a, b, strength);
        edge(k, 1, b, c, strength);
        edge(k, 2, c, d, strength);
        edge(k, 3, d, a, strength);
        int total = Math.max(1, k.integer("ticks", 1));
        double share = Math.min(1.0D, (k.number("elapsed", 0.0D) + k.age()) / total);
        Vec3 origin = k.anchor();
        double far = Math.max(Math.max(Math.abs(max.x() - origin.x()), Math.abs(min.x() - origin.x())),
                Math.max(Math.abs(max.z() - origin.z()), Math.abs(min.z() - origin.z())));
        if (share < 1.0D) {
            double radius = Math.max(0.5D, far * share);
            Id block = k.id("block", COBBLESTONE);
            for (int dust = 0; dust < 6; dust++) {
                double turn = (dust + k.age() * 0.7D) * (Math.PI / 3.0D);
                Vec3 spot = new Vec3(origin.x() + Math.cos(turn) * radius, top, origin.z() + Math.sin(turn) * radius);
                if (spot.x() >= min.x() && spot.x() <= max.x() && spot.z() >= min.z() && spot.z() <= max.z()) {
                    k.point(k.block(block), spot, new Vec3(0.0D, 0.03D, 0.0D));
                }
            }
        }
        if (k.every(3) && share < 1.0D) {
            k.sound("minecraft:block.stone.break", 0.35D, 0.8D + 0.1D * (k.age() / 3 % 3));
        }
    }

    private static void edge(CueKit k, int slot, Vec3 from, Vec3 to, double strength) {
        Vec3 span = to.subtract(from);
        if (span.length() < 0.05D) {
            return;
        }
        k.mesh(slot, WorldMeshes.band(MeshArt.BAND, from, EDGE_RADIUS, 0.0D, span.length()).axis(span).segments(6)
                .repeat(1.0D).tint(SkillMaterial.ARCHITECT_CHALK.packed()).alpha(Math.max(0.0D, strength)));
    }

    /** The cut rubble runs out along the span, each block clicking down behind a chalk line that traces one tick ahead. */
    static void spanwork(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 to = k.vector("to", from);
        Id block = k.id("block", COBBLESTONE);
        int ticks = Math.max(1, k.integer("ticks", 1));
        double share = Math.min(1.0D, (k.age() + 1.0D) / ticks);
        double lead = Math.min(1.0D, share + 1.0D / ticks);
        Vec3 span = to.subtract(from);
        Vec3 head = from.add(span.multiply(lead));
        Vec3 ahead = head.subtract(from);
        double fade = Math.min(Shells.ease((k.age() + 1.0D) / FADE_IN), Shells.ease((k.lifetime() - k.age()) / (double) FADE_OUT));
        if (ahead.length() > 0.05D) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, from.add(0.0D, 0.55D, 0.0D), EDGE_RADIUS, 0.0D, ahead.length())
                    .axis(ahead).segments(6).repeat(1.0D).tint(SkillMaterial.ARCHITECT_CHALK.packed())
                    .alpha(0.6D * fade));
        }
        if (k.age() < ticks) {
            TradeArt.chipTrail(k, 1, from.add(0.0D, 0.6D, 0.0D), to.add(0.0D, 0.6D, 0.0D), block, 4, share, 0.12D);
            if (k.every(2)) {
                Vec3 spot = from.add(span.multiply(share));
                k.sound(Id.minecraft("block.stone.place"), spot, 0.35D, 0.9D + 0.05D * (k.age() / 2 % 4));
                k.point(k.dust(SkillMaterial.ARCHITECT_CHALK, 0.5F), spot.add(0.0D, 0.5D, 0.0D), new Vec3(0.0D, 0.02D, 0.0D));
            }
        }
    }
}
