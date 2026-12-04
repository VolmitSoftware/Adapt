package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.kit.UiTheme;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.PreferenceValue;
import art.arcane.adapt.client.view.PreferenceView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The book follows the player's paper live: an open page turns when the tone does, and the moon asks for the other one. */
class DarkModeScreenTest {
    private static final PreferenceView DARK_MODE = new PreferenceView(PlayerView.DARK_MODE.preferenceId(), "Dark mode", "LIGHT",
            List.of(new PreferenceChoiceView("LIGHT", "Light", IconRef.item("minecraft:white_stained_glass_pane"), 1),
                    new PreferenceChoiceView("DARK", "Dark", IconRef.item("minecraft:black_stained_glass_pane"), 1)), true);

    @AfterEach
    void light() {
        PageTone.show(PageTone.LIGHT);
    }

    private static ScreenFixture fixture() {
        CatalogView sample = PreviewSamples.catalog();
        CatalogView catalog = new CatalogView(sample.revision(), sample.locale(), sample.skills(), List.of(DARK_MODE), MasterworkView.NONE);
        return new ScreenFixture(427, 240, 2.0, catalog, PreviewSamples.player());
    }

    @Test
    void anOpenPageTurnsToTheNewToneWithoutReopening() {
        ScreenFixture fixture = fixture();
        AdaptScreen page = fixture.open(new Route.Skills());
        assertEquals(UiTheme.LIGHT.surface(), page.theme().surface());

        PageTone.show(PageTone.DARK);
        page.tick();
        fixture.render();

        assertTrue(fixture.current() == page);
        assertEquals(UiTheme.DARK.surface(), page.theme().surface());
        assertEquals(UiTheme.DARK.legacyColours()[0], page.theme().legacyColours()[0]);
    }

    @Test
    void theMoonAsksTheServerForTheOtherPaper() {
        ScreenFixture fixture = fixture();
        fixture.open(new Route.Skills());
        assertTrue(fixture.shows("action:dark-mode"));

        fixture.click(fixture.find("action:dark-mode"));
        assertTrue(fixture.sent.contains(new ClientFrame.SetPreference(PreferenceOwner.PLAYER, "", DARK_MODE.id(), "DARK")));

        PlayerView player = PreviewSamples.player();
        List<PreferenceValue> values = new ArrayList<>(player.preferences());
        values.add(new PreferenceValue(PlayerView.DARK_MODE, "DARK"));
        fixture.state.acceptPlayer(new PlayerView(player.header(), player.skills(), player.adaptationLevels(), values, player.access()));
        fixture.sent.clear();
        fixture.click(fixture.find("action:dark-mode"));
        assertTrue(fixture.sent.contains(new ClientFrame.SetPreference(PreferenceOwner.PLAYER, "", DARK_MODE.id(), "LIGHT")));
    }

    @Test
    void withoutTheServersPreferenceThereIsNoMoon() {
        ScreenFixture fixture = new ScreenFixture();
        fixture.open(new Route.Skills());
        assertFalse(fixture.shows("action:dark-mode"));
    }
}
