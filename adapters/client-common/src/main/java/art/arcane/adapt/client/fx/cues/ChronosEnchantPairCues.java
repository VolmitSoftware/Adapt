package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Vec3;

/** The coded cues of the pair abilities Chronos leads with Enchanting. */
final class ChronosEnchantPairCues {
    static final int BORROWED_RUNES_TICKS = 12;
    static final int UNWORKED_IRON_TICKS = 10;
    static final int UNWRITTEN_TICKS = 14;
    private static final double GLYPH = 0.12D;
    private static final int GLYPHS = 6;
    private static final double RING_RADIUS = 0.55D;

    private ChronosEnchantPairCues() {
    }

    static void register(CueSet cues) {
        cues.cue("borrowed_runes", BORROWED_RUNES_TICKS, ChronosEnchantPairCues::borrowedRunes);
        cues.cue("unworked_iron", UNWORKED_IRON_TICKS, ChronosEnchantPairCues::unworkedIron);
        cues.cue("unwritten", UNWRITTEN_TICKS, ChronosEnchantPairCues::unwritten);
    }

    /**
     * Borrowed Runes: a slow amber pulse swells over the item in use while ink glyphs drift up off it. The first use
     * after the bottle was empty adds the table's chime.
     */
    static void borrowedRunes(CueKit k) {
        Vec3 item = DiscoveryArt.held(k);
        if (k.at(0) && k.flag("first")) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 1.2D);
        }
        double pulse = Math.sin(Math.PI * k.age() / BORROWED_RUNES_TICKS);
        double fade = Math.min(1.0D, (k.age() + 1.0D) / 3.0D) * Math.min(1.0D, (BORROWED_RUNES_TICKS - k.age()) / 5.0D);
        double size = 0.1D + 0.1D * pulse;
        k.mesh(0, WorldMeshes.sprite(Shells.texture("star"), item, size, size)
                .tint(SkillMaterial.CHRONOS_BRASS.packed()).alpha(Math.max(0.0D, fade * (0.3D + 0.6D * pulse))));
        if (k.every(3)) {
            k.point(k.dust(SkillMaterial.ENCHANTING_INK, 0.6F), item.add(k.gauss(0.12D), 0.0D, k.gauss(0.12D)),
                    new Vec3(0.0D, 0.03D, 0.0D));
        }
    }

    /**
     * Unworked Iron: opening winds a brass ring round the anvil face under a low anvil knock; each paid job drops sand
     * onto the face, more for more levels saved.
     */
    static void unworkedIron(CueKit k) {
        Vec3 top = k.anchor();
        double levels = k.number("levels", 0.0D);
        if (levels <= 0.0D) {
            if (k.at(0)) {
                k.sound("minecraft:block.anvil.hit", 0.3D, 0.6D);
            }
            if (k.age() < 6) {
                k.disc(k.dust(SkillMaterial.CHRONOS_BRASS, 0.7F), top, new Vec3(0.0D, 1.0D, 0.0D),
                        RING_RADIUS * (k.age() + 1.0D) / 6.0D, 10, 0.0D, 0.0D);
            }
            return;
        }
        if (k.at(0)) {
            ChronosArt.sandFall(k, top.add(0.0D, 0.6D, 0.0D), (int) Math.clamp(levels / 6.0D, 2.0D, 8.0D), 0.25D);
            k.sound("minecraft:block.amethyst_block.chime", 0.4D, 0.9D);
        }
    }

    /**
     * Unwritten: ink glyphs peel off the off-hand item and run backward, the way enchanting table glyphs fly in, into
     * the books at the main hand, with a low table note and the soft thump of a book put away.
     */
    static void unwritten(CueKit k) {
        Vec3 from = k.handPoint(false);
        Vec3 to = k.handPoint(true);
        if (k.at(0)) {
            k.sound("minecraft:block.enchantment_table.use", 0.5D, 0.6D);
        }
        if (k.at(8)) {
            k.sound("minecraft:item.book.put", 0.6D, 1.0D);
        }
        if (k.age() < 8) {
            double share = (k.age() + 1.0D) / 8.0D;
            for (int glyph = 0; glyph < GLYPHS; glyph++) {
                double lag = Math.max(0.0D, share - glyph * 0.08D);
                Vec3 at = from.add(to.subtract(from).multiply(lag)).add(0.0D, Math.sin(lag * Math.PI) * 0.25D, 0.0D);
                k.mesh(glyph, WorldMeshes.sprite(Shells.texture("star"), at, GLYPH, GLYPH)
                        .tint((glyph % 2 == 0 ? SkillMaterial.ENCHANTING_INK : SkillMaterial.CHRONOS_BRASS).packed())
                        .alpha(Math.min(1.0D, share * 2.0D) * (1.0D - 0.5D * lag)));
            }
        }
        if (k.every(2)) {
            k.scatter(k.dust(SkillMaterial.ENCHANTING_INK, 0.5F), to, 2, 0.1D, 0.01D);
        }
    }
}
