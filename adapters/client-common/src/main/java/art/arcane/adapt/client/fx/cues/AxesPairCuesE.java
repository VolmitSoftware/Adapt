package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Brewing: Steeped Edge, Drawn Venom and Sundered Brew. The axe draws the
 * action in steel; the brew draws the result in the colour of the potion's effects.
 */
final class AxesPairCuesE {
    private static final Rgb STRIPPED = new Rgb(138, 138, 138);
    private static final double SIDEWAYS = 0.15D;

    private AxesPairCuesE() {
    }

    static void register(CueSet cues) {
        cues.cue("steeped_edge", 18, AxesPairCuesE::steepedEdge);
        cues.cue("drawn_venom", 16, AxesPairCuesE::drawnVenom);
        cues.cue("sundered_brew", 12, AxesPairCuesE::sunderedBrew);
    }

    /**
     * Steeped Edge. With flag {@code coat}: dust in the potion's {@code potion} colour pours from the off hand onto the
     * axe head, a swirl in that colour winds round the head and a steel ring flares round it, then the head drips.
     * Otherwise a hit: a ring in the potion colour spreads round the struck body, {@code height} tall and {@code width}
     * wide, with a small splash of dust and a soft break of glass.
     */
    static void steepedEdge(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        int tint = potion.packed();
        if (!k.flag("coat")) {
            splash(k, potion, k.number("height", 1.8D), k.number("width", 0.6D), 1.0D);
            if (k.at(0)) {
                k.sound("minecraft:entity.splash_potion.break", 0.35D, 1.5D);
            }
            return;
        }
        Vec3 head = k.toolHead();
        Vec3 axis = k.toolAxis();
        if (k.age() < 8 && k.every(2)) {
            Vec3 bottle = k.handPoint(false).add(0.0D, 0.1D, 0.0D);
            k.line(k.dust(potion, 0.6F), bottle, head, 4, new Vec3(0.0D, -0.02D, 0.0D));
        }
        double fade = k.firstPersonFade(head);
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, tint, head.subtract(axis.multiply(0.25D)), axis, 0.16D, 0.5D, k.age() * 0.6D,
                GearMeshes.life(k, 3, 6) * 0.8D * fade);
        double share = GearMeshes.window(k, 0, 6);
        if (share >= 0.0D) {
            k.mesh(2, WorldMeshes.disc(MeshArt.BAND, head, 0.1D, 0.16D + 0.08D * share).axis(axis).segments(20)
                    .tint(AxesArt.STEEL).alpha(GearMeshes.flare(share) * 0.7D * fade));
        }
        if (k.age() >= 6 && k.every(3)) {
            k.point(k.dust(potion, 0.5F), head.add(axis.multiply(k.gauss(0.08D))), new Vec3(0.0D, -0.03D, 0.0D));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.empty", 0.8D, 1.0D);
        }
    }

    /**
     * Drawn Venom. By default the drawn effect leaves the body: a swirl in the {@code potion} colour lifts off the body
     * and fades while another winds up on the axe head, with dust streaming from body to head. With flag {@code hit}: a
     * small quiet splash on the struck body, {@code height} tall and {@code width} wide.
     */
    static void drawnVenom(CueKit k) {
        Rgb potion = k.color("potion", SkillMaterial.BREWING_GLASS);
        int tint = potion.packed();
        if (k.flag("hit")) {
            splash(k, potion, k.number("height", 1.8D), k.number("width", 0.6D), 0.55D);
            if (k.at(0)) {
                k.sound("minecraft:entity.splash_potion.break", 0.25D, 1.7D);
            }
            return;
        }
        Vec3 body = k.anchor().add(0.0D, 1.0D, 0.0D);
        Vec3 view = k.firstPersonActor() ? k.handView(true) : null;
        Vec3 head = view == null ? k.toolHead() : view;
        Vec3 axis = view == null ? k.toolAxis() : k.camera().up();
        double travel = Math.min(1.0D, k.age() / 10.0D);
        double fade = k.firstPersonFade(head);
        if (view == null) {
            GearMeshes.swirl(k, 0, GearMeshes.SWIRL, tint, k.anchor(), Vec3.UP, 0.45D, 1.6D, k.age() * 0.7D,
                    GearMeshes.life(k, 2, 8) * (1.0D - travel) * 0.8D);
        }
        GearMeshes.swirl(k, 1, GearMeshes.SWIRL, tint, head.subtract(axis.multiply(0.25D)), axis, 0.14D, 0.5D, k.age() * 0.6D,
                GearMeshes.life(k, 8, 6) * travel * 0.85D * fade);
        if (k.age() < 10) {
            Vec3 side = CueKit.side(k.look());
            for (int lag = 0; lag < 3; lag++) {
                double t = Math.max(0.0D, travel - lag * 0.06D);
                Vec3 at = body.add(head.subtract(body).multiply(t)).add(side.multiply(Math.sin(t * 6.0D + lag) * SIDEWAYS * (1.0D - t)));
                k.point(k.dust(potion, 0.6F), at, Vec3.ZERO);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:item.bottle.fill", 0.8D, 1.1D);
        }
    }

    /**
     * Sundered Brew. A swirl winds up the struck body, {@code height} tall, in the colour of what it carried ({@code from})
     * and turns to {@code to} through the cue, a counter swirl taking over as it flips; with flag {@code cleared} a steel
     * ring flashes round the chest and a few flakes of {@code to} fall away, and a crack of glass lands once.
     */
    static void sunderedBrew(CueKit k) {
        Rgb from = k.color("from", SkillMaterial.BREWING_GLASS);
        Rgb to = k.color("to", STRIPPED);
        double height = Math.max(0.5D, k.number("height", 1.8D));
        int raised = Math.max(0, Math.min(3, k.integer("raised", 0)));
        double flip = Math.min(1.0D, k.age() / (double) Math.max(1, k.lifetime() - 1));
        double radius = 0.35D + 0.06D * raised;
        GearMeshes.swirl(k, 0, GearMeshes.SWIRL, mix(from, to, flip), k.anchor(), Vec3.UP, radius, height, k.age() * 0.7D,
                GearMeshes.life(k, 2, 4) * (1.0D - 0.5D * flip));
        GearMeshes.swirl(k, 1, GearMeshes.SWIRL, to.packed(), k.anchor(), Vec3.UP, radius + 0.1D, height, -k.age() * 0.5D,
                GearMeshes.life(k, 4, 4) * flip * 0.8D);
        double share = GearMeshes.window(k, 0, 5);
        if (k.flag("cleared") && share >= 0.0D) {
            k.mesh(2, WorldMeshes.disc(MeshArt.BAND, k.anchor().add(0.0D, height * 0.6D, 0.0D), radius, radius + 0.06D + 0.3D * share)
                    .segments(20).tint(AxesArt.STEEL).alpha(GearMeshes.flare(share) * 0.7D));
        }
        if (k.at(2)) {
            k.scatter(k.dust(to, 0.6F), k.anchor().add(0.0D, height * 0.6D, 0.0D), k.flag("cleared") ? 6 : 3, 0.3D, 0.04D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.glass.break", 0.6D, 1.4D);
        }
    }

    /** A ring and a puff of dust of {@code potion} round the body of a struck creature, scaled by {@code strength}. */
    private static void splash(CueKit k, Rgb potion, double height, double width, double strength) {
        double body = width * 0.5D;
        Vec3 chest = k.anchor().add(0.0D, Math.max(0.5D, height) * 0.55D, 0.0D);
        double share = GearMeshes.window(k, 0, 6);
        if (share >= 0.0D) {
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, chest, body + 0.05D + 0.25D * share, body + 0.2D + 0.45D * share)
                    .segments(24).tint(potion.packed()).alpha(GearMeshes.flare(share) * 0.7D * strength));
        }
        if (k.at(0)) {
            k.sphere(k.dust(potion, 0.6F), chest, body + 0.15D, (int) Math.round(8 * strength), 0.05D, false);
        }
    }

    private static int mix(Rgb from, Rgb to, double share) {
        int red = (int) Math.round(from.red() + (to.red() - from.red()) * share);
        int green = (int) Math.round(from.green() + (to.green() - from.green()) * share);
        int blue = (int) Math.round(from.blue() + (to.blue() - from.blue()) * share);
        return new Rgb(red, green, blue).packed();
    }
}
