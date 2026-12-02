package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Trail Pearl's tether: a blood-red rope from the pearl in flight to the trailed prey, with a mark where it will land. */
final class TrailPearlTether {
    private static final int BLOOD = 0xB01818;

    private TrailPearlTether() {
    }

    static void draw(CueKit k) {
        Vec3 target = k.entity("target");
        if (target == null) {
            return;
        }
        Vec3 pearl = k.anchor();
        Vec3 end = target.add(0.0D, 0.9D, 0.0D);
        double length = end.distance(pearl);
        if (length < 0.2D) {
            return;
        }
        double fade = Shells.ease((k.age() + 1.0D) / 4.0D);
        GolemArt.rope(k::mesh, 0, 10, pearl, end, -Math.min(0.6D, length * 0.04D), 1.0D, 0.035D, k.age() * 0.3D, BLOOD, 0.9D * fade);
        k.mesh(10, GolemArt.mark(GolemArt.STAR, end, 0.45D + 0.08D * Math.sin(k.age() * 0.3D), k.age() * 0.05D, BLOOD, 0.8D * fade));
    }
}
