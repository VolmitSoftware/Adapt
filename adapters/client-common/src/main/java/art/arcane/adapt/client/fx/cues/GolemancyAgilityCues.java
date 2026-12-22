package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of the abilities Golemancy leads with Agility: Living Ledge, Pounce Order and Feint Reply. */
final class GolemancyAgilityCues {
    private static final int LEDGE_TICKS = 12;
    private static final int POUNCE_TICKS = 12;
    private static final int FEINT_TICKS = 10;
    private static final int CHUNKS = 6;
    private static final double CHUNK_GRAVITY = 0.06D;
    private static final int STONE = SkillMaterial.PICKAXE_STONE.packed();
    private static final int SNOW = SkillMaterial.SEABORNE_FOAM.packed();

    private GolemancyAgilityCues() {
    }

    static void register(CueSet cues) {
        cues.cue("living_ledge", LEDGE_TICKS, GolemancyAgilityCues::livingLedge);
        cues.cue("pounce_order", POUNCE_TICKS, GolemancyAgilityCues::pounceOrder);
        cues.cue("feint_reply", FEINT_TICKS, GolemancyAgilityCues::feintReply);
    }

    // Living Ledge

    /**
     * The golem's cupped hands swing up as copper plates under the player, and pale air streaks out behind the body along
     * the launch with a dust puff at the feet; a brace that staggered mobs sweeps a low air band round the hands. A latch
     * onto a golem's side is a leather scuff where the hand caught.
     */
    static void livingLedge(CueKit k) {
        Vec3 hands = k.vector("hands", k.at(0.0D, 1.4D, 0.0D));
        if (k.flag("latch")) {
            MotionArt.impact(k, 0, hands, 0.25D, 0, 6, SkillMaterial.AGILITY_LEATHER.packed());
            if (k.at(0)) {
                k.sound("minecraft:block.wool.step", 0.4D, 1.1D);
            }
            return;
        }
        Vec3 launch = k.vector("launch", Vec3.UP);
        Vec3 along = launch.lengthSquared() < 1.0E-6D ? Vec3.UP : launch.normalize();
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
        double swing = Shells.ease((k.age() + 1.0D) / 5.0D);
        Vec3 flat = CueKit.flat(along).lengthSquared() < 1.0E-6D ? k.heading() : CueKit.flat(along).normalize();
        Vec3 across = CueKit.side(flat).multiply(0.3D);
        for (int hand = 0; hand < 2; hand++) {
            Vec3 palm = hands.add(across.multiply(hand == 0 ? 1.0D : -1.0D)).add(0.0D, 0.5D * swing, 0.0D);
            Vec3 hinge = CueKit.side(flat);
            Quat tilt = Quat.axisAngle((float) hinge.x(), 0.0F, (float) hinge.z(), (float) (-1.2D * swing));
            k.mesh(hand, WorldMeshes.piece(palm, FxPiece.PLATE, new Transform(Vec3.ZERO, tilt, new Vec3(0.22D, 0.05D, 0.18D), Quat.IDENTITY))
                    .tint(SkillMaterial.GOLEMANCY_COPPER.packed()).alpha(fade));
        }
        Vec3 feet = k.at(0.0D, 0.1D, 0.0D);
        Vec3 behind = feet.subtract(along.multiply(1.6D));
        double near = k.nearCamera(feet);
        MotionArt.thrust(k, 2, behind, feet.add(0.0D, 0.9D, 0.0D), 0.12D * near, 0, 8, SkillMaterial.AGILITY_AIR.packed());
        MotionArt.gust(k, 3, k.ground(), 0.2D, 1.1D, 0, 8, SkillMaterial.AGILITY_AIR.packed());
        if (k.flag("staggered")) {
            MotionArt.sweep(k, 4, k.groundAt(hands).add(0.0D, 0.3D, 0.0D), flat, 2.5D, 300.0D, 0, 8,
                    SkillMaterial.AGILITY_AIR.packed());
        }
        if (k.at(0)) {
            k.cone(k.brush("minecraft:cloud"), feet, Vec3.UP, 60.0D, 5, 0.04D, 0.1D);
            k.sound("minecraft:entity.iron_golem.attack", 0.9D, 1.0D);
            if (k.flag("staggered")) {
                k.sound("minecraft:entity.player.attack.sweep", 0.6D, 0.6D);
            }
        }
    }

    // Pounce Order

    /**
     * The leap: a turquoise rune ring flashes under the golem's feet with a cloud kicked back from the push-off. The slam:
     * stone chunks break outward and settle, fissures split the ground and a ring of pale air rolls out; a frost golem's
     * chunks are packed snow.
     */
    static void pounceOrder(CueKit k) {
        Vec3 ground = k.ground();
        Vec3 toward = CueKit.flat(k.vector("toward", k.anchor()).subtract(k.anchor()));
        Vec3 heading = toward.lengthSquared() < 1.0E-6D ? k.heading() : toward.normalize();
        double fade = GolemArt.envelope(k.age(), k.lifetime(), 1.0D, 6.0D);
        if (!k.flag("landing")) {
            k.mesh(0, GolemArt.runeDisc(ground.add(0.0D, 0.03D, 0.0D), Vec3.UP, 0.4D, 0.9D, k.age() * 0.05D,
                    SkillMaterial.GOLEMANCY_RUNE.packed(), 0.7D * fade));
            if (k.at(0)) {
                k.cone(k.brush("minecraft:cloud"), ground.add(0.0D, 0.15D, 0.0D), heading.multiply(-1.0D).add(0.0D, 0.6D, 0.0D), 40.0D, 6,
                        0.06D, 0.14D);
                k.sound("minecraft:entity.iron_golem.attack", 0.8D, 0.9D);
            }
            return;
        }
        int tint = k.flag("frost") ? SNOW : STONE;
        double floor = ground.y() + 0.02D;
        for (int i = 0; i < CHUNKS; i++) {
            double angle = Math.PI * 2.0D * i / CHUNKS + MotionArt.seed(ground);
            Vec3 out = new Vec3(Math.cos(angle), 0.0D, Math.sin(angle));
            int age = k.age();
            Vec3 at = ground.add(out.multiply(0.4D + 0.12D * age)).add(0.0D, Math.max(0.0D, 0.25D * age - 0.5D * CHUNK_GRAVITY * age * age), 0.0D);
            Quat turn = Quat.axisAngle((float) -out.z(), 0.0F, (float) out.x(), (float) (age * 0.3D));
            k.mesh(i, WorldMeshes.piece(at.withY(Math.max(floor, at.y())), FxPiece.FRAGMENT,
                    new Transform(Vec3.ZERO, turn, new Vec3(0.12D, 0.1D, 0.1D), Quat.IDENTITY)).tint(tint).alpha(fade));
        }
        MotionArt.crack(k, CHUNKS, ground, 1.6D, 0, POUNCE_TICKS, STONE);
        MotionArt.gust(k, CHUNKS + 1, ground, 0.5D, 2.5D, 0, 8, SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.sound("minecraft:entity.player.big_fall", 0.5D, 0.8D);
        }
    }

    // Feint Reply

    /**
     * The answer: a short pale streak runs from the player's side to the golem and its eyes flash turquoise. The punch:
     * a copper flash at the contact point with sparks thrown back and a ring of air at the attacker's feet.
     */
    static void feintReply(CueKit k) {
        Vec3 golem = k.vector("golem", k.at(0.0D, 2.3D, 0.0D));
        if (!k.flag("punch")) {
            Vec3 side = k.at(0.0D, 1.0D, 0.0D);
            double near = k.nearCamera(side);
            MotionArt.thrust(k, 0, side, golem, 0.08D * near, 0, 6, SkillMaterial.AGILITY_AIR.packed());
            MotionArt.impact(k, 1, golem, 0.2D, 2, 6, SkillMaterial.GOLEMANCY_RUNE.packed());
            if (k.at(0)) {
                k.sound("minecraft:entity.iron_golem.step", 0.6D, 1.2D);
            }
            return;
        }
        Vec3 contact = k.at(0.0D, 1.0D, 0.0D);
        Vec3 back = golem.subtract(contact);
        Vec3 spray = back.lengthSquared() < 1.0E-6D ? Vec3.UP : back.normalize();
        MotionArt.impact(k, 0, contact, 0.35D, 0, 5, SkillMaterial.GOLEMANCY_COPPER.packed());
        MotionArt.gust(k, 1, k.ground(), 0.2D, 1.2D, 0, 8, SkillMaterial.AGILITY_AIR.packed());
        if (k.at(0)) {
            k.cone(k.brush("adapt:steel_spark", "minecraft:crit"), contact, spray, 50.0D, 5, 0.1D, 0.22D);
            k.sound("minecraft:entity.iron_golem.attack", 0.9D, 1.1D);
        }
    }
}
