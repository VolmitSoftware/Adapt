package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.Hallmark;
import art.arcane.adapt.client.ui.kit.UiEase;
import art.arcane.adapt.client.ui.kit.UiRamp;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;

/**
 * The mark of a masterworked skill in the book: a square frame in the skill's own colour with a darker rivet at each
 * corner, and the gold fleur-de-lis ({@link Hallmark}) after its name or in its tile's top right corner. Still, never
 * animated.
 */
final class MasterworkMark {
    private static final int RIVET = 2;
    private static final float RIVET_SHADE = 0.35F;

    private MasterworkMark() {
    }

    /** Whether {@code player} has masterworked {@code skillId}. */
    static boolean masterworked(PlayerView player, String skillId) {
        SkillLineView line = player == null ? null : CatalogIndex.line(player, skillId);
        return line != null && line.masterwork().masterworked();
    }

    /**
     * The levels a learned adaptation of {@code skillId} acts above {@code learned} once that skill is masterworked,
     * capped at {@code maxLevel}; 0 for an unmasterworked skill, a skill with masterwork groups or an unlearned
     * adaptation.
     */
    static int bonus(CatalogIndex catalog, PlayerView player, String skillId, int learned, int maxLevel) {
        SkillView skill = catalog == null ? null : catalog.skill(skillId);
        if (skill == null || !skill.masterworkGroups().isEmpty() || !masterworked(player, skillId)) {
            return 0;
        }
        return catalog.catalog().masterwork().boostedLevel(learned, maxLevel) - learned;
    }

    /**
     * "Level II of V" for a learned adaptation, or "Level III (II +1) of V" when a masterwork puts {@code bonus} levels
     * over the {@code learned} ones: the level in force first, then the level held and what the masterwork adds.
     */
    static String levelWords(int learned, int bonus, int maxLevel) {
        String level = bonus > 0 ? ScreenText.roman(learned + bonus) + " (" + ScreenText.roman(learned) + " +" + bonus + ")"
                : ScreenText.roman(learned);
        return ScreenText.LEVEL_OF.text(level, ScreenText.roman(maxLevel));
    }

    /** The emblem's gold. */
    static int gold() {
        return UiRamp.gold(1);
    }

    /** A one unit square frame round {@code box} in {@code color}, a darker rivet at each corner. */
    static void frame(UiDraw draw, UiRect box, int color) {
        draw.fill(box.x(), box.y(), box.right(), box.y() + 1, color);
        draw.fill(box.x(), box.bottom() - 1, box.right(), box.bottom(), color);
        draw.fill(box.x(), box.y() + 1, box.x() + 1, box.bottom() - 1, color);
        draw.fill(box.right() - 1, box.y() + 1, box.right(), box.bottom() - 1, color);
        int rivet = UiEase.mix(color, 0xFF000000, RIVET_SHADE);
        draw.fill(box.x(), box.y(), box.x() + RIVET, box.y() + RIVET, rivet);
        draw.fill(box.right() - RIVET, box.y(), box.right(), box.y() + RIVET, rivet);
        draw.fill(box.x(), box.bottom() - RIVET, box.x() + RIVET, box.bottom(), rivet);
        draw.fill(box.right() - RIVET, box.bottom() - RIVET, box.right(), box.bottom(), rivet);
    }

    /** The emblem with its right edge at {@code right} on the text line at {@code top}. */
    static void emblem(UiDraw draw, int right, int top) {
        Hallmark.draw(draw, right - Hallmark.SIZE, top, gold());
    }
}
