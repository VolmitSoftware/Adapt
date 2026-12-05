package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Hallmark;
import art.arcane.adapt.client.ui.kit.InfoMark;
import art.arcane.adapt.client.ui.kit.KitDraw;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The masterwork emblem on a skill's seat never covers the level, the info mark or the knowledge amount. */
class SkillTileEmblemTest {
    private static final int GAP = 3;
    private static final int NARROWEST = 72;
    private static final int[] LEVELS = {1, 10, 94, 100, 1234};
    private static final long[] KNOWLEDGE = {0L, 7L, 234L, 98_765L, 12_345_678L};

    @Test
    void theEmblemClearsTheLevelTheInfoMarkAndTheKnowledgeAtEveryLevelWidthAndScale() {
        for (int scale = 1; scale <= 4; scale++) {
            KitDraw draw = KitDraw.vanilla(1708 / scale, 960 / scale, scale);
            for (int level : LEVELS) {
                for (long knowledge : KNOWLEDGE) {
                    for (int width = NARROWEST; width <= 160; width++) {
                        check(draw, new UiRect(11, 5, width, 60), level, knowledge);
                    }
                }
            }
        }
    }

    @Test
    void atLevelNinetyFourOnANarrowSeatTheEmblemLeavesTheLevelLine() {
        KitDraw draw = KitDraw.vanilla(427, 240, 2.0D);
        UiRect box = new UiRect(0, 0, NARROWEST, 60);
        UiRect info = info(box);
        int levelEnd = levelEnd(draw, box, 94);

        UiRect emblem = SkillTile.emblemBox(box, levelEnd, info.x() - GAP);

        assertEquals(box.y() + Card.LOWER_LINE, emblem.y());
        assertEquals(box.y() + Card.UPPER_LINE, SkillTile.emblemBox(new UiRect(0, 0, 120, 60), levelEnd, 120 - Card.PAD - InfoMark.SIZE - GAP).y());
    }

    private static void check(KitDraw draw, UiRect box, int level, long knowledge) {
        UiRect info = info(box);
        int levelEnd = levelEnd(draw, box, level);
        UiRect levelText = UiRect.of(box.x() + Card.TEXT_LEFT, box.y() + Card.UPPER_LINE, levelEnd - GAP, box.y() + Card.UPPER_LINE + draw.lineHeight());
        UiRect emblem = SkillTile.emblemBox(box, levelEnd, info.x() - GAP);
        String where = "level " + level + " knowledge " + knowledge + " width " + box.width();

        assertFalse(overlaps(emblem, levelText), "over the level at " + where);
        assertFalse(overlaps(emblem, info), "over the info mark at " + where);
        assertTrue(emblem.x() >= box.x() + Card.PAD && emblem.right() <= box.right() - Card.PAD, "outside the seat at " + where);
        if (knowledge > 0L) {
            int room = SkillTile.knowledgeRoom(box, Button.MARK, emblem);
            String amount = ScreenText.number(knowledge);
            if (draw.textWidth(amount) > room) {
                amount = ScreenText.compact(knowledge);
            }
            int left = box.x() + Card.TEXT_LEFT + Button.MARK + GAP;
            UiRect amountText = new UiRect(left, box.y() + Card.LOWER_LINE, draw.textWidth(amount), draw.lineHeight());
            assertFalse(overlaps(emblem, amountText), "over the knowledge at " + where);
        }
    }

    private static UiRect info(UiRect box) {
        return new UiRect(box.right() - Card.PAD - InfoMark.SIZE, box.y() + Card.PAD, InfoMark.SIZE, InfoMark.SIZE);
    }

    private static int levelEnd(KitDraw draw, UiRect box, int level) {
        return box.x() + Card.TEXT_LEFT + draw.textWidth(ScreenText.LEVEL_SHORT.text(level)) + GAP;
    }

    private static boolean overlaps(UiRect a, UiRect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }
}
