package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/** Ranged's cues for the abilities of the Blocking pair. */
final class RangedPairCuesB {
    private static final int PAVISE_TICKS = 10;
    private static final int BASH_TICKS = 12;
    private static final int CRIT_TICKS = 8;
    private static final int MARK_TICKS = 14;
    private static final int GRUDGE_TICKS = 10;
    private static final int MARK_SLASHES = 5;
    private static final Id OAK = Id.minecraft("oak_planks");
    private static final int SLATE = SkillMaterial.BLOCKING_SLATE.packed();
    private static final int BLOOD = SkillMaterial.HUNTER_BLOOD.packed();

    private RangedPairCuesB() {
    }

    static void register(CueSet cues) {
        cues.cue("pavise_archer", PAVISE_TICKS, RangedPairCuesB::paviseArcher);
        cues.cue("bash_shot", BASH_TICKS, RangedPairCuesB::bashShot);
        cues.cue("bash_crit", CRIT_TICKS, RangedPairCuesB::bashCrit);
        cues.cue("grudge_mark", MARK_TICKS, RangedPairCuesB::grudgeMark);
        cues.cue("grudge_seeker", GRUDGE_TICKS, RangedPairCuesB::grudgeSeeker);
    }

    /**
     * Pavise Archer: a slate shield face pops out in front of the off hand where the blow landed, with oak chips
     * flying off it. The block sound itself comes with the block.
     */
    static void paviseArcher(CueKit k) {
        Vec3 facing = CueKit.flat(GearMeshes.unit(k.vector("direction", k.look()), k.look())).normalize();
        boolean melee = k.flag("melee");
        Vec3 face = k.anchor().add(facing.multiply(0.3D));
        if (k.at(0)) {
            k.cone(k.block(OAK), face, facing, 55.0D, melee ? 3 : 6, 0.06D, 0.2D);
            k.sound("minecraft:block.wood.hit", 0.5D, melee ? 0.8D : 1.4D);
        }
        GearMeshes.targe(k, 0, SLATE, face, facing, 0.5D, 0, PAVISE_TICKS - 2);
    }

    /**
     * Bash Shot at the bashed attacker: a thud, a dust ring that spreads from its feet and slate dust skidding away
     * from the shield.
     */
    static void bashShot(CueKit k) {
        Vec3 away = CueKit.flat(GearMeshes.unit(k.vector("direction", k.look()), k.look())).normalize();
        Vec3 floor = k.groundAt(k.anchor());
        Vec3 feet = (floor == null ? k.anchor() : floor).add(0.0D, 0.05D, 0.0D);
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.BLOCKING_SLATE, 0.9F), feet, away.add(0.0D, 0.25D, 0.0D), 35.0D, 8, 0.1D, 0.3D);
            k.sound("minecraft:item.shield.block", 0.7D, 0.9D);
            k.sound("minecraft:block.wood.hit", 0.6D, 0.7D);
        }
        double share = k.age() / (double) BASH_TICKS;
        double outer = 0.3D + 1.1D * share;
        RangedArt.ring(k, 0, feet, Vec3.UP, Math.max(0.0D, outer - 0.2D), outer, SLATE, RangedArt.FLETCHING,
                0.5D * k.envelope(3, 6));
    }

    /** Bash Shot's answering shot: a bright streak off the hand along the arrow and a crit sparkle at the string. */
    static void bashCrit(CueKit k) {
        Vec3 along = GearMeshes.unit(k.vector("direction", k.look()), k.look());
        Vec3 hand = k.anchor();
        if (k.at(0)) {
            k.cone(k.brush("minecraft:crit"), hand.add(along.multiply(0.4D)), along, 25.0D, 8, 0.15D, 0.4D);
            k.sound("minecraft:entity.player.attack.crit", 0.4D, 1.5D);
        }
        GearMeshes.streak(k, 0, GearMeshes.STRAND, RangedArt.LIGHT, hand.add(along.multiply(0.5D)),
                hand.add(along.multiply(3.0D)), 0.06D, 0, CRIT_TICKS);
    }

    /**
     * Grudge Seeker's mark: one red splinter slash across the shield face for every shot it holds, up to five, fading
     * out, with a few red splinters thrown off the face.
     */
    static void grudgeMark(CueKit k) {
        Vec3 facing = CueKit.flat(GearMeshes.unit(k.vector("direction", k.look()), k.look())).normalize();
        Vec3 side = CueKit.side(facing);
        Vec3 face = k.anchor().add(facing.multiply(0.35D));
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), face, facing, 60.0D, 4, 0.04D, 0.15D);
        }
        int slashes = Math.max(1, Math.min(MARK_SLASHES, (int) Math.round(k.number("count", 1.0D))));
        double alpha = 0.7D * k.envelope(3, 6);
        for (int slash = 0; slash < slashes; slash++) {
            double lift = -0.3D + 0.15D * slash;
            Vec3 from = face.add(side.multiply(-0.3D)).add(0.0D, lift + 0.2D, 0.0D);
            Vec3 to = face.add(side.multiply(0.3D)).add(0.0D, lift - 0.2D, 0.0D);
            GearMeshes.strand(k, slash, GearMeshes.STRAND, BLOOD, from, to, 0.03D, alpha, 0.0D);
        }
    }

    /**
     * Grudge Seeker's release: a streak along the shot, crimson when the arrow seeks and fletching green when it does
     * not, thicker for each grudge, with a raised anvil clang.
     */
    static void grudgeSeeker(CueKit k) {
        Vec3 along = GearMeshes.unit(k.vector("direction", k.look()), k.look());
        Vec3 hand = k.anchor();
        int grudges = Math.max(1, (int) Math.round(k.number("count", 1.0D)));
        int tint = k.flag("seeks") ? BLOOD : RangedArt.FLETCHING;
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.HUNTER_BLOOD, 0.8F), hand.add(along.multiply(0.4D)), along, 20.0D, 4 + grudges, 0.1D, 0.3D);
            k.sound("minecraft:block.anvil.land", 0.3D, 1.9D);
        }
        GearMeshes.streak(k, 0, GearMeshes.STRAND, tint, hand.add(along.multiply(0.5D)), hand.add(along.multiply(3.5D)),
                0.04D + 0.01D * grudges, 0, GRUDGE_TICKS);
    }
}
