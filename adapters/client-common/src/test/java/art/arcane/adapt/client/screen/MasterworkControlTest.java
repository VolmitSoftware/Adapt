package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.BuildStamp;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.ServerInfo;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.kit.Button;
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
    static final String PERK = "Sprinting never costs hunger";
    static final int REQUIRED = 25;
    static final int BONUS = 1;
    static final String GROUP = "Leaps";
    private static final String LEAPS = "agility/leaps";

    static ScreenFixture fixture(MasterworkState state, String perk, int bonus) {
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

    static ScreenFixture grouped(MasterworkState state) {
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

    /** Agility with {@code count} more adaptations, each learned at level 2 with a gain of its own, on a window of the given size. */
    static ScreenFixture crowded(int count, int width, int height, double scale) {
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
    void anAvailableSkillShowsAnEnabledMasterworkButtonThatOpensThePageAndSendsNothing() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        Button button = button(fixture);
        assertTrue(button.shown());
        assertTrue(button.enabled());
        assertEquals(Button.Style.PRIMARY, button.style());
        assertEquals(ScreenText.MASTERWORK.text(), button.text());
        assertEquals("", text(fixture, MasterworkControl.STATUS));
        assertEquals("", text(fixture, MasterworkControl.PERK));

        fixture.click(button);

        assertEquals(new Route.Masterwork("agility"), fixture.current().route());
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void theKeyboardOpensThePage() {
        ScreenFixture fixture = skillPage(MasterworkState.AVAILABLE);
        fixture.current().focus(button(fixture));
        fixture.key(UiKey.ENTER);
        assertEquals(new Route.Masterwork("agility"), fixture.current().route());
    }

    @Test
    void aSkillBelowTheLevelShowsTheLevelAndStillOpensThePage() {
        ScreenFixture fixture = skillPage(MasterworkState.LEVEL_TOO_LOW);
        Button button = button(fixture);
        assertTrue(button.shown());
        assertTrue(button.enabled());
        assertEquals(Button.Style.NORMAL, button.style());
        assertEquals(ScreenText.LEVEL.text(REQUIRED), text(fixture, MasterworkControl.STATUS));
        fixture.click(button);
        assertEquals(new Route.Masterwork("agility"), fixture.current().route());
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aMutatedSkillShowsTheControlDisabledWithMutated() {
        ScreenFixture fixture = skillPage(MasterworkState.MUTATED);
        assertFalse(button(fixture).enabled());
        assertEquals(ScreenText.MASTERWORK_MUTATED.text(), text(fixture, MasterworkControl.STATUS));
        fixture.click(button(fixture));
        assertEquals(new Route.Skill("agility"), fixture.current().route());
    }

    @Test
    void aMasterworkedSkillShowsTheDoneStateWithItsPerkAndOpensThePage() {
        ScreenFixture fixture = skillPage(MasterworkState.MASTERWORKED);
        assertEquals(ScreenText.MASTERWORKED.text(), text(fixture, MasterworkControl.STATUS));
        assertEquals(PERK, text(fixture, MasterworkControl.PERK));
        fixture.click(button(fixture));
        assertEquals(new Route.Masterwork("agility"), fixture.current().route());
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

    @Test
    void aMasterworkedSkillsTreeStillOpensLevelsAndUnlearns() {
        ScreenFixture done = skillPage(MasterworkState.MASTERWORKED);
        done.click(done.find("adaptation:agility-wall-jump"));
        assertEquals(new Route.Adaptation("agility-wall-jump"), done.current().route());
        assertTrue(done.find(AdaptationScreen.LEARN).enabled());
        assertTrue(done.find(AdaptationScreen.UNLEARN).enabled());
        done.click(done.find(AdaptationScreen.LEARN));
        assertEquals(List.of(new ClientFrame.Learn("agility-wall-jump", 3, PreviewSamples.REVISION)), done.sent);

        ScreenFixture fresh = skillPage(MasterworkState.MASTERWORKED);
        fresh.click(fresh.find("adaptation:agility-super-jump"));
        fresh.click(fresh.find(AdaptationScreen.LEARN));
        assertEquals(List.of(new ClientFrame.Learn("agility-super-jump", 1, PreviewSamples.REVISION)), fresh.sent);
    }

    @Test
    void aMasterworkedAdaptationNamesTheLevelInForceOverTheLevelHeld() {
        ScreenFixture done = fixture(MasterworkState.MASTERWORKED, PERK, 2);
        done.open(new Route.Adaptation("agility-wall-jump"));
        assertEquals(ScreenText.LEVEL_OF.text("IV (II +2)", "V"), done.find("summary").tooltip().lines().get(0).substring(2));

        ScreenFixture open = fixture(MasterworkState.AVAILABLE, PERK, 2);
        open.open(new Route.Adaptation("agility-wall-jump"));
        assertEquals(ScreenText.LEVEL_OF.text("II", "V"), open.find("summary").tooltip().lines().get(0).substring(2));
    }

    @Test
    void theSkillPageSaysOnePathOnlyUntilAPathIsTaken() {
        for (MasterworkState state : List.of(MasterworkState.AVAILABLE, MasterworkState.LEVEL_TOO_LOW)) {
            ScreenFixture fixture = skillPage(state);
            fixture.render();
            UiNode notice = fixture.find(SkillScreen.ONE_PATH);
            assertTrue(notice.shown() && notice.bounds().height() > 0, state.name());
            assertEquals(ScreenText.ONE_PATH.text(), text(fixture, SkillScreen.ONE_PATH));
            assertTrue(notice.bounds().bottom() <= 240, notice.bounds().toString());
        }
        assertEquals("", text(skillPage(MasterworkState.MASTERWORKED), SkillScreen.ONE_PATH));
        assertEquals("", text(skillPage(MasterworkState.MUTATED), SkillScreen.ONE_PATH));
    }

    @Test
    void aMasterworkedSkillShowsMutateClosedWithTheReason() {
        ScreenFixture fixture = fixture(MasterworkState.MASTERWORKED, PERK, BONUS);
        fixture.state.negotiated(ClientProtocol.VERSION, new ServerInfo(ServerTier.BUKKIT,
                new BuildStamp("3.0.0", "test", "test", "26.3", Map.of()), ClientProtocol.SCREENS | ClientProtocol.PANEL | ClientProtocol.MUTATE));
        fixture.open(new Route.Skill("agility"));
        fixture.render();

        Button mutate = assertInstanceOf(Button.class, fixture.find(SkillScreen.MUTATE));
        assertTrue(mutate.shown());
        assertFalse(mutate.enabled());
        assertEquals(ScreenText.MUTATE_CLOSED.text(), text(fixture, SkillScreen.MUTATE_CLOSED));
        assertTrue(fixture.sent.isEmpty());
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
}
