package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.kit.IconTile;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerHeader;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceChoiceView;
import art.arcane.adapt.client.view.PreferenceView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A masterwork's bonus levels unlock an adaptation's setting choices as if learned, past its max level only when its bonus counts there. */
class MasterworkChoiceTest {
    private static final String SKILL = "agility";
    private static final String ADAPTATION = "agility-super-jump";
    private static final IconRef ICON = IconRef.item("minecraft:feather");

    /** Super Jump at max level 3, learned at {@code learned}, with Agility at {@code state} and its bonus counting past the max when {@code pastMax}. */
    private static ScreenFixture fixture(int learned, MasterworkState state, boolean pastMax) {
        PreferenceView mode = new PreferenceView("mode", "Mode", "SOFT", List.of(new PreferenceChoiceView("SOFT", "Soft", ICON, 1),
                new PreferenceChoiceView("HARD", "Hard", ICON, 2), new PreferenceChoiceView("WILD", "Wild", ICON, 3),
                new PreferenceChoiceView("FAR", "Far", ICON, 4)), true);
        AdaptationView adaptation = new AdaptationView(ADAPTATION, SKILL, "Super Jump", "Jump higher.", "", ICON, true, 3, false,
                List.of(2, 3, 4), List.of(2, 3, 4), List.of(1, 1, 1), List.of(), List.of(List.of(), List.of(), List.of()), List.of(mode), List.of());
        SkillView skill = new SkillView(SKILL, "Agility", "Move faster.", ICON, 0x55FFFF, true, List.of(List.of(ADAPTATION)), List.of(),
                List.of(adaptation));
        MasterworkView rules = new MasterworkView(10, 1, 20, 30, List.of(new MasterworkView.Entry(SKILL, "Windrunner", "Falls never hurt",
                pastMax ? List.of(new MasterworkView.Gain(ADAPTATION, "", true)) : List.of())));
        PlayerView player = new PlayerView(new PlayerHeader(30, 0D, 1, 10, 0L),
                List.of(new SkillLineView(SKILL, 100D, 20, 0D, 10D, 50L, state)), Map.of(ADAPTATION, learned), List.of(),
                new PlayerAccess(false, true, true, List.of(SKILL), Map.of(SKILL, List.of(List.of(ADAPTATION)))));
        ScreenFixture fixture = new ScreenFixture(640, 352, 2.0, new CatalogView(1L, "en_us", List.of(skill), List.of(), rules), player);
        fixture.open(new Route.Adaptation(ADAPTATION));
        return fixture;
    }

    private static boolean locked(ScreenFixture fixture, String choice) {
        return assertInstanceOf(IconTile.class, fixture.find("pref:mode:" + choice)).locked();
    }

    @Test
    void aMasterworkUnlocksTheChoiceOneLevelAboveTheLearnedLevel() {
        ScreenFixture plain = fixture(1, MasterworkState.AVAILABLE, false);
        assertTrue(locked(plain, "HARD"), "level 1 without a masterwork keeps Hard locked");

        ScreenFixture masterworked = fixture(1, MasterworkState.MASTERWORKED, false);
        assertFalse(locked(masterworked, "HARD"), "the masterwork raises level 1 to 2, which unlocks Hard");
        assertTrue(locked(masterworked, "WILD"), "one bonus level does not reach Wild");
    }

    @Test
    void theBonusUnlocksPastTheMaxLevelOnlyWhenItCountsThere() {
        assertTrue(locked(fixture(3, MasterworkState.MASTERWORKED, false), "FAR"), "a capped bonus stops at the max level");
        assertFalse(locked(fixture(3, MasterworkState.MASTERWORKED, true), "FAR"), "a bonus past the max reaches level 4");
        assertTrue(locked(fixture(3, MasterworkState.AVAILABLE, true), "FAR"), "no masterwork, no level past the max");
    }
}
