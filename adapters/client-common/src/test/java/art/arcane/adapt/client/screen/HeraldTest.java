package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.FeedbackKind;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.kit.Snackbar;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.client.view.MasterworkState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A learned level and a masterwork are answered large in the middle of the book, then settle onto the slip under it. */
class HeraldTest {
    private static final String WALL_JUMP = "agility-wall-jump";

    /** The heralded line's draw position as "x,y", read from the scaled text call, which must show the whole line at least twice the slip's size. */
    private static int[] heraldText(ScreenFixture fixture, String message) {
        List<String> calls = fixture.draw.calls();
        int layer = calls.lastIndexOf("nextLayer");
        assertTrue(layer >= 0, "the herald draws on a layer above the book");
        int scaled = -1;
        for (int index = layer; index < calls.size(); index++) {
            if (calls.get(index).startsWith("scale ")) {
                scaled = index;
                break;
            }
        }
        assertTrue(scaled > 0, "the herald scales its text up: " + calls);
        float scale = Float.parseFloat(calls.get(scaled).substring("scale ".length()).split(",")[0]);
        assertTrue(scale >= 2.0F, "the herald is at least twice the slip's size: " + scale);
        String translate = calls.get(scaled - 1);
        assertTrue(translate.startsWith("translate "), translate);
        assertTrue(calls.subList(scaled, calls.size()).stream().anyMatch((String call) -> call.startsWith("text ") && call.endsWith(message)),
                "the whole line is heralded");
        String[] at = translate.substring("translate ".length()).split(",");
        return new int[] {Math.round(Float.parseFloat(at[0])), Math.round(Float.parseFloat(at[1]))};
    }

    @Test
    void aLearnedLevelIsHeraldedOverTheBookThenSettlesOnTheSlip() {
        ScreenFixture fixture = new ScreenFixture();
        AdaptationScreen screen = fixture.open(new Route.Adaptation(WALL_JUMP));
        Snackbar slip = screen.snackbar();
        fixture.click(fixture.find("learn"));
        fixture.router.feedback(FeedbackKind.SUCCESS, "Learned Wall Jump III");
        fixture.draw.calls().clear();
        fixture.render();

        assertTrue(slip.heralding());
        int[] at = heraldText(fixture, "Learned Wall Jump III");
        UiRect under = slip.bounds();
        assertTrue(Math.abs(at[1] - under.centerY()) > 40, "the herald sits in the book, well clear of the slip at " + under + ": " + at[1]);
        assertTrue(Math.abs(at[0] - fixture.draw.width() / 2) < fixture.draw.width() / 3, "the herald is centred: " + at[0]);
        assertEquals(1, fixture.draw.calls().stream().filter((String call) -> call.startsWith("text ") && call.endsWith("Learned Wall Jump III")).count(),
                "the slip waits while the herald shows");

        fixture.clock.advance(Snackbar.HERALD_MILLIS);
        fixture.draw.calls().clear();
        fixture.render();
        assertFalse(slip.heralding());
        assertTrue(slip.live());
        assertFalse(fixture.draw.calls().contains("nextLayer") && fixture.draw.calls().stream().anyMatch((String call) -> call.startsWith("scale ")));
        assertTrue(fixture.draw.calls().stream().anyMatch((String call) -> call.startsWith("text ") && call.endsWith("Learned Wall Jump III")));
    }

    @Test
    void aFailureAndAnUnlearnStayOnTheSlip() {
        ScreenFixture fixture = new ScreenFixture();
        AdaptationScreen screen = fixture.open(new Route.Adaptation(WALL_JUMP));
        fixture.click(fixture.find("learn"));
        fixture.router.feedback(FeedbackKind.FAILURE, "Not enough knowledge");
        assertFalse(screen.snackbar().heralding());

        fixture.click(fixture.find("unlearn"));
        fixture.router.feedback(FeedbackKind.SUCCESS, "Unlearned Wall Jump II");
        assertFalse(screen.snackbar().heralding());
    }

    @Test
    void aMasterworkIsHeraldedWithStarsAroundIt() {
        ScreenFixture fixture = MasterworkScreenTest.page(MasterworkState.AVAILABLE, false);
        AdaptScreen screen = fixture.current();
        fixture.click(fixture.find(MasterworkScreen.MASTERWORK));
        fixture.click(fixture.find(MasterworkScreen.MASTERWORK));
        fixture.router.feedback(FeedbackKind.SUCCESS, "Masterworked Agility");
        fixture.draw.calls().clear();
        fixture.render();

        assertTrue(screen.snackbar().heralding());
        int[] at = heraldText(fixture, "Masterworked Agility");
        assertTrue(Math.abs(at[0] - fixture.draw.width() / 2) < fixture.draw.width() / 3, "the masterwork is centred on the book: " + at[0]);
        List<String> calls = fixture.draw.calls();
        int layer = calls.lastIndexOf("nextLayer");
        List<String> stars = calls.subList(layer, layer + calls.subList(layer, calls.size()).indexOf("pushPose")).stream()
                .filter((String call) -> call.startsWith("fill ")).toList();
        assertTrue(stars.size() >= 24, "twelve two-stroke stars before the plate, got " + stars.size() + " fills");
        String gold = Integer.toHexString(MasterworkMark.gold() & 0xFFFFFF).toUpperCase();
        assertTrue(stars.stream().anyMatch((String call) -> call.toUpperCase().contains(gold)), "the stars share the plate's gold: " + stars);
        String[] edges = stars.get(0).substring("fill ".length()).split(" ")[0].split(",");
        int across = Integer.parseInt(edges[2]) - Integer.parseInt(edges[0]);
        assertTrue(across >= 12, "a star reads at a glance, " + across + " units across");
        assertEquals(Snackbar.Tone.SUCCESS, screen.snackbar().tone());
    }
}
