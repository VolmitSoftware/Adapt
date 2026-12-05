package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.ScrollArea;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.StatChip;
import art.arcane.adapt.client.ui.kit.Tabs;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.IconRef;
import art.arcane.adapt.client.view.MasterworkGroupView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.PreferenceOwner;
import art.arcane.adapt.client.view.RecipeView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MasterworkControlTest {
    private static final String PERK = "Sprinting never costs hunger";
    private static final int REQUIRED = 25;
    private static final int BONUS = 1;
    private static final String GROUP = "Leaps";
    private static final String LEAPS = "agility/leaps";

    private static ScreenFixture fixture(MasterworkState state, String perk, int bonus) {
        CatalogView base = PreviewSamples.catalog();
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), base.skills(), base.preferences(),
                new MasterworkView(REQUIRED, bonus, List.of(new MasterworkView.Entry("agility", "Windrunner", perk))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), state) : line);
        }
        return new ScreenFixture(427, 240, 2.0, catalog,
                new PlayerView(player.header(), lines, player.adaptationLevels(), player.preferences(), player.access()));
    }

    private static ScreenFixture grouped(MasterworkState state) {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        for (SkillView skill : base.skills()) {
            AdaptationView first = skill.adaptations().isEmpty() ? null : skill.adaptations().getFirst();
            skills.add(skill.id().equals("agility") ? new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(),
                    skill.enabled(), skill.rowGroups(), skill.preferences(), skill.adaptations(),
                    List.of(new MasterworkGroupView(new AdaptationView("agility/leaps", "agility", GROUP, "", "", first.icon(), true,
                            first.maxLevel(), false, first.knowledgeCosts(), first.refunds(), first.powerCosts(), List.of(), first.statLines(),
                            List.of(), List.of()), List.of(first.id())))) : skill);
        }
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), skills, base.preferences(),
                new MasterworkView(REQUIRED, BONUS, List.of(new MasterworkView.Entry("agility", "Windrunner", PERK))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), state) : line);
        }
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0, catalog,
                new PlayerView(player.header(), lines, player.adaptationLevels(), player.preferences(), player.access()));
        fixture.open(new Route.Skill("agility"));
        return fixture;
    }

    private static ScreenFixture skillPage(MasterworkState state) {
        ScreenFixture fixture = fixture(state, PERK, BONUS);
        fixture.open(new Route.Skill("agility"));
        return fixture;
    }

    private static Button button(ScreenFixture fixture) {
        return assertInstanceOf(Button.class, fixture.find(SkillScreen.MASTERWORK));
    }

    private static String text(ScreenFixture fixture, String id) {
        UiNode node = fixture.find(id);
        return node instanceof Label label && node.shown() ? label.text() : "";
    }

    private static Map<String, String> described(UiNode node) {
        Map<String, String> state = new HashMap<>();
        node.describe(state);
        return state;
    }

    @Test
    void anAvailableSkillShowsAnEnabledMasterworkButton() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        Button button = button(fixture);
        assertTrue(button.shown());
        assertTrue(button.enabled());
        assertEquals(ScreenText.MASTERWORK.text(), button.text());
        assertEquals("", text(fixture, MasterworkControl.PERK));
        assertEquals("", text(fixture, MasterworkControl.BONUS));
    }

    @Test
    void theArmedControlSaysWhatThisPlayerGets() {
        CatalogView base = PreviewSamples.catalog();
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), base.skills(), base.preferences(),
                new MasterworkView(REQUIRED, BONUS, List.of(new MasterworkView.Entry("agility", "Windrunner", PERK,
                        List.of(new MasterworkView.Gain("agility-wall-jump", "One more jump", true))))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.AVAILABLE) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put("agility-wall-jump", 1);
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0, catalog,
                new PlayerView(player.header(), lines, levels, player.preferences(), player.access()));
        fixture.open(new Route.Skill("agility"));
        assertEquals("", text(fixture, MasterworkControl.LEVELS));
        assertEquals("", text(fixture, MasterworkControl.CLOSES));

        fixture.click(button(fixture));

        String wallJump = catalog.skills().stream().filter((SkillView skill) -> skill.id().equals("agility")).findFirst().orElseThrow()
                .adaptations().stream().filter((AdaptationView view) -> view.id().equals("agility-wall-jump")).findFirst().orElseThrow().name();
        assertTrue(text(fixture, MasterworkControl.LEVELS).contains(wallJump + " I \u00bb II"), text(fixture, MasterworkControl.LEVELS));
        assertEquals(wallJump + ": One more jump", text(fixture, MasterworkControl.GAINS));
        assertEquals(ScreenText.MASTERWORK_NO_MUTATION.text(), text(fixture, MasterworkControl.CLOSES));
        assertEquals(ScreenText.PERMANENT.text(), text(fixture, MasterworkControl.PERMANENT));
    }

    /** Agility with {@code count} more adaptations, each learned at level 2 with a gain of its own, on a window of the given size. */
    private static ScreenFixture crowded(int count, int width, int height, double scale) {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        List<MasterworkView.Gain> gains = new ArrayList<>();
        PlayerView player = PreviewSamples.player();
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        for (SkillView skill : base.skills()) {
            if (!skill.id().equals("agility")) {
                skills.add(skill);
                continue;
            }
            List<AdaptationView> adaptations = new ArrayList<>(skill.adaptations());
            for (int index = 0; index < count; index++) {
                String id = "agility-extra-" + index;
                adaptations.add(new AdaptationView(id, "agility", "Extra " + index, "", "", skill.icon(), true, 3, false, List.of(1, 1, 1),
                        List.of(1, 1, 1), List.of(0, 0, 0), List.of(), List.of(List.of(), List.of(), List.of()), List.of(), List.of()));
                gains.add(new MasterworkView.Gain(id, "Gain number " + index + " that takes a line of its own", false));
                levels.put(id, 2);
            }
            skills.add(new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(), skill.enabled(),
                    skill.rowGroups(), skill.preferences(), adaptations, skill.masterworkGroups()));
        }
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), skills, base.preferences(),
                new MasterworkView(REQUIRED, BONUS, List.of(new MasterworkView.Entry("agility", "Windrunner", PERK, gains))));
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.AVAILABLE) : line);
        }
        ScreenFixture fixture = new ScreenFixture(width, height, scale, catalog,
                new PlayerView(player.header(), lines, levels, player.preferences(), player.access()));
        fixture.open(new Route.Skill("agility"));
        return fixture;
    }

    @Test
    void thirtyLearnedAdaptationsAtGuiScaleFourKeepTheWholeOfferOnScreen() {
        int height = 270;
        ScreenFixture fixture = crowded(30, 480, height, 4.0);

        fixture.click(button(fixture));

        for (String id : List.of(SkillScreen.MASTERWORK, MasterworkControl.PERK, MasterworkControl.BONUS, MasterworkControl.CLOSES,
                MasterworkControl.PERMANENT)) {
            UiNode node = fixture.find(id);
            assertTrue(node.shown(), id);
            assertTrue(node.bounds().height() > 0, id + " has no height");
            assertTrue(node.bounds().y() >= 0 && node.bounds().bottom() <= height, id + " leaves the screen at " + node.bounds());
        }
        ScrollArea scroll = assertInstanceOf(ScrollArea.class, fixture.find(MasterworkControl.SCROLL));
        assertTrue(scroll.maxScroll() > 0, "the lists scroll");
        assertTrue(scroll.bounds().height() >= MasterworkControl.LEAST_LINES * 9, "the lists keep " + scroll.bounds());
        assertTrue(scroll.bounds().bottom() <= fixture.find(MasterworkControl.CLOSES).bounds().y(), "the lists stop above the warnings");
        assertTrue(scroll.bounds().y() >= fixture.find(MasterworkControl.BONUS).bounds().bottom(), "the lists start under the bonus");
        assertTrue(text(fixture, MasterworkControl.LEVELS).contains("Extra 29 II \u00bb III"));
        assertTrue(text(fixture, MasterworkControl.GAINS).contains("Extra 29: Gain number 29"));
    }

    @Test
    void theFirstClickArmsAndShowsThePerkAndBonusTheSecondSendsOneMasterwork() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        fixture.click(button(fixture));
        assertTrue(fixture.sent.isEmpty());
        assertEquals(ScreenText.MASTERWORK_CONFIRM.text(), button(fixture).text());
        assertEquals(PERK, text(fixture, MasterworkControl.PERK));
        assertEquals(ScreenText.MASTERWORK_BONUS.text(BONUS), text(fixture, MasterworkControl.BONUS));

        fixture.click(button(fixture));
        assertEquals(List.of(new ClientFrame.Masterwork("agility")), fixture.sent);
    }

    @Test
    void anArmedControlLeavesOutAnEmptyPerkAndAZeroBonus() {
        ScreenFixture fixture = fixture(MasterworkState.AVAILABLE, "", 0);
        fixture.open(new Route.Skill("agility"));
        fixture.click(button(fixture));
        assertEquals(ScreenText.MASTERWORK_CONFIRM.text(), button(fixture).text());
        assertFalse(fixture.shows(MasterworkControl.PERK));
        assertFalse(fixture.shows(MasterworkControl.BONUS));
    }

    @Test
    void escapeDisarmsAndStaysOnThePage() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        fixture.click(button(fixture));
        assertTrue(fixture.key(UiKey.ESCAPE));
        assertEquals(new Route.Skill("agility"), fixture.current().route());
        assertEquals(ScreenText.MASTERWORK.text(), button(fixture).text());
        assertFalse(fixture.shows(MasterworkControl.PERK));
        fixture.click(button(fixture));
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void theKeyboardArmsAndConfirms() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        fixture.current().focus(button(fixture));
        fixture.key(UiKey.ENTER);
        assertTrue(fixture.sent.isEmpty());
        assertEquals(ScreenText.MASTERWORK_CONFIRM.text(), button(fixture).text());
        fixture.key(UiKey.SPACE);
        assertEquals(List.of(new ClientFrame.Masterwork("agility")), fixture.sent);
    }

    @Test
    void aSkillBelowTheLevelShowsTheControlDisabledWithTheLevel() {
        ScreenFixture fixture = skillPage(MasterworkState.LEVEL_TOO_LOW);
        Button button = button(fixture);
        assertTrue(button.shown());
        assertFalse(button.enabled());
        assertEquals(ScreenText.LEVEL.text(REQUIRED), text(fixture, MasterworkControl.STATUS));
        fixture.click(button);
        assertTrue(fixture.sent.isEmpty());
        assertEquals(ScreenText.MASTERWORK.text(), button(fixture).text());
    }

    @Test
    void aMutatedSkillShowsTheControlDisabledWithMutated() {
        ScreenFixture fixture = skillPage(MasterworkState.MUTATED);
        assertFalse(button(fixture).enabled());
        assertEquals(ScreenText.MASTERWORK_MUTATED.text(), text(fixture, MasterworkControl.STATUS));
    }

    @Test
    void aMasterworkedSkillShowsTheDoneStateWithItsPerkAndNoButton() {
        ScreenFixture fixture = skillPage(MasterworkState.MASTERWORKED);
        assertFalse(fixture.shows(SkillScreen.MASTERWORK));
        assertTrue(text(fixture, MasterworkControl.STATUS).startsWith(ScreenText.MASTERWORKED.text()));
        assertEquals(PERK, text(fixture, MasterworkControl.PERK));
        assertFalse(fixture.shows(MasterworkControl.BONUS));
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aHiddenStateShowsNothing() {
        ScreenFixture fixture = skillPage(MasterworkState.HIDDEN);
        assertFalse(fixture.shows(SkillScreen.MASTERWORK));
        assertFalse(fixture.shows(MasterworkControl.STATUS));
    }

    @Test
    void aMasterworkedSkillMarksItsHeaderAndItsSkillsPageTile() {
        ScreenFixture done = skillPage(MasterworkState.MASTERWORKED);
        assertEquals("true", described(done.find("identity")).get("masterworked"));
        done.open(new Route.Skills());
        assertEquals("true", described(done.find("skill:agility")).get("masterworked"));
        assertEquals("false", described(done.find("skill:rift")).get("masterworked"));

        ScreenFixture open = skillPage(MasterworkState.AVAILABLE);
        assertEquals("false", described(open.find("identity")).get("masterworked"));
        open.open(new Route.Skills());
        assertEquals("false", described(open.find("skill:agility")).get("masterworked"));
    }

    @Test
    void aMasterworkedSkillsLearnedCardsShowBonusPipsUpToTheirMax() {
        ScreenFixture done = skillPage(MasterworkState.MASTERWORKED);
        assertEquals("1", described(done.find("adaptation:agility-wall-jump")).get("bonus"));
        assertEquals("0", described(done.find("adaptation:agility-ladder-slide")).get("bonus"));
        assertEquals("0", described(done.find("adaptation:agility-super-jump")).get("bonus"));

        ScreenFixture open = skillPage(MasterworkState.AVAILABLE);
        assertEquals("0", described(open.find("adaptation:agility-wall-jump")).get("bonus"));
    }

    @Test
    void theAdaptationPageTrackShowsBonusLevelsApart() {
        ScreenFixture done = fixture(MasterworkState.MASTERWORKED, PERK, 2);
        AdaptationScreen page = done.open(new Route.Adaptation("agility-wall-jump"));
        assertEquals("LEARNED", described(page.levelNode(2)).get("pip"));
        assertEquals("BONUS", described(page.levelNode(3)).get("pip"));
        assertEquals("BONUS", described(page.levelNode(4)).get("pip"));
        assertEquals("EMPTY", described(page.levelNode(5)).get("pip"));

        ScreenFixture open = fixture(MasterworkState.AVAILABLE, PERK, 2);
        AdaptationScreen plain = open.open(new Route.Adaptation("agility-wall-jump"));
        assertEquals("EMPTY", described(plain.levelNode(3)).get("pip"));
    }

    /** Agility masterworked with Wall Jump (which has a preference) and Super Jump learned as Leaps, at level 2. */
    private static ScreenFixture leaps(Map<String, List<Integer>> refunds) {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        for (SkillView skill : base.skills()) {
            AdaptationView wall = skill.adaptations().isEmpty() ? null : skill.adaptations().getFirst();
            skills.add(skill.id().equals("agility") ? new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(),
                    skill.enabled(), skill.rowGroups(), skill.preferences(), skill.adaptations(),
                    List.of(new MasterworkGroupView(new AdaptationView(LEAPS, "agility", GROUP, "", "", wall.icon(), true,
                            wall.maxLevel(), false, wall.knowledgeCosts(), wall.refunds(), wall.powerCosts(), List.of(), wall.statLines(),
                            List.of(), List.of()), List.of("agility-wall-jump", "agility-super-jump")))) : skill);
        }
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), skills, base.preferences(),
                new MasterworkView(REQUIRED, BONUS, List.of(new MasterworkView.Entry("agility", "Windrunner", PERK))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.MASTERWORKED) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put("agility-super-jump", 2);
        levels.put(LEAPS, 2);
        return new ScreenFixture(427, 240, 2.0, catalog,
                new PlayerView(player.header(), lines, levels, player.preferences(), player.access(), refunds));
    }

    @Test
    void aMemberOpenedDirectlyLandsOnItsGroupsPage() {
        ScreenFixture fixture = leaps(Map.of());
        fixture.open(new Route.Adaptation("agility-wall-jump"));
        assertEquals(new Route.Adaptation(LEAPS), fixture.current().route());
    }

    @Test
    void aGroupPageOffersTheSettingsOfEachMemberThatHasThem() {
        ScreenFixture fixture = leaps(Map.of());
        fixture.open(new Route.Adaptation(LEAPS));
        Tabs members = assertInstanceOf(Tabs.class, fixture.find(AdaptationScreen.MEMBERS));
        assertEquals(List.of("Wall Jump"), members.labels());
        fixture.click(fixture.find("pref:jump-sound"));
        assertEquals(List.of(new ClientFrame.SetPreference(PreferenceOwner.ADAPTATION, "agility-wall-jump", "jump-sound", "OFF")),
                fixture.sent);
    }

    @Test
    void aGroupPageShowsTheRecipesOfEveryMember() {
        ScreenFixture fixture = leaps(Map.of());
        RecipeView.Item feather = new RecipeView.Item(IconRef.item("minecraft:feather"), "", "item.minecraft.feather", 1, List.of());
        fixture.state.acceptRecipes(List.of(
                new RecipeView("agility-wall-jump", RecipeView.Kind.SHAPELESS, 1, "grip", 0, List.of(feather),
                        new RecipeView.Item(IconRef.item("minecraft:tripwire_hook"), "Grip", "", 1, List.of())),
                new RecipeView("agility-super-jump", RecipeView.Kind.SHAPELESS, 1, "spring", 0, List.of(feather, feather),
                        new RecipeView.Item(IconRef.item("minecraft:leather_boots"), "Springs", "", 1, List.of()))));
        AdaptationScreen page = fixture.open(new Route.Adaptation(LEAPS));
        while (!fixture.shows("heading:recipes") && page.leaf() < page.leaves() - 1) {
            fixture.click(fixture.find("leaf:next"));
        }

        assertTrue(fixture.shows("heading:recipes"));
        long frames = fixture.find("recipes").children().stream().filter((UiNode child) -> child.kind().equals("recipe-frame")).count();
        assertEquals(2, frames);
    }

    @Test
    void aGroupsUnlearnShowsTheRefundTheServerReported() {
        ScreenFixture fixture = leaps(Map.of(LEAPS, List.of(14, 9)));
        fixture.open(new Route.Adaptation(LEAPS));
        assertEquals("+9", assertInstanceOf(StatChip.class, fixture.find("stat:refund")).value());
    }

    @Test
    void aSkillWithMasterworkGroupsNamesThemInPlaceOfTheBonus() {
        ScreenFixture fixture = grouped(MasterworkState.AVAILABLE);
        fixture.click(button(fixture));
        assertEquals(ScreenText.MASTERWORK_GROUPED.text(GROUP), text(fixture, MasterworkControl.BONUS));
    }
}
