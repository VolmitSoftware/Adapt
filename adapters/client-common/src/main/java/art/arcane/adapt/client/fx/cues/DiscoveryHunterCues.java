package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Hunter: brass chalk for what Discovery knows, Hunter's blood red where it bites. */
final class DiscoveryHunterCues {
    static final int MODE_MARK = 0;
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int CHALK = SkillMaterial.DISCOVERY_GLINT.packed();
    private static final double RING_RADIUS = 0.55D;
    private static final double HOP_HEIGHT = 0.6D;
    private static final int HOP_TICKS = 4;

    private DiscoveryHunterCues() {
    }

    static void register(CueSet cues) {
        cues.timed("sighted", 12, DiscoveryHunterCues::sighted);
        cues.cue("tripwire_instinct", 10, DiscoveryHunterCues::tripwireInstinct);
        cues.cue("known_prey", 8, DiscoveryHunterCues::knownPrey);
    }

    /**
     * Sighted. On the mark, a faint chalk ring at the quarry's feet that only the hunter sees, for as long as the quarry
     * holds. On a boon, Hunter's struck flash on the hunter: a blood-red band pulses round the chest with a low growl.
     */
    static void sighted(CueKit k) {
        if (k.integer("mode", MODE_MARK) == MODE_MARK) {
            if (!k.isSelf("viewer")) {
                return;
            }
            Vec3 floor = k.ground().add(0.0D, 0.03D, 0.0D);
            double alpha = 0.45D * DiscoveryArt.envelope(k.age(), 0, 3, k.lifetime(), 8);
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, floor, RING_RADIUS, 0.0D, 0.025D).segments(16).tint(CHALK).alpha(alpha));
            k.mesh(1, WorldMeshes.band(MeshArt.BAND, floor, RING_RADIUS + 0.01D, 0.025D, 0.035D).segments(16).tint(BLOOD)
                    .alpha(alpha));
            return;
        }
        double grow = Shells.ease((k.age() + 1.0D) / 3.0D);
        double alpha = 0.8D * DiscoveryArt.envelope(k.age(), 0, 1, k.lifetime(), 6);
        Vec3 chest = k.anchor().add(0.0D, 1.0D, 0.0D);
        if (!k.firstPersonActor()) {
            k.mesh(0, WorldMeshes.band(MeshArt.BAND, chest, 0.35D + 0.15D * grow, -0.06D, 0.06D).segments(12).tint(BLOOD)
                    .alpha(alpha));
        }
        if (k.at(0)) {
            k.sound("minecraft:entity.wolf.growl", 0.3D, 1.2D);
        }
    }

    /**
     * Tripwire Instinct: the snare hops from where it lay to the creature's feet in a short arc, a few sparks trailing,
     * then snaps shut on its legs as a blood-red ring with a tripwire click.
     */
    static void tripwireInstinct(CueKit k) {
        Vec3 feet = k.ground().add(0.0D, 0.05D, 0.0D);
        Vec3 start = feet.add(k.vector("from", Vec3.ZERO));
        if (k.age() < HOP_TICKS) {
            double t = Shells.ease((k.age() + 1.0D) / HOP_TICKS);
            Vec3 at = start.add(feet.subtract(start).multiply(t)).add(0.0D, HOP_HEIGHT * 4.0D * t * (1.0D - t), 0.0D);
            DiscoveryArt.star(k, 0, at, 0.08D, 1.0D);
            if (k.every(2)) {
                k.point(k.brush("adapt:insight_mote", "minecraft:crit").tint(SkillMaterial.DISCOVERY_BRASS), at, Vec3.ZERO);
            }
            return;
        }
        double close = Shells.ease((k.age() - HOP_TICKS + 1.0D) / 3.0D);
        double alpha = DiscoveryArt.envelope(k.age(), HOP_TICKS, 1, k.lifetime(), 4);
        k.mesh(1, WorldMeshes.band(MeshArt.BAND, feet, 0.5D - 0.2D * close, 0.0D, 0.12D).segments(10).tint(BLOOD)
                .alpha(alpha));
        if (k.at(HOP_TICKS)) {
            k.sound("minecraft:block.tripwire.click_on", 0.8D, 1.1D);
        }
    }

    /**
     * Known Prey: a red tally flicks over to the next creature of the studied species, a thin dust line running back to
     * the last one. Only the hunter sees it.
     */
    static void knownPrey(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        Vec3 head = k.anchor();
        Vec3 back = head.add(k.vector("from", Vec3.ZERO));
        double alpha = DiscoveryArt.envelope(k.age(), 0, 1, k.lifetime(), 5);
        if (k.at(0)) {
            MeshArt.tube(k, MeshArt.BAND, back, head, 0.015D, 6, BLOOD, 0.7D);
        }
        k.mesh(0, WorldMeshes.band(MeshArt.BAND, head.add(0.0D, 0.15D, 0.0D), 0.05D, -0.12D, 0.12D).segments(4).tint(BLOOD)
                .alpha(alpha));
        DiscoveryArt.star(k, 1, head.add(0.0D, 0.32D, 0.0D), 0.05D, alpha * 0.8D);
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.hat", 0.25D, 1.6D);
        }
    }
}
