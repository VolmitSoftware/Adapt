package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** Rift's coded cues for Next in Line and Hatchet Door; Splitting Arrival's stays in {@link RiftLinkCues}. */
final class RiftAxesCues {
    private static final int LIFE = 12;
    private static final int FADE_FROM = 7;
    private static final double SEAM_HEIGHT = 2.0D;
    private static final double SEAM_WIDTH = 0.8D;

    private RiftAxesCues() {
    }

    static void register(CueSet cues) {
        cues.cue("hatchet_door", LIFE, RiftAxesCues::hatchetDoor);
        cues.cue("next_in_line", LIFE, RiftAxesCues::nextInLine);
    }

    /**
     * A kill links on: bark splinters burst from the body toward where the killer went, more for the shred carried, a
     * violet dart runs from the body to the arrival and wood chips drop at the new feet.
     */
    private static void nextInLine(CueKit k) {
        Vec3 body = RiftArt.pathEnd(k);
        Vec3 chest = k.at(0.0D, 0.9D, 0.0D);
        Vec3 onward = RiftArt.unit(chest.subtract(body), Vec3.UP);
        int carried = Math.max(0, Math.min(AxesArt.MAX_FLAKES, k.integer("stacks", 0)));
        AxesArt.splinters(k, 0, body, onward, 4 + carried, AxesArt.BARK, 0.14D, 0, FADE_FROM, LIFE - 1);
        AxesArt.splinters(k, 16, k.at(0.0D, 0.2D, 0.0D), Vec3.UP, 3, AxesArt.BARK, 0.08D, 1, FADE_FROM, LIFE - 1);
        if (k.at(0)) {
            RiftArt.streak(k, body, chest, SkillMaterial.RIFT_VIOLET.packed());
            k.scatter(k.dust(SkillMaterial.RIFT_PINPRICK, 0.8F), body, 3, 0.2D, 0.03D);
            k.sound("minecraft:item.axe.strip", 0.6D, 1.0D);
        }
        if (k.at(1)) {
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 1.2D);
        }
    }

    /** The player steps out of a violet seam where the axe struck, bark splinters spilling from it. */
    private static void hatchetDoor(CueKit k) {
        Vec3 facing = RiftArt.unit(CueKit.flat(k.vector("direction", Vec3.ZERO)), k.heading());
        Vec3 seam = k.at(0.0D, SEAM_HEIGHT * 0.5D, 0.0D);
        if (k.at(0)) {
            RiftArt.tear(k, seam, facing, SEAM_HEIGHT, SEAM_WIDTH, 1.0D, SkillMaterial.RIFT_VIOLET.packed());
            k.sound("minecraft:entity.enderman.teleport", 0.6D, 0.9D);
        }
        AxesArt.splinters(k, 0, seam, facing, 5, AxesArt.BARK, 0.12D, 1, FADE_FROM, LIFE - 1);
        if (k.at(1)) {
            k.sound("minecraft:item.axe.strip", 0.4D, 1.1D);
        }
    }
}
