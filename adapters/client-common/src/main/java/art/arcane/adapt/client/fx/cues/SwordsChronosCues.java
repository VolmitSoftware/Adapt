package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the Swords and Chronos pair: the replayed cuts of Echoed Wounds and the read blow of Read the Duel. */
final class SwordsChronosCues {
    private static final int BRASS = SkillMaterial.CHRONOS_BRASS.packed();
    private static final int GOLD = SkillMaterial.SWORDS_GOLD.packed();
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int CRACKS = 4;

    private SwordsChronosCues() {
    }

    static void register(CueSet cues) {
        cues.cue("echoed_wounds", 14, SwordsChronosCues::echoedWounds);
        cues.cue("read_the_duel", 12, SwordsChronosCues::readTheDuel);
    }

    /**
     * Echoed Wounds: amber crack lines open across the target's body as the rewind starts, and a tick later the same
     * cuts reopen as red slashes while the cracks fade out.
     */
    static void echoedWounds(CueKit k) {
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 chest = k.anchor().add(0.0D, height * 0.55D, 0.0D);
        double crack = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 3.0D), Math.max(0.0D, (7.0D - k.age()) / 5.0D));
        for (int index = 0; index < CRACKS && crack > 0.0D; index++) {
            double angle = index * 1.7D + 0.4D;
            Vec3 from = chest.add(Math.cos(angle) * 0.2D, 0.32D - 0.2D * index, Math.sin(angle) * 0.2D);
            Vec3 to = from.add(Math.cos(angle) * 0.35D, 0.28D, Math.sin(angle) * 0.35D);
            GearMeshes.strand(k, index, GearMeshes.STRAND, BRASS, from, to, 0.05D, 0.9D * crack, 0.0D);
        }
        Vec3 facing = CueKit.flat(k.heading());
        GearMeshes.slash(k, CRACKS, BLOOD, chest, Vec3.UP.add(0.4D, 0.0D, 0.2D).normalize(), facing, 0.7D, 110.0D, 80.0D, 1, 9);
        GearMeshes.slash(k, CRACKS + 1, BLOOD, chest.add(0.0D, -0.2D, 0.0D), Vec3.UP.add(-0.5D, 0.0D, 0.3D).normalize(), facing, 0.6D, 100.0D, -70.0D, 2, 8);
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.6D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.player.attack.sweep", 0.5D, 1.0D);
        }
    }

    /**
     * Read the Duel: a brass clock face opens at the foe's weapon, turns back one quarter and fades as the blow fizzles
     * through it, with a soft bell; when the answer is a riposte a gold glint runs along the wielder's blade.
     */
    static void readTheDuel(CueKit k) {
        Vec3 weapon = k.vector("foe", k.anchor().add(k.heading().multiply(1.5D)));
        Vec3 toward = k.anchor().subtract(weapon);
        Vec3 normal = toward.lengthSquared() < 1.0E-4D ? k.heading() : CueKit.flat(toward).normalize();
        double fade = Math.min(Math.min(1.0D, (k.age() + 1.0D) / 4.0D), Math.max(0.0D, (10.0D - k.age()) / 6.0D));
        GearMeshes.clock(k, 0, BRASS, weapon, normal, 0.35D, -0.4D * k.age(), 0.85D * fade);
        if (k.flag("riposte")) {
            BladeLine blade = BladeLine.of(k);
            if (blade != null) {
                GearMeshes.glint(k, 2, GOLD, blade.along(blade.reach(k)), 0.18D, 3, 6);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.note_block.bell", 0.3D, 1.4D);
        }
    }
}
