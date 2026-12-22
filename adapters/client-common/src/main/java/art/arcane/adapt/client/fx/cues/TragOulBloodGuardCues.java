package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** Trag'Oul and Blocking pair cues drawn as geometry: Charnel Wall and Bone Riposte. */
final class TragOulBloodGuardCues {
    private static final Vec3 SHARD = new Vec3(0.03D, 0.03D, 0.10D);
    private static final Vec3 CHIP = new Vec3(0.06D, 0.06D, 0.06D);
    private static final int MAX_COLUMNS = 6;
    private static final double FACE_OFFSET = 0.55D;

    private TragOulBloodGuardCues() {
    }

    static void register(CueSet cues) {
        cues.cue("charnel_wall", 14, TragOulBloodGuardCues::charnelWall);
        cues.cue("bone_riposte", 12, TragOulBloodGuardCues::boneRiposte);
    }

    // Charnel Wall: a dark blood stain spreads over the wall's face with bone splinters laced in it and red dust seeping
    // down it. The second phase is a short red streak from a drained mob to the wall and on into the planter's chest.
    static void charnelWall(CueKit k) {
        if (k.integer("phase", 0) == 1) {
            charnelStreak(k);
            return;
        }
        int width = Math.max(1, k.integer("width", 5));
        int height = Math.max(1, k.integer("height", 3));
        Vec3 normal = TragOulArt.unit(new Vec3(k.number("fx", 0.0D), 0.0D, k.number("fz", 1.0D)), new Vec3(0.0D, 0.0D, 1.0D));
        Vec3 along = new Vec3(-normal.z(), 0.0D, normal.x());
        Vec3 face = k.anchor().add(normal.multiply(FACE_OFFSET)).add(0.0D, height / 2.0D, 0.0D);
        double alpha = 0.55D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * TragOulArt.fade(k.age(), 6, 14) * k.firstPersonFade(face);
        k.mesh(0, TragOulArt.laid(TragOulArt.SPLAT, face, normal, along, width, height / 2.0D).tint(TragOulArt.DARK_BLOOD)
                .alpha(alpha));
        int columns = Math.min(MAX_COLUMNS, width);
        if (k.age() < 4) {
            for (int column = 0; column < columns; column++) {
                double lateral = columns == 1 ? 0.0D : (column / (columns - 1.0D) - 0.5D) * (width - 1.0D);
                Vec3 top = k.anchor().add(normal.multiply(FACE_OFFSET)).add(along.multiply(lateral)).add(0.0D, height, 0.0D);
                k.line(k.dust(SkillMaterial.TRAGOUL_BLOOD, 0.8F), top, top.add(0.0D, -height, 0.0D), 5, Vec3.ZERO);
            }
        }
        TragOulArt.pieces(k, 1, face, normal, 4, FxPiece.SHARD, SHARD, TragOulArt.IVORY, 0.07D, 0.05D, 70.0D, 0, 8, 14, 1.0D);
        if (k.at(0)) {
            k.sound("minecraft:block.sculk.spread", 0.4D, 0.9D);
        }
    }

    private static void charnelStreak(CueKit k) {
        Vec3 mob = k.anchor();
        Vec3 wall = mob.add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        Vec3 chest = mob.add(k.number("px", 0.0D), k.number("py", 0.0D), k.number("pz", 0.0D));
        double near = k.firstPersonFade(mob);
        double toWall = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 3.0D));
        double wallTail = TragOulArt.clamp((k.age() - 3.0D) / 3.0D);
        TragOulArt.link(k, 0, mob, wall, toWall, wallTail, 0.1D, 0.04D, TragOulArt.BLOOD, 0.9D * near);
        double age = k.age() - 3.0D;
        double toPlayer = Shells.ease(TragOulArt.clamp((age + 1.0D) / 3.0D));
        double playerTail = TragOulArt.clamp((age - 3.0D) / 3.0D);
        TragOulArt.link(k, 1, wall, chest, toPlayer, playerTail, 0.15D, 0.04D, TragOulArt.BLOOD, 0.9D * near);
    }

    // Bone Riposte: on the cancel the shield rim flashes red. On the charged hit a bone white crack opens at the contact,
    // red chips burst out of it and a thread of blood runs back to the player's chest as the heal.
    static void boneRiposte(CueKit k) {
        if (k.integer("phase", 0) == 0) {
            Vec3 facing = TragOulArt.unit(k.heading(), new Vec3(0.0D, 0.0D, 1.0D));
            double alpha = 0.9D * Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * TragOulArt.fade(k.age(), 3, 9) * k.firstPersonFade(k.anchor());
            k.mesh(0, WorldMeshes.disc(TragOulArt.SOLID, k.anchor(), 0.2D, 0.26D).axis(facing).segments(14).tint(TragOulArt.BLOOD)
                    .alpha(alpha));
            if (k.at(0)) {
                k.sound("minecraft:item.shield.block", 0.5D, 1.2D);
            }
            return;
        }
        Vec3 chest = k.anchor().add(k.number("dx", 0.0D), k.number("dy", 0.0D), k.number("dz", 0.0D));
        double flash = Math.min(1.0D, (k.age() + 1.0D) / 2.0D) * TragOulArt.fade(k.age(), 2, 7);
        k.mesh(0, WorldMeshes.disc(TragOulArt.SOLID, k.anchor(), 0.0D, 0.22D).axis(TragOulArt.unit(chest.subtract(k.anchor()), Vec3.UP))
                .segments(10).tint(TragOulArt.IVORY).alpha(0.8D * flash));
        TragOulArt.pieces(k, 1, k.anchor(), null, 5, FxPiece.SHARD, SHARD, TragOulArt.IVORY, 0.1D, 0.08D, 80.0D, 0, 7, 12, 1.0D);
        TragOulArt.pieces(k, 8, k.anchor(), null, 4, FxPiece.FRAGMENT, CHIP, TragOulArt.BLOOD, 0.09D, 0.07D, 80.0D, 0, 7, 12, 1.0D);
        double head = Shells.ease(TragOulArt.clamp((k.age() + 1.0D) / 4.0D));
        double tail = TragOulArt.clamp((k.age() - 4.0D) / 4.0D);
        TragOulArt.link(k, 16, k.anchor(), chest, head, tail, 0.1D, 0.05D, TragOulArt.BLOOD, 0.9D * k.firstPersonFade(chest));
        if (k.at(0)) {
            k.sound("minecraft:entity.player.attack.strong", 0.7D, 0.8D);
        }
        if (k.at(2)) {
            k.sound("minecraft:entity.generic.drink", 0.4D, 1.2D);
        }
    }
}
