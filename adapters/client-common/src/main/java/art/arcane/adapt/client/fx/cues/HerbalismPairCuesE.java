package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of Herbalism's abilities with Axes: crumbs flying from each cleaved monster to the player's mouth, Harvest
 * Moon's golden ring running out across a grove as the trunks fall, and honey running down a coated creature or pooled
 * as amber glue under one stuck fast.
 */
final class HerbalismPairCuesE {
    private static final int SUPPER_TICKS = 12;
    private static final int SUPPER_FLIGHT = 8;
    private static final int MOST_CRUMBS = 5;
    private static final double MOUTH = 1.45D;
    private static final int MOON_TICKS = 24;
    private static final int MOON_SPREAD = 16;
    private static final int HONEY_TICKS = 60;
    private static final int DRIP_PERIOD = 20;
    private static final int DRIPS = 3;

    private HerbalismPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("cleavers_supper", SUPPER_TICKS, HerbalismPairCuesE::cleaversSupper);
        cues.cue("lumber_moon", MOON_TICKS, HerbalismPairCuesE::lumberMoon);
        cues.timed("honeyed_edge", HONEY_TICKS, HerbalismPairCuesE::honeyedEdge);
    }

    /**
     * Crumbs lift off the struck mob one a tick and arc to the player's mouth, shrinking as they arrive; bark splinters
     * kick off the cut, and the first mob of a swing carries the one eat sound when its crumbs land.
     */
    static void cleaversSupper(CueKit k) {
        Vec3 from = k.anchor();
        Vec3 feet = k.entity("player");
        Vec3 mouth = feet == null ? from.add(0.0D, 0.5D, 0.0D) : feet.add(0.0D, MOUTH, 0.0D);
        boolean self = k.firstPersonSelf("player");
        int crumbs = Math.max(1, Math.min(MOST_CRUMBS, k.integer("crumbs", 1)));
        Vec3 side = CueKit.side(CueKit.flat(mouth.subtract(from)));
        for (int crumb = 0; crumb < crumbs; crumb++) {
            double t = (k.age() - crumb) / (double) SUPPER_FLIGHT;
            if (t < 0.0D || t > 1.0D) {
                continue;
            }
            double eased = Shells.ease(t);
            double sway = (crumb % 2 == 0 ? 1.0D : -1.0D) * 0.15D * Math.sin(Math.PI * t);
            Vec3 at = from.add(mouth.subtract(from).multiply(eased)).add(0.0D, 0.45D * Math.sin(Math.PI * t), 0.0D)
                    .add(side.multiply(sway));
            double size = 0.07D * (t > 0.75D ? (1.0D - t) / 0.25D : 1.0D);
            double alpha = self ? k.nearCamera(at) : 1.0D;
            int tint = (crumb % 2 == 0 ? SkillMaterial.HERBALISM_ROOT : SkillMaterial.HERBALISM_POLLEN).packed();
            Quat turn = Quat.axisAngle(0.0F, 1.0F, 0.0F, (float) (crumb * 1.3D + k.age() * 0.4D));
            k.mesh(crumb, WorldMeshes.box(at, new Transform(new Vec3(-size * 0.5D, 0.0D, -size * 0.5D), turn,
                    new Vec3(size, size, size), Quat.IDENTITY)).tint(tint).alpha(alpha));
        }
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.AXES_BARK, 0.6F), from, 3, 0.12D, 0.03D);
        }
        if (k.flag("voice") && k.at(SUPPER_FLIGHT)) {
            k.sound(Id.minecraft("entity.generic.eat"), mouth, 0.35D, 1.1D);
        }
    }

    /**
     * A golden band runs out along the ground from the stroke at the felling speed, as far as the stroke reached, with
     * bark chips kicked up at its edge, then fades.
     */
    static void lumberMoon(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 6.0D));
        double speed = Math.max(0.1D, k.number("speed", 1.0D));
        int trees = Math.max(0, k.integer("trees", 0));
        int reachTick = Math.min(MOON_SPREAD, Math.max(1, (int) Math.ceil(radius / speed)));
        Vec3 ground = k.groundAt(k.anchor(), 6);
        Vec3 at = ground == null ? k.anchor() : ground;
        double grow = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / reachTick));
        double ring = 0.5D + (radius - 0.5D) * grow;
        double fade = k.age() <= reachTick ? 1.0D : Math.max(0.0D, 1.0D - (k.age() - reachTick) / (double) (MOON_TICKS - reachTick));
        double alpha = 0.55D * fade * Looks.strength(k, 2, 6);
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, CueKit.GROUND_LIFT, 0.0D), ring, 0.0D, 0.12D)
                .axis(Vec3.UP).tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(alpha));
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, at.add(0.0D, CueKit.GROUND_LIFT, 0.0D), ring * 0.92D, 0.0D, 0.04D)
                .axis(Vec3.UP).tint(SkillMaterial.AXES_BARK.packed()).alpha(alpha * 0.6D));
        if (k.age() <= reachTick && k.every(3)) {
            int chips = Math.min(6, 2 + trees);
            for (int chip = 0; chip < chips; chip++) {
                Vec3 out = HerbalismArt.round(chip * 360.0D / chips + k.age() * 11.0D);
                k.point(k.dust(SkillMaterial.AXES_BARK, 0.7F), at.add(out.multiply(ring)).add(0.0D, 0.1D, 0.0D),
                        out.multiply(0.02D).add(0.0D, 0.04D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.axe.strip", 0.8D, 0.7D);
        }
    }

    /**
     * Coat: beads of honey run down the creature's sides on a loop for the coat's ticks, a vanilla honey drip falling
     * from each now and then. Stuck: a pool of amber glue spreads under its feet for the hold.
     */
    static void honeyedEdge(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        double width = Math.max(0.3D, k.number("width", 0.6D));
        Vec3 feet = k.anchor();
        double alpha = Looks.strength(k, 3, 5) * k.firstPersonFade(feet.add(0.0D, height * 0.5D, 0.0D));
        if (k.flag("stuck")) {
            Vec3 ground = k.groundAt(feet);
            Vec3 floor = (ground == null ? feet : ground).add(0.0D, CueKit.GROUND_LIFT, 0.0D);
            double spread = width * (0.6D + 0.3D * Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D)));
            k.mesh(0, WorldMeshes.disc(MeshArt.RIPPLE, floor, 0.0D, spread).axis(Vec3.UP)
                    .tint(SkillMaterial.AXES_AMBER.packed()).alpha(0.6D * alpha));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, floor, spread * 0.8D, 0.0D, 0.15D).axis(Vec3.UP)
                    .tint(SkillMaterial.HERBALISM_POLLEN.packed()).alpha(0.5D * alpha));
            if (k.at(0)) {
                k.sound("minecraft:block.honey_block.step", 0.8D, 0.8D);
            }
            return;
        }
        for (int drip = 0; drip < DRIPS; drip++) {
            double phase = ((k.age() + drip * 7) % DRIP_PERIOD) / (double) DRIP_PERIOD;
            Vec3 out = HerbalismArt.round(drip * 120.0D + 30.0D).multiply(width * 0.5D);
            Vec3 at = feet.add(out).add(0.0D, height * (0.9D - 0.75D * Shells.ease(phase)), 0.0D);
            k.mesh(drip, HerbalismArt.bead(at, 0.04D + 0.015D * phase, SkillMaterial.HERBALISM_POLLEN.packed(), 0.85D * alpha));
            if ((k.age() + drip * 7) % DRIP_PERIOD == DRIP_PERIOD - 1) {
                k.point(k.brush("minecraft:dripping_honey"), at, new Vec3(0.0D, -0.02D, 0.0D));
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.honey_block.slide", 0.7D, 1.0D);
        }
    }
}
