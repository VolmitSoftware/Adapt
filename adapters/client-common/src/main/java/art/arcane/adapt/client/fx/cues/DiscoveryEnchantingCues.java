package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.platform.value.Vec3;

/** The cues of Discovery leading Enchanting: Discovery's brass on the finding, Enchanting's ink on the rune. */
final class DiscoveryEnchantingCues {
    private static final int BEADS = 8;
    private static final double RING_RADIUS = 0.34D;
    private static final double RING_RISE = 0.5D;
    private static final double RING_BEAD = 0.035D;
    private static final double[] SLOT_HEIGHT = {1.0D, 1.2D, 0.7D, 1.7D, 0.15D, 1.0D};

    private DiscoveryEnchantingCues() {
    }

    /**
     * Far-Travelled, for its owner alone: a ring of brass beads rises around the slot of the item that ascended,
     * narrowing as it climbs, and an ink glint flares where it ends, with a deep table chime and a beacon note.
     */
    static void farTravelled(CueKit k) {
        if (!k.isSelf("viewer")) {
            return;
        }
        int slot = Math.max(0, Math.min(SLOT_HEIGHT.length - 1, k.integer("slot", 0)));
        double rise = Shells.ease((k.age() + 1.0D) / Math.max(1.0D, k.lifetime() * 0.7D));
        double radius = RING_RADIUS * (1.0D - 0.5D * rise);
        double base = SLOT_HEIGHT[slot];
        double alpha = k.nearCamera(k.at(0.0D, base, 0.0D)) * DiscoveryArt.envelope(k.age(), 0, 3, k.lifetime(), 5);
        for (int bead = 0; bead < BEADS; bead++) {
            double angle = Math.PI * 2.0D * bead / BEADS + k.age() * 0.35D;
            Vec3 at = k.at(Math.cos(angle) * radius, base - 0.1D + rise * RING_RISE, Math.sin(angle) * radius);
            DiscoveryArt.bead(k, bead, at, RING_BEAD, DiscoveryArt.BRASS, 0.85D * alpha);
        }
        DiscoveryArt.star(k, BEADS, k.at(0.0D, base + RING_RISE * rise - 0.1D, 0.0D), 0.1D * rise, 0.9D * alpha);
        if (k.at(4)) {
            k.scatter(k.brush("adapt:insight_mote", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK),
                    k.at(0.0D, base + RING_RISE * rise - 0.1D, 0.0D), 6, 0.12D, 0.03D);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.7D, 0.6D);
        }
        if (k.at(2)) {
            k.sound("minecraft:block.beacon.power_select", 0.5D, 1.4D);
        }
    }

    /**
     * Studied Runes, for everyone: a brass rune card flickers on the creature facing the attacker while a short
     * burst of enchant motes in Enchanting's ink lifts off it, with the normal hit sound left to the hit itself.
     */
    static void studiedRunes(CueKit k) {
        Vec3 from = CueKit.flat(k.vector("from", Vec3.ZERO));
        Vec3 toward = from.lengthSquared() < 1.0E-6D ? new Vec3(0.0D, 0.0D, 1.0D) : from.normalize();
        Vec3 glyph = k.at(0.0D, k.number("height", 1.0D), 0.0D).add(toward.multiply(0.3D));
        double fade = k.nearCamera(glyph) * DiscoveryArt.envelope(k.age(), 0, 3, k.lifetime(), 5);
        DiscoveryArt.faceStar(k, 0, glyph, toward, 0.16D + 0.04D * Math.sin(k.age() * 1.3D), 0.8D * fade);
        if (k.at(0)) {
            k.scatter(k.brush("adapt:insight_mote", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), glyph, 6, 0.15D, 0.04D);
        }
    }
}
