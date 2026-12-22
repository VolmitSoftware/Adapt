package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul and Axes pair cues drawn as geometry: Splintered Bones, Red Return and Reaper's Arc. */
final class TragOulAxesPairCues {
    private static final Vec3 CHIP = new Vec3(0.07D, 0.07D, 0.07D);
    private static final Vec3 SHARD = new Vec3(0.04D, 0.04D, 0.12D);
    private static final int MAX_CHIPS = 6;
    private static final double AXE_HEIGHT = 1.0D;

    private TragOulAxesPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("splintered_bones", 16, TragOulAxesPairCues::splinteredBones);
        cues.cue("red_return", 12, TragOulAxesPairCues::redReturn);
        cues.cue("reapers_arc", 14, TragOulAxesPairCues::reapersArc);
    }

    // Splintered Bones: bark and bone chips burst out of the corpse's nova, more of them for each shred stack it carried,
    // over a splash of blood on the ground. With no stacks it is only the dull crack of a shield knocked down.
    static void splinteredBones(CueKit k) {
        int stacks = Math.max(1, k.integer("stacks", 1));
        if (!k.flag("shield")) {
            int chips = Math.min(MAX_CHIPS, 2 + stacks);
            TragOulArt.pieces(k, 0, k.anchor(), null, chips, FxPiece.FRAGMENT, CHIP, AxesArt.BARK, 0.09D, 0.06D, 80.0D, 0, 8, 14,
                    1.0D);
            TragOulArt.pieces(k, MAX_CHIPS, k.anchor(), null, chips, FxPiece.FRAGMENT, CHIP, TragOulArt.IVORY, 0.08D, 0.07D, 80.0D,
                    0, 8, 14, 1.0D);
            Vec3 ground = k.ground();
            k.mesh(2 * MAX_CHIPS, WorldMeshes
                    .disc(TragOulArt.SPLAT, ground.add(0.0D, 0.02D, 0.0D), 0.0D, 0.35D + 0.08D * stacks)
                    .tint(TragOulArt.BLOOD).alpha(0.5D * TragOulArt.fade(k.age(), 6, 15)));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.shield.break", 0.6D, 0.6D);
        }
    }

    // Red Return: a taut red ribbon runs from the reeled mob to the axe as it flies home, and the ground scuffs under the
    // mob along the pull.
    static void redReturn(CueKit k) {
        Vec3 found = k.entity("mob");
        Vec3 mob = found == null ? k.anchor().add(0.0D, -0.9D, 0.0D) : found;
        Vec3 owner = k.entity("player");
        int ticks = Math.max(1, k.integer("ticks", 8));
        Vec3 from = k.vector("from", mob.add(0.0D, 0.0D, 4.0D));
        Vec3 chest = (owner == null ? mob.add(0.0D, 0.0D, -3.0D) : owner).add(0.0D, AXE_HEIGHT, 0.0D);
        double home = TragOulArt.clamp((k.age() + 1.0D) / ticks);
        Vec3 axe = from.add(chest.subtract(from).multiply(home));
        Vec3 body = mob.add(0.0D, 0.9D, 0.0D);
        double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 2.0D));
        double tail = TragOulArt.clamp((k.age() - ticks) / 4.0D);
        TragOulArt.link(k, 0, body, axe, head, tail, 0.0D, 0.05D, TragOulArt.BLOOD, 0.95D * TragOulArt.fade(k.age(), ticks, ticks + 4));
        if (k.age() < ticks) {
            TragOulArt.scuff(k, 1, mob, chest.subtract(mob), 0.9D, 0.5D, 0.5D);
            if (k.every(2)) {
                k.scatter(k.block(null), mob.add(0.0D, 0.05D, 0.0D), 1, 0.25D, 0.05D);
            }
        }
        if (k.flag("voice") && k.at(0)) {
            k.sound("minecraft:item.trident.return", 0.7D, 0.6D);
            k.sound("minecraft:entity.generic.drink", 0.3D, 0.8D);
        }
    }

    // Reaper's Arc: a dark red slash folds the executed mob, and a few bone chips burst from it.
    static void reapersArc(CueKit k) {
        double height = Math.max(0.6D, k.number("height", 1.8D));
        Vec3 heading = CueKit.flat(Vec3.fromRotation((float) k.number("yaw", 0.0D), 0.0F));
        double swing = Shells.ease((k.age() + 1.0D) / 4.0D);
        ElementLooks.slash(k, 0, k.anchor(), Vec3.UP, heading, 0.5D + height * 0.5D, 0.5D, Math.toRadians(-160.0D * swing),
                Looks.strength(k, 1.0D, 5.0D), TragOulArt.BLOOD);
        TragOulArt.pieces(k, 1, k.anchor(), null, 4, FxPiece.SHARD, SHARD, TragOulArt.IVORY, 0.08D, 0.08D, 80.0D, 0, 7, 12, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.crit", 0.6D, 0.8D);
            k.sound("minecraft:entity.skeleton.death", 0.5D, 0.6D);
        }
    }
}
