package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Hunter: Blood Up, Culling Throw and Brought Low. The axe draws the action in
 * steel; Hunter draws the wound in blood red.
 */
final class AxesHunterPairCues {
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();
    private static final int STEEL = SkillMaterial.AXES_STEEL.packed();

    static final int BLOOD_UP_TICKS = 10;

    private AxesHunterPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("blood_up", BLOOD_UP_TICKS, AxesHunterPairCues::bloodUp);
        cues.cue("culling_throw", 10, AxesHunterPairCues::cullingThrow);
        cues.cue("brought_low", 16, AxesHunterPairCues::broughtLow);
    }

    /**
     * Blood Up. A red ring opens round the axe in hand, facing the viewer, wider the closer {@code stacks} is to
     * {@code cap}, under a heartbeat that quickens toward the cap. In first person it is smaller and moved up and ahead,
     * to where the axe shows on the screen.
     */
    static void bloodUp(CueKit k) {
        int cap = Math.max(1, k.integer("cap", 6));
        double share = Math.min(1.0D, Math.max(1, k.integer("stacks", 1)) / (double) cap);
        Vec3 hand = k.anchor();
        boolean own = k.firstPersonActor();
        Vec3 centre = own ? hand.add(k.handSide(true).multiply(0.25D)).add(k.heading().multiply(0.4D)).add(0.0D, 0.25D, 0.0D) : hand;
        Vec3 facing = k.camera() != null ? k.camera().position().subtract(centre) : k.heading();
        double open = 0.6D + 0.4D * Math.min(1.0D, (k.age() + 1.0D) / 4.0D);
        double radius = (0.16D + 0.26D * share) * (own ? 0.6D : 1.0D) * open;
        double line = own ? 0.02D : 0.035D;
        double alpha = 0.9D * Math.min(1.0D, (BLOOD_UP_TICKS - k.age()) / 4.0D);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, centre, radius - line, radius + line).axis(facing.normalize()).segments(32)
                .tint(BLOOD).alpha(alpha));
        if (k.at(0)) {
            k.scatter(k.dust(SkillMaterial.HUNTER_BLOOD, 0.3F + 0.2F * (float) share), hand, 1 + (int) Math.round(share * 3.0D),
                    0.08D, 0.01D);
            k.sound("minecraft:entity.warden.heartbeat", 0.5D, 0.8D + 0.6D * share);
        }
    }

    /**
     * Culling Throw. With flag {@code leap}: a red streak runs from the culled creature to the next one at offset
     * {@code x, y, z}, under a distant wolf howl. Otherwise, at a culled creature of {@code height}: a short red crack
     * opens on it and blood falls as it collapses, with the crit sound.
     */
    static void cullingThrow(CueKit k) {
        Vec3 from = k.anchor();
        if (k.flag("leap")) {
            Vec3 to = from.add(new Vec3(k.number("x", 0.0D), k.number("y", 0.0D), k.number("z", 1.0D)));
            GearMeshes.streak(k, 0, GearMeshes.STRAND, BLOOD, from, to, 0.05D, 0, 6);
            GearMeshes.streak(k, 1, GearMeshes.STRAND, STEEL, from, to, 0.02D, 1, 5);
            if (k.at(0)) {
                k.sound("minecraft:entity.wolf.howl", 0.25D, 1.2D);
            }
            return;
        }
        double height = Math.max(0.5D, k.number("height", 1.8D));
        GearMeshes.shock(k, 0, GearMeshes.SHOCK, BLOOD, from, 0.1D, 0.3D + height * 0.2D, 0, 8);
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.HUNTER_BLOOD, 0.5F), from, Vec3.UP.multiply(-1.0D), 35.0D, 6, 0.04D, 0.1D);
            k.sound("minecraft:entity.player.attack.crit", 0.9D, 0.7D);
        }
    }

    /**
     * Brought Low. A ring of steel shards drops from the beast's chest, {@code width} wide, to the ground over the cue
     * while a dull red ring shows once round it; anvil land pitched low and a short shield break. With flag
     * {@code slow}, the boss case, the red ring is left out.
     */
    static void broughtLow(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 2.0D));
        double radius = Math.max(0.5D, k.number("width", 1.0D) * 0.8D);
        double fall = Math.min(1.0D, k.age() / 12.0D);
        Vec3 ring = k.at(0.0D, height * 0.6D * (1.0D - fall), 0.0D);
        if (k.age() < 12 && k.every(2)) {
            k.ring(k.dust(SkillMaterial.AXES_STEEL, 0.5F), ring, radius, 10, 0.02D, -0.04D);
        }
        if (!k.flag("slow")) {
            GearMeshes.shock(k, 0, GearMeshes.STRAND, BLOOD, k.at(0.0D, height * 0.5D, 0.0D), radius * 0.9D, radius * 1.1D, 0, 10);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.anvil.land", 0.5D, 0.5D);
            k.sound("minecraft:item.shield.break", 0.6D, 0.8D);
        }
    }
}
