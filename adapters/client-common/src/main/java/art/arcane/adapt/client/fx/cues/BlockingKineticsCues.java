package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Blocking's Kinetics pair cues. Recoil: the shield rim heats toward white as force is stored, and a release throws a
 * shock ring at the struck creature. Primed Smash: the mace head glows white after the parry, and the smash rings the
 * ground at the target's feet. Momentum Bash: a speed streak trails the thrown creature, a cracked face where it meets
 * a wall, and a puff of dust on each creature it bowls over.
 */
final class BlockingKineticsCues {
    static final int RECOIL_TICKS = 12;
    static final int PRIMED_SMASH_TICKS = 30;
    static final int MOMENTUM_BASH_TICKS = 20;
    private static final Id SHOCK = Shells.texture("impact");
    private static final Vec3 NORTH = new Vec3(0.0D, 0.0D, 1.0D);
    private static final double MACE_HEAD = 0.35D;
    private static final int RING_TICKS = 8;

    private BlockingKineticsCues() {
    }

    static void register(CueSet cues) {
        cues.cue("recoil", RECOIL_TICKS, BlockingKineticsCues::recoil);
        cues.cue("primed_smash", PRIMED_SMASH_TICKS, BlockingKineticsCues::primedSmash);
        cues.cue("momentum_bash", MOMENTUM_BASH_TICKS, BlockingKineticsCues::momentumBash);
    }

    /**
     * Recoil. Phase 0, on the defender: the shield rim glows from slate toward white by {@code charge}, the share of the
     * cap now stored, facing {@code dir}. Phase 1, at the struck creature's feet: a shock ring of {@code radius} and a
     * flash of impact under it.
     */
    static void recoil(CueKit k) {
        if (k.integer("phase", 1) == 0) {
            double charge = Math.max(0.0D, Math.min(1.0D, k.number("charge", 0.0D)));
            Vec3 facing = BlockingCues.unitLevel(k.vector("dir", null), BlockingCues.unitLevel(k.look(), NORTH));
            boolean firstPerson = k.firstPersonActor();
            Vec3 face = firstPerson ? BlockingCues.innerRim(k) : BlockingCues.shieldPoint(k, facing);
            double scale = firstPerson ? 0.4D : 1.0D;
            int tint = BrewDrops.mix(SkillMaterial.BLOCKING_SLATE, SkillMaterial.KINETICS_IMPACT, 0.3D + 0.7D * charge);
            double glow = (0.45D + 0.5D * charge) * k.envelope(3, 6);
            if (glow > 0.0D) {
                k.mesh(0, BlockingCues.seam(face.add(facing.multiply(0.05D)), facing, scale, 1.0D).tint(tint).alpha(glow));
            }
            if (k.at(0)) {
                k.sound("minecraft:block.respawn_anchor.charge", 0.35D, 0.9D + 0.6D * charge);
            }
            return;
        }
        double radius = Math.max(0.5D, k.number("radius", 1.0D));
        Vec3 ground = k.ground().add(0.0D, 0.03D, 0.0D);
        double ring = GearMeshes.window(k, 0, RING_TICKS);
        if (ring >= 0.0D) {
            double out = 0.3D + radius * Shells.ease(ring);
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, ground, out * 0.8D, out).segments(32)
                    .tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha(0.8D * (1.0D - ring)));
        }
        double flash = GearMeshes.window(k, 0, 4);
        if (flash >= 0.0D) {
            k.mesh(1, WorldMeshes.disc(SHOCK, ground.add(0.0D, 0.01D, 0.0D), 0.0D, 0.25D + 0.2D * flash).segments(16)
                    .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(1.0D - flash));
        }
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.KINETICS_IMPACT, 0.8F), ground, radius * 0.6D, 10, 0.08D, 0.03D);
            k.sound("minecraft:item.mace.smash_ground", 0.8D, 1.0D);
        }
    }

    /**
     * Primed Smash. Phase 0, on the defender for {@code ticks}: a white glow sits on the mace head in the main hand, fading
     * in and out, with a low hum. Phase 1, at the target's feet: a heavy ring of {@code radius} rolls out with slate
     * chips thrown from the ground.
     */
    static void primedSmash(CueKit k) {
        if (k.integer("phase", 1) == 0) {
            int ticks = Math.max(1, Math.min(PRIMED_SMASH_TICKS, k.integer("ticks", PRIMED_SMASH_TICKS)));
            if (k.age() >= ticks) {
                return;
            }
            Vec3 head = maceHead(k);
            double glow = Math.min(Shells.ease((k.age() + 1.0D) / 3.0D), Shells.ease((ticks - k.age()) / 5.0D));
            k.mesh(0, WorldMeshes.sphere(MeshArt.BAND, head, 0.12D).segments(12).tint(SkillMaterial.KINETICS_AIR.packed()).alpha(0.55D * glow));
            k.mesh(1, WorldMeshes.disc(BlockingCues.EDGE_RING, head, 0.14D, 0.2D).axis(Vec3.UP).segments(16)
                    .tint(SkillMaterial.BLOCKING_GLASS.packed()).alpha(0.5D * glow));
            if (k.at(0)) {
                k.sound("minecraft:block.beacon.ambient", 0.6D, 0.6D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.5D));
        Vec3 ground = k.ground().add(0.0D, 0.03D, 0.0D);
        double ring = GearMeshes.window(k, 0, RING_TICKS + 2);
        if (ring >= 0.0D) {
            double out = 0.4D + radius * Shells.ease(ring);
            k.mesh(0, WorldMeshes.disc(BlockingCues.EDGE_RING, ground, out * 0.75D, out).segments(40)
                    .tint(SkillMaterial.KINETICS_IMPACT.packed()).alpha(0.85D * (1.0D - ring)));
        }
        TradeArt.chipsOut(k, 1, ground, null, BlockingCues.SLATE_BLOCK,
                TradeArt.Chips.settle(6, 0.08D, 0.14D, ground.y() - 0.03D).size(0.06D, 0.09D), k.age(), 14);
        if (k.at(0)) {
            k.ring(k.dust(SkillMaterial.KINETICS_IMPACT, 0.9F), ground, radius * 0.5D, 14, 0.1D, 0.04D);
            k.sound("minecraft:item.mace.smash_ground_heavy", 0.9D, 1.0D);
        }
    }

    /**
     * Momentum Bash. Phase 0, on the thrown creature for {@code ticks}: a short air streak trails it against {@code dir};
     * with no flight only the launch puff plays. Phase 1, where it met a wall: a cracked impact face across {@code dir}
     * and slate chips. Phase 2, on a creature it bowled over: a puff of dust at its feet.
     */
    static void momentumBash(CueKit k) {
        int phase = k.integer("phase", 0);
        if (phase == 2) {
            if (k.at(0)) {
                k.scatter(k.dust(SkillMaterial.BLOCKING_SLATE, 0.8F), k.ground().add(0.0D, 0.1D, 0.0D), 5, 0.3D, 0.03D);
            }
            return;
        }
        Vec3 dir = BlockingCues.unitLevel(k.vector("dir", null), NORTH);
        if (phase == 1) {
            Vec3 face = k.at(0.0D, 0.6D, 0.0D);
            double crack = GearMeshes.window(k, 0, 8);
            if (crack >= 0.0D) {
                TradeArt.fracture(k, 0, face, dir.multiply(-1.0D), 0.3D + 0.4D * Shells.ease(crack), Shells.ease(1.0D - crack));
            }
            if (k.at(0)) {
                k.cone(k.block(BlockingCues.SLATE_BLOCK), face, dir.multiply(-1.0D), 40.0D, 5, 0.06D, 0.18D);
                k.sound("minecraft:block.anvil.land", 0.35D, 0.6D);
            }
            return;
        }
        int ticks = Math.max(0, Math.min(MOMENTUM_BASH_TICKS, k.integer("ticks", 0)));
        Vec3 body = k.at(0.0D, 0.8D, 0.0D);
        if (k.age() < Math.max(4, ticks)) {
            double fade = Math.min(1.0D, Math.max(4, ticks) - k.age()) / 4.0D;
            GearMeshes.strand(k, 0, GearMeshes.STRAND, SkillMaterial.KINETICS_AIR.packed(), body,
                    body.subtract(dir.multiply(1.2D)), 0.12D, 0.6D * Math.min(1.0D, fade), k.age() * 0.2D);
        }
        if (k.at(0)) {
            k.cone(k.dust(SkillMaterial.KINETICS_AIR, 0.7F), body, dir.multiply(-1.0D), 25.0D, 4, 0.05D, 0.12D);
            k.sound("minecraft:entity.player.attack.knockback", 0.9D, 0.9D);
        }
    }

    /** The mace head in the main hand: the first-person hand view, else hand height beside the body, a little raised. */
    private static Vec3 maceHead(CueKit k) {
        Vec3 view = k.firstPersonActor() ? k.handView(true) : null;
        if (view != null) {
            return view.add(0.0D, MACE_HEAD * 0.5D, 0.0D);
        }
        Vec3 forward = BlockingCues.unitLevel(k.look(), NORTH);
        return k.anchor().add(0.0D, FxAnchors.HAND_HEIGHT + MACE_HEAD, 0.0D).add(forward.multiply(FxAnchors.HAND_FORWARD))
                .add(BrewDrops.hand(k, true).multiply(FxAnchors.HAND_SIDE));
    }
}
