package art.arcane.adapt.client.fx.cues;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.client.fx.CueKit;
import art.arcane.adapt.client.world.WorldMeshes;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Crafting leading Enchanting: forge sparks and iron where the crafter works, enchanting ink glyphs where the book
 * answers. Etched Reforge lights a glyph ring on the smithing table, Unpicked Runes lifts glyphs off a shattered item
 * and settles them into books, and Scribed Library draws glyphs from the crafting table into the book in hand.
 */
final class CraftingEnchantingCues {
    private static final Id EDGE_RING = Shells.texture("edge_ring");
    private static final int MAX_GLYPHS = 8;

    private CraftingEnchantingCues() {
    }

    static void register(CueSet cues) {
        cues.cue("etched_reforge", 16, CraftingEnchantingCues::etchedReforge);
        cues.cue("unpicked_rune", 16, CraftingEnchantingCues::unpickedRune);
        cues.cue("scribed_library", 18, CraftingEnchantingCues::scribedLibrary);
    }

    /**
     * A hammer fan of sparks off the smithing table, a glyph ring that opens over it, and one rising glyph per
     * enchantment written; {@code raised} adds a bright second ring and a high chime.
     */
    static void etchedReforge(CueKit k) {
        Vec3 top = k.at(0.0D, 0.55D, 0.0D);
        int written = Math.max(1, Math.min(3, k.integer("count", 1)));
        if (k.at(0)) {
            k.cone(k.brush("adapt:forge_spark").tint(SkillMaterial.CRAFTING_WARM_IRON), top, Vec3.UP, 40.0D, 6, 0.08D, 0.2D);
            k.sound("minecraft:block.smithing_table.use", 0.6D, 1.1D);
        }
        if (k.during(2, 14)) {
            double reach = 0.18D + 0.03D * (k.age() - 2);
            k.mesh(0, WorldMeshes.disc(EDGE_RING, top, reach - 0.05D, reach).axis(Vec3.UP).segments(24)
                    .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.8D * k.envelope(3, 5) * k.firstPersonFade(top)));
        }
        int index = k.age() - 3;
        if (index >= 0 && index < written) {
            Vec3 rise = top.add(0.14D * (index - 1), 0.0D, 0.1D * (index % 2 == 0 ? 1 : -1));
            k.point(k.dust(SkillMaterial.ENCHANTING_INK, 0.9F), rise, new Vec3(0.0D, 0.05D, 0.0D));
            k.sound("minecraft:block.amethyst_block.chime", 0.3D, 1.1D + 0.2D * index);
        }
        if (k.flag("raised")) {
            if (k.at(8)) {
                k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.9D);
                k.scatter(k.dust(SkillMaterial.ENCHANTING_EXPERIENCE, 0.9F), top.add(0.0D, 0.1D, 0.0D), 6, 0.15D, 0.04D);
            }
            if (k.during(8, 15)) {
                double reach = 0.1D + 0.04D * (k.age() - 8);
                k.mesh(1, WorldMeshes.disc(EDGE_RING, top.add(0.0D, 0.05D, 0.0D), reach - 0.04D, reach).axis(Vec3.UP).segments(24)
                        .tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(0.7D * k.envelope(3, 5) * k.firstPersonFade(top)));
            }
        }
    }

    /**
     * Glyphs lift off the item in ink as it shatters, then one settles back into the dropped stack per book returned,
     * each with a book put that rises in pitch. {@code books}: how many.
     */
    static void unpickedRune(CueKit k) {
        Vec3 item = k.at(0.0D, 0.25D, 0.0D);
        int books = Math.max(1, Math.min(MAX_GLYPHS, k.integer("books", 1)));
        if (k.during(0, 8) && k.every(2)) {
            k.scatter(k.dust(SkillMaterial.ENCHANTING_INK, 0.8F), item, 3, 0.15D, 0.03D);
            k.cone(k.brush("adapt:ore_glint").tint(SkillMaterial.ENCHANTING_INK), item, Vec3.UP, 30.0D, 1, 0.04D, 0.08D);
        }
        int step = books > 3 ? 1 : 2;
        int settle = (k.age() - 8) / step;
        if (k.age() >= 8 && (k.age() - 8) % step == 0 && settle < books) {
            Vec3 above = item.add(0.1D * (settle % 3 - 1), 0.45D, 0.1D * (settle % 2 == 0 ? 1 : -1));
            k.point(k.dust(SkillMaterial.ENCHANTING_INK, 0.9F), above, new Vec3(0.0D, -0.09D, 0.0D));
            k.sound("minecraft:item.book.put", 0.7D, 1.0D + 0.08D * settle);
        }
    }

    /**
     * The ring opens on the crafting table under a librarian's work sound while glyphs spiral up and drift toward the
     * player's book; {@code level} sets how many glyphs, and {@code treasure} adds a gold ring.
     */
    static void scribedLibrary(CueKit k) {
        Vec3 top = k.at(0.0D, 0.55D, 0.0D);
        Vec3 book = k.at(0.0D, 1.1D, 0.0D).add(k.heading().multiply(0.6D));
        int glyphs = Math.max(2, Math.min(MAX_GLYPHS, 1 + k.integer("level", 1)));
        if (k.at(0)) {
            k.sound("minecraft:entity.villager.work_librarian", 0.8D, 1.0D);
        }
        if (k.during(0, 12)) {
            double reach = 0.25D + 0.02D * k.age();
            k.mesh(0, WorldMeshes.disc(EDGE_RING, top, reach - 0.05D, reach).axis(Vec3.UP).segments(24)
                    .tint(SkillMaterial.ENCHANTING_INK.packed()).alpha(0.8D * k.envelope(3, 5) * k.firstPersonFade(top)));
        }
        if (k.during(1, 11) && k.every(2)) {
            for (int glyph = 0; glyph < glyphs / 2 + 1; glyph++) {
                double angle = (k.age() * 40.0D + glyph * 360.0D / glyphs) * Math.PI / 180.0D;
                Vec3 from = top.add(0.3D * Math.cos(angle), 0.1D + 0.05D * k.age(), 0.3D * Math.sin(angle));
                k.point(k.dust(SkillMaterial.ENCHANTING_INK, 0.9F), from, book.subtract(from).multiply(0.12D));
            }
        }
        if (k.flag("treasure") && k.at(10)) {
            k.sound("minecraft:block.amethyst_block.chime", 0.5D, 1.6D);
            k.mesh(1, WorldMeshes.disc(EDGE_RING, top.add(0.0D, 0.05D, 0.0D), 0.4D, 0.45D).axis(Vec3.UP).segments(24)
                    .tint(SkillMaterial.ENCHANTING_EXPERIENCE.packed()).alpha(0.7D * k.firstPersonFade(top)));
        }
    }
}
