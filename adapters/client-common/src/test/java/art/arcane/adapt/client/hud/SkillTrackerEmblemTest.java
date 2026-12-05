package art.arcane.adapt.client.hud;

import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.client.ui.FakeResources;
import art.arcane.adapt.client.ui.UiSpriteCache;
import art.arcane.adapt.client.ui.kit.Hallmark;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A tracker row whose skill name carries the masterwork emblem: the emblem is drawn as its sprite, the bar starts one
 * gap after it and the level one gap after the bar, all on the row's paper.
 */
class SkillTrackerEmblemTest {
    private static final HudText TEXT = new HudText((String key) -> HudFakes.ENGLISH.getOrDefault(key, key));
    private static final String SPRITE = "adapt:textures/gui/mark/masterwork.png";
    private static final String NAME = "Windrunner ⚜";

    private final HudFakes.Clock clock = new HudFakes.Clock();
    private final HudModel model = new HudModel(clock);
    private final HudRenderer renderer = new HudRenderer(model, TEXT);

    SkillTrackerEmblemTest() {
        model.catalog(new CatalogView(1L, "en_US", List.of(new SkillView("agility", NAME, "", IconRef.item("minecraft:feather"), 0x55FF55, true,
                List.of(), List.of(), List.of(), List.of())), List.of(), MasterworkView.NONE));
        model.player(new PlayerView(new PlayerHeader(1, 0.0, 0, 1, 0),
                List.of(new SkillLineView("agility", 400, 7, 0.4, 5, 0, MasterworkState.MASTERWORKED)), Map.of(), List.of(), PlayerAccess.NONE));
    }

    private HudFakes.Draw render(List<String> pinned) {
        HudProfile profile = HudDefaults.profile("P");
        HudLayout layout = new HudLayout("P", false, List.of(profile.with(profile.widget("skills").withOptions(
                new HudOptions.Skills(pinned, 4, 3000L, true, 10)))));
        HudFakes.Draw draw = new HudFakes.Draw(640, 360, 2.0, true);
        draw.sprites = new UiSpriteCache(new FakeResources().put(SPRITE, FakeResources.png(Hallmark.SIZE, Hallmark.SIZE)));
        renderer.render(draw, layout);
        return draw;
    }

    /** The left, top, right and bottom of the first call that starts with {@code prefix}. */
    private static int[] box(HudFakes.Draw draw, String prefix, int width, int height) {
        for (String call : draw.calls) {
            if (!call.startsWith(prefix)) {
                continue;
            }
            String[] numbers = call.substring(prefix.length()).split(" ")[0].split(",");
            int left = Integer.parseInt(numbers[0]);
            int top = Integer.parseInt(numbers[1]);
            int right = numbers.length > 2 ? Integer.parseInt(numbers[2]) : left + width;
            int bottom = numbers.length > 3 ? Integer.parseInt(numbers[3]) : top + height;
            if (width < 0 || (right - left == width && bottom - top == height)) {
                return new int[] {left, top, right, bottom};
            }
        }
        throw new AssertionError("nothing drawn as " + prefix + " in " + draw.calls);
    }

    private static int textLeft(HudFakes.Draw draw, String text) {
        for (String call : draw.calls) {
            if (call.startsWith("text ") && call.endsWith(" " + text)) {
                return Integer.parseInt(call.substring(5, call.indexOf(',')));
            }
        }
        throw new AssertionError("no text " + text + " in " + draw.calls);
    }

    private void assertRow(HudFakes.Draw draw, String level) {
        assertTrue(draw.calls.stream().noneMatch((String call) -> call.contains("⚜")), draw.calls.toString());
        int[] emblem = box(draw, "blit " + SPRITE + " ", Hallmark.SIZE, Hallmark.SIZE);
        int[] bar = box(draw, "fill ", SkillTrackerWidget.BAR_WIDTH, SkillTrackerWidget.BAR_HEIGHT);
        int nameLeft = textLeft(draw, "Windrunner");
        assertEquals(nameLeft + draw.textWidth("Windrunner") + Hallmark.GAP, emblem[0], "emblem after the name");
        assertEquals(emblem[2] + SkillTrackerWidget.GAP, bar[0], "bar one gap after the emblem");
        int levelLeft = textLeft(draw, level);
        assertEquals(bar[2] + SkillTrackerWidget.GAP, levelLeft, "level one gap after the bar");
        HudRect row = renderer.placed("skills").box().rect();
        assertTrue(levelLeft + draw.textWidth(level) + SkillTrackerWidget.PAD <= row.right() + 1e-6, "level inside the row");
    }

    @Test
    void aPinnedRowSetsTheBarStraightAfterTheEmblemAndTheLevelAfterTheBar() {
        assertRow(render(List.of("agility")), "7");
    }

    @Test
    void anXpLineSetsTheBarStraightAfterTheEmblemAndTheNewLevelAfterTheBar() {
        model.xp(new ServerFrame.XpEarned("agility", 12, 100, 7, 0.9));
        clock.advance(SkillTrackerWidget.ENTER_MILLIS * 2);
        model.xp(new ServerFrame.XpEarned("agility", 30, 100, 8, 0.1));
        clock.advance(100L);

        assertRow(render(List.of()), "Lv 8");
    }
}
