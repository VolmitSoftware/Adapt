package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Discovery: Weak Grain, Long Look and Hackles. The axe draws the action in
 * steel and bark; Discovery draws what is read in brass and glint.
 */
final class AxesDiscoveryPairCues {
    private static final int BRASS = SkillMaterial.DISCOVERY_BRASS.packed();
    private static final int GLINT = SkillMaterial.DISCOVERY_GLINT.packed();
    private static final int GLYPHS = 8;
    private static final Id GROWL = Id.minecraft("entity.wolf.growl");

    private AxesDiscoveryPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("weak_grain", 16, AxesDiscoveryPairCues::weakGrain);
        cues.cue("long_look", 30, AxesDiscoveryPairCues::longLook);
        cues.cue("hackles", 16, AxesDiscoveryPairCues::hackles);
    }

    /**
     * Weak Grain. A thin brass line traces up the struck body, {@code height} tall, until tick {@code crack}; then it
     * splits: a steel ring flares at the contact and flecks of bark and steel spring off. A page turn as the line
     * starts and a log split at the crack.
     */
    static void weakGrain(CueKit k) {
        double height = Math.max(0.5D, k.number("height", 1.8D));
        int crack = Math.max(1, k.integer("crack", 10));
        Vec3 contact = k.anchor();
        Vec3 low = contact.add(0.0D, -height * 0.4D, 0.0D);
        Vec3 high = contact.add(0.0D, height * 0.4D, 0.0D);
        if (k.age() < crack) {
            double grown = Math.min(1.0D, (k.age() + 1.0D) / crack);
            GearMeshes.strand(k, 0, GearMeshes.STRAND, BRASS, low, low.add(high.subtract(low).multiply(grown)), 0.04D,
                    0.85D * k.envelope(3, 0), k.age() * 0.1D);
        }
        double share = GearMeshes.window(k, crack, 6);
        if (share >= 0.0D) {
            GearMeshes.strand(k, 0, GearMeshes.STRAND, BRASS, low, high, 0.04D * (1.0D - share), 0.85D * (1.0D - share), 0.0D);
            k.mesh(1, WorldMeshes.disc(MeshArt.BAND, contact, 0.1D + 0.25D * share, 0.16D + 0.35D * share)
                    .axis(CueKit.flat(k.look())).segments(16).tint(AxesArt.STEEL).alpha(GearMeshes.flare(share) * 0.75D));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.6D, 1.2D);
        }
        if (k.at(crack)) {
            k.scatter(k.dust(SkillMaterial.AXES_STEEL, 0.6F), contact, 4, 0.2D, 0.08D);
            k.scatter(k.dust(SkillMaterial.AXES_BARK, 0.6F), contact, 3, 0.2D, 0.06D);
            k.sound("minecraft:item.axe.strip", 0.8D, 0.8D);
        }
    }

    /**
     * Long Look. A ring of pale glint eyes blooms on the ground at the impact and turns slowly, while a faint wave runs
     * out to {@code radius}, the reach the outlines spread to. An amethyst chime, then a spyglass.
     */
    static void longLook(CueKit k) {
        double radius = Math.max(1.0D, k.number("radius", 16.0D));
        Vec3 ground = k.anchor();
        double bloom = Math.min(1.0D, (k.age() + 1.0D) / 6.0D);
        double fade = GearMeshes.life(k, 4, 8);
        k.mesh(0, WorldMeshes.disc(MeshArt.BAND, ground, 1.0D * bloom, 1.15D * bloom).segments(24).tint(GLINT).alpha(0.6D * fade));
        GearMeshes.shock(k, 1, GearMeshes.RIPPLE, GLINT, ground, 1.2D, radius, 2, 16);
        if (k.every(2)) {
            double turn = k.age() * 0.04D;
            for (int i = 0; i < GLYPHS; i++) {
                double angle = turn + i * Math.PI * 2.0D / GLYPHS;
                Vec3 eye = ground.add(Math.cos(angle) * 1.1D * bloom, 0.05D, Math.sin(angle) * 1.1D * bloom);
                k.point(k.dust(SkillMaterial.DISCOVERY_GLINT, 0.5F), eye, Vec3.ZERO);
            }
        }
        if (k.at(0)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.7D, 1.4D);
        }
        if (k.at(3)) {
            k.sound("minecraft:item.spyglass.use", 0.6D, 1.0D);
        }
    }

    /**
     * Hackles. With flag {@code snap}, attached to a thrown axe: a short brass trail behind it. Otherwise, attached to
     * the warned player alone: a bark arc on the ground on the side the attacker stands, toward ({@code dx}, {@code dz}),
     * fading in and out, with a low growl from that side.
     */
    static void hackles(CueKit k) {
        if (k.flag("snap")) {
            Vec3 at = k.anchor();
            Vec3 back = k.motion().lengthSquared() < 1.0E-6D ? Vec3.ZERO : k.motion().normalize().multiply(-0.6D);
            GearMeshes.strand(k, 0, GearMeshes.STRAND, BRASS, at.add(back), at, 0.05D, 0.7D * k.envelope(2, 4), k.age() * 0.2D);
            k.point(k.dust(SkillMaterial.DISCOVERY_BRASS, 0.5F), at.add(back.multiply(0.5D)), Vec3.ZERO);
            return;
        }
        Vec3 side = new Vec3(k.number("dx", 0.0D), 0.0D, k.number("dz", 1.0D));
        Vec3 facing = side.lengthSquared() < 1.0E-6D ? CueKit.flat(k.look()) : side.normalize();
        Vec3 feet = k.ground();
        double alpha = k.envelope(3, 5);
        double yaw = Math.atan2(facing.z(), facing.x());
        k.mesh(0, WorldMeshes.arc(MeshArt.BAND, feet.add(0.0D, CueKit.GROUND_LIFT, 0.0D), 0.9D, 1.15D, yaw - 0.6D, yaw + 0.6D)
                .segments(12).tint(AxesArt.BARK).alpha(0.7D * alpha));
        if (k.at(0)) {
            k.sound(GROWL, feet.add(facing.multiply(3.0D)).add(0.0D, 1.0D, 0.0D), 0.5D, 0.9D);
        }
    }
}
