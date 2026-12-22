package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The cues of the mutation Axes leads with Enchanting: Arcane Edge, Spellbark and Inscribed Ground. The axe draws the
 * action in steel and bark; Enchanting draws what the experience pays for in ink and glyphs.
 */
final class AxesPairCuesF {
    private static final Id GLYPH = Shells.texture("glyph");
    private static final Id GLYPH_RING = Shells.texture("glyph_ring");
    private static final int INK = SkillMaterial.ENCHANTING_INK.packed();
    private static final int EXPERIENCE = SkillMaterial.ENCHANTING_EXPERIENCE.packed();
    private static final double GLYPH_SIZE = 0.1D;
    private static final int MAX_GLYPHS = 5;
    private static final int MAX_PLATES = 3;

    private AxesPairCuesF() {
    }

    static void register(CueSet cues) {
        cues.cue("arcane_edge", 10, AxesPairCuesF::arcaneEdge);
        cues.cue("spellbark", 14, AxesPairCuesF::spellbark);
        cues.timed("inscribed_ground", 120, AxesPairCuesF::inscribedGround);
    }

    /**
     * Arcane Edge. At the contact a steel glint flashes, then one glyph per four counted {@code levels} (2 to 5) peels
     * off and drifts up and away from the swinger, ink fading to experience green. A page turns, pitched high.
     */
    static void arcaneEdge(CueKit k) {
        int glyphs = Math.max(2, Math.min(MAX_GLYPHS, k.integer("levels", 8) / 4));
        Vec3 contact = k.anchor();
        Vec3 away = CueKit.flat(k.look());
        Vec3 side = CueKit.side(away);
        double share = GearMeshes.window(k, 0, 4);
        if (share >= 0.0D) {
            k.mesh(0, WorldMeshes.disc(MeshArt.BAND, contact, 0.05D + 0.1D * share, 0.09D + 0.14D * share).axis(away)
                    .segments(16).tint(AxesArt.STEEL).alpha(GearMeshes.flare(share) * 0.7D));
        }
        double t = Math.min(1.0D, (k.age() + 1.0D) / k.lifetime());
        double fade = k.envelope(1, 5);
        for (int index = 0; index < glyphs; index++) {
            double lean = (index - (glyphs - 1) / 2.0D) * 0.18D;
            Vec3 at = contact.add(away.multiply(0.15D + 0.35D * t)).add(side.multiply(lean * (0.5D + t)))
                    .add(0.0D, 0.1D + 0.45D * t + index * 0.03D, 0.0D);
            int tint = AxesPairCues.mix(INK, EXPERIENCE, t);
            k.mesh(1 + index, WorldMeshes.sprite(GLYPH, at, GLYPH_SIZE, GLYPH_SIZE).tint(tint).alpha(0.9D * fade));
        }
        if (k.at(0)) {
            k.sound("minecraft:item.book.page_turn", 0.5D, 1.7D);
        }
    }

    /**
     * Spellbark. Bark plates close round the body from the feet up, {@code height} tall, while ink glyphs circle them and
     * sink into the bark; a soft wood creak as the plates knit and an enchant hum as the glyphs settle.
     */
    static void spellbark(CueKit k) {
        double height = Math.max(0.8D, k.number("height", 1.8D));
        Vec3 feet = k.anchor();
        for (int plate = 0; plate < MAX_PLATES; plate++) {
            double share = GearMeshes.window(k, plate * 2, 8);
            if (share < 0.0D) {
                continue;
            }
            double y = height * (0.25D + 0.25D * plate);
            double close = Shells.ease(Math.min(1.0D, share * 1.6D));
            double radius = 0.75D - 0.3D * close;
            k.mesh(plate, WorldMeshes.band(TradeArt.blockTexture(Id.minecraft("oak_log")), feet, radius, y, y + 0.22D)
                    .segments(20).tint(AxesArt.BARK).alpha(0.85D * k.envelope(3, 5)));
        }
        double turn = k.age() * 0.35D;
        double sink = Math.min(1.0D, k.age() / (double) Math.max(1, k.lifetime() - 2));
        for (int glyph = 0; glyph < 4; glyph++) {
            double angle = turn + glyph * Math.PI / 2.0D;
            double radius = 0.6D - 0.15D * sink;
            Vec3 at = feet.add(Math.cos(angle) * radius, height * (0.3D + 0.15D * glyph), Math.sin(angle) * radius);
            k.mesh(MAX_PLATES + glyph, WorldMeshes.sprite(GLYPH, at, GLYPH_SIZE, GLYPH_SIZE).tint(INK)
                    .alpha(0.85D * (1.0D - sink) * k.envelope(3, 0)));
        }
        if (k.at(0)) {
            k.sound("minecraft:block.wood.place", 0.5D, 0.7D);
        }
        if (k.at(5)) {
            k.sound("minecraft:block.enchantment_table.use", 0.35D, 1.3D);
        }
    }

    /**
     * Inscribed Ground. By default the circle, timed by {@code ticks}: a glyph ring of {@code radius} lays itself on the
     * ground and turns slowly while glyph dust drifts inward, fading in over 4 ticks and out over 8. With flag
     * {@code pulse} nothing, since the ring is already drawn here. With flag {@code echo}: a short glyph streak from the
     * swinger to {@code to}, and with flag {@code chime} an amethyst chime.
     */
    static void inscribedGround(CueKit k) {
        if (k.flag("pulse")) {
            return;
        }
        if (k.flag("echo")) {
            Vec3 to = k.vector("to", k.anchor());
            GearMeshes.streak(k, 0, GearMeshes.STRAND, INK, k.anchor(), to, 0.05D, 0, 6);
            if (k.at(0) && k.flag("chime")) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.3D);
            }
            return;
        }
        double radius = Math.max(1.0D, k.number("radius", 3.0D));
        Vec3 ground = k.anchor();
        double bloom = Shells.ease(Math.min(1.0D, (k.age() + 1.0D) / 6.0D));
        double fade = k.envelope(4, 8);
        k.mesh(0, WorldMeshes.disc(GLYPH_RING, ground, (radius - 0.6D) * bloom, radius * bloom).segments(48)
                .turn(k.age() * 0.01D).tint(INK).alpha(0.8D * fade));
        k.mesh(1, WorldMeshes.disc(MeshArt.BAND, ground.add(0.0D, 0.01D, 0.0D), radius * bloom - 0.08D, radius * bloom)
                .segments(48).tint(AxesArt.STEEL).alpha(0.4D * fade));
        if (k.every(4)) {
            double angle = k.random().nextDouble() * Math.PI * 2.0D;
            Vec3 rim = ground.add(Math.cos(angle) * radius, 0.1D, Math.sin(angle) * radius);
            Vec3 inward = ground.subtract(rim).multiply(0.02D);
            k.point(k.brush("adapt:glyph", "minecraft:enchant").tint(SkillMaterial.ENCHANTING_INK), rim, inward);
        }
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.8D, 1.0D);
        }
    }
}
