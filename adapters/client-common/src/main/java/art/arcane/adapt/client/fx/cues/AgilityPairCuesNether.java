package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Agility pair cues with Nether: Hellbounce's returned shot, Ember Wake's cooling crust and Blast Off's ring. */
final class AgilityPairCuesNether {
    static final int BOUNCE_TICKS = 12;
    static final int WAKE_TICKS = 90;
    static final int BLAST_TICKS = 14;
    private static final int TRACER_TICKS = 10;
    private static final int RING_TICKS = 8;
    private static final int SMOKE_PUFFS = 4;

    private AgilityPairCuesNether() {
    }

    static void register(CueSet cues) {
        cues.cue("hellbounce", BOUNCE_TICKS, AgilityPairCuesNether::hellbounce);
        cues.cue("ember_wake", WAKE_TICKS, AgilityPairCuesNether::emberWake);
        cues.cue("blast_off", BLAST_TICKS, AgilityPairCuesNether::blastOff);
    }

    /**
     * A pale air streak sweeps past the runner's side where the shot missed, then an ember tracer runs from chest
     * height back toward the shooter and burns out.
     */
    static void hellbounce(CueKit k) {
        int air = k.color("air", SkillMaterial.AGILITY_AIR).packed();
        int ember = k.color("ember", SkillMaterial.NETHER_EMBER).packed();
        Vec3 to = k.vector("to", k.heading().multiply(6.0D));
        Vec3 chest = k.at(0.0D, 1.1D, 0.0D);
        Vec3 side = CueKit.side(AgilityArt.flatUnit(to, k.heading()));
        if (k.age() < 5) {
            Vec3[] streak = {side.multiply(0.5D).add(0.0D, 0.3D, 0.0D), side.multiply(0.6D),
                    side.multiply(0.45D).add(0.0D, -0.4D, 0.0D)};
            k.mesh(0, WorldMeshes.ribbon(AgilityArt.SOLID, chest, streak, new double[]{0.001D, 0.05D, 0.001D})
                    .tint(air).alpha(AgilityArt.fade(k.age(), 2, 5) * k.nearCamera(chest)));
        }
        double t = Math.min(1.0D, (k.age() + 1.0D) / TRACER_TICKS);
        Vec3 head = chest.add(to.subtract(new Vec3(0.0D, 1.1D, 0.0D)).multiply(t));
        k.mesh(1, WorldMeshes.sprite(AgilityArt.SOLID, head, 0.3D, 0.3D).tint(ember)
                .alpha(AgilityArt.fade(k.age(), TRACER_TICKS - 2, BOUNCE_TICKS) * k.nearCamera(head)));
        if (k.at(0)) {
            k.scatter(k.brush("flame"), chest, k.count(4), 0.2D, 0.03D);
            k.sound("minecraft:entity.ghast.shoot", 0.9D, 0.6D);
        }
    }

    /** A flat crust patch where the runner stepped, glowing ember and cooling dark over the wake's life, then sinking. */
    static void emberWake(CueKit k) {
        int life = Math.max(1, Math.min(WAKE_TICKS - NetherFootCues.CRUST_SINK, k.integer("life", 40)));
        double yaw = Math.abs(k.seed()) % 360L;
        NetherFootCues.crust(k, List.of("ember_wake", k.seed()), k.ground(), yaw, 0.55D, life, k.age());
        if (k.at(0)) {
            k.scatter(k.brush("small_flame"), k.ground().add(0.0D, 0.1D, 0.0D), k.count(2), 0.15D, 0.01D);
            if (Math.abs(k.seed()) % 3L == 0L) {
                k.sound("minecraft:block.fire.ambient", 0.3D, 1.2D);
            }
        }
    }

    /**
     * A short flash at the take-off, an ember ring that runs out along the ground to the blast radius and cools, and a
     * few smoke puffs rising after the jumper.
     */
    static void blastOff(CueKit k) {
        int ember = k.color("ember", SkillMaterial.NETHER_EMBER).packed();
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.ground().add(0.0D, 0.02D, 0.0D);
        if (k.age() < 3) {
            Vec3 core = ground.add(0.0D, 0.4D, 0.0D);
            k.mesh(0, WorldMeshes.sphere(AgilityArt.SOLID, core, 0.6D - 0.15D * k.age()).tint(ember)
                    .alpha((1.0D - k.age() / 3.0D) * k.nearCamera(core)));
        }
        if (k.age() < RING_TICKS + 4) {
            double grow = Math.min(1.0D, (k.age() + 1.0D) / RING_TICKS);
            double outer = 0.4D + (radius - 0.4D) * grow;
            int tint = NetherFootCues.cooling(Math.max(0.0D, (k.age() - RING_TICKS * 0.5D) / RING_TICKS));
            k.mesh(1, WorldMeshes.disc(AgilityArt.SOLID, ground, Math.max(0.0D, outer - 0.35D), outer).segments(32)
                    .tint(tint).alpha(AgilityArt.fade(k.age(), RING_TICKS, RING_TICKS + 4)));
        }
        for (int i = 0; i < SMOKE_PUFFS; i++) {
            int born = i * 2;
            if (k.age() < born) {
                continue;
            }
            int age = k.age() - born;
            Vec3 puff = ground.add(0.0D, 0.6D + 0.55D * (born + age * 0.5D), 0.0D);
            double size = Math.min(0.3D, 0.2D + 0.02D * age);
            k.mesh(2 + i, WorldMeshes.sprite(AgilityArt.SOLID, puff, size, size)
                    .tint(SkillMaterial.NETHER_CRUST.packed()).alpha(0.6D * AgilityArt.fade(age, 3, 8) * k.nearCamera(puff)));
        }
        if (k.at(0)) {
            k.cone(k.brush("cloud"), ground, new Vec3(0.0D, 1.0D, 0.0D), 50.0D, k.count(4), 0.1D, 0.3D);
            k.sound("minecraft:entity.generic.explode", 0.9D, 1.1D);
        }
    }
}
