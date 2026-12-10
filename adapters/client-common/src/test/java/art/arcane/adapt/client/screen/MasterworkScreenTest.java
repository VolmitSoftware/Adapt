package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.FeedbackKind;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.MasterworkPage;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.MasterworkView;
import art.arcane.adapt.client.view.PlayerAccess;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The masterwork page of a skill's book: what it gives in sections, the two-press Masterwork, and the debug-mode undo. */
class MasterworkScreenTest {
    private static final String WALL_JUMP = "agility-wall-jump";
    private static final String LONG = "agility-executioners-edge";
    private static final Route.Masterwork ROUTE = new Route.Masterwork("agility");

    /** Agility with a gain on Wall Jump, learned at level 1, in {@code state}; {@code debug} puts the player in debug mode. */
    private static final String AGILITY_PERK = "Flow State: each different Agility move within 3s of the last adds a Flow stack, up to 5, "
            + "each worth 4% move speed; at 5 stacks Agility moves have no cooldown. Flow ends 3s after you stop moving. You also keep one "
            + "double jump in mid-air (not while Rift Blink's trigger is Double-jump), given back by every Wall Jump kick.";

    private static ScreenFixture page(MasterworkState state, boolean debug) {
        CatalogView base = PreviewSamples.catalog();
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), base.skills(), base.preferences(),
                new MasterworkView(MasterworkControlTest.REQUIRED, MasterworkControlTest.BONUS, 20, 30, List.of(new MasterworkView.Entry("agility",
                        "Windrunner", "Tireless: " + MasterworkControlTest.PERK,
                        List.of(new MasterworkView.Gain(WALL_JUMP, "One more jump", true))))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), state) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put(WALL_JUMP, 1);
        PlayerAccess access = player.access();
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0, catalog, new PlayerView(player.header(), lines, levels, player.preferences(),
                new PlayerAccess(debug, access.refunds(), access.preferences(), access.skills(), access.adaptationRows())));
        fixture.open(ROUTE);
        return fixture;
    }

    private static Button button(ScreenFixture fixture, String id) {
        return assertInstanceOf(Button.class, fixture.find(id));
    }

    private static MasterworkScreen.EntryRow row(ScreenFixture fixture, MasterworkPage.Kind kind, String id) {
        return assertInstanceOf(MasterworkScreen.EntryRow.class, fixture.find("masterwork:" + kind.name().toLowerCase() + ":" + id));
    }

    private static String text(ScreenFixture fixture, String id) {
        UiNode node = fixture.find(id);
        return node instanceof Label label && node.shown() ? label.text() : "";
    }

    private static String status(ScreenFixture fixture) {
        UiNode node = fixture.find(MasterworkScreen.STATUS);
        return node instanceof Label label && node.shown() ? label.text() : "";
    }

    @Test
    void thePageShowsThePerkTheLevelsAndWhatItClosesBeforeAnythingIsMasterworked() {
        ScreenFixture fixture = page(MasterworkState.AVAILABLE, false);

        MasterworkPage.Entry perk = row(fixture, MasterworkPage.Kind.PERK, "perk").entry();
        assertEquals("Tireless", perk.name());
        assertEquals(List.of(MasterworkControlTest.PERK), perk.lines());
        assertEquals(ScreenText.MASTERWORK_PERK.text(), assertInstanceOf(SectionHeading.class, fixture.find("masterwork:section:perk")).label());
        assertEquals(ScreenText.MASTERWORK_BONUS.text(MasterworkControlTest.BONUS),
                assertInstanceOf(SectionHeading.class, fixture.find("masterwork:section:levels")).label());
        MasterworkPage.Entry wallJump = row(fixture, MasterworkPage.Kind.LEVELS, WALL_JUMP).entry();
        assertTrue(wallJump.value().startsWith("I \u00bb II"), wallJump.value());
        assertTrue(wallJump.lines().contains("One more jump"), wallJump.lines().toString());
        assertEquals(MasterworkPage.Tone.GAIN, wallJump.tone());
        assertEquals(ScreenText.MASTERWORK_COST.text() + ": " + ScreenText.MASTERWORK_COST_LEVEL.text() + " " + MasterworkControlTest.REQUIRED
                + " \u00b7 " + ScreenText.MASTERWORK_COST_KNOWLEDGE.text() + " 0", text(fixture, MasterworkScreen.COST));
        assertEquals(ScreenText.MASTERWORK_NO_MUTATION.text() + " \u00b7 " + ScreenText.PERMANENT.text(), text(fixture, MasterworkScreen.CLOSES));
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aLearnedAdaptationThatGainsNothingIsListedAsUnchanged() {
        CatalogView base = PreviewSamples.catalog();
        SkillView agility = base.skills().stream().filter((SkillView skill) -> skill.id().equals("agility")).findFirst().orElseThrow();
        AdaptationView capped = agility.adaptations().stream().filter((AdaptationView view) -> !view.id().equals(WALL_JUMP)).findFirst().orElseThrow();
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.AVAILABLE) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put(capped.id(), capped.maxLevel());
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0, new CatalogView(base.revision(), base.locale(), base.skills(),
                base.preferences(), new MasterworkView(MasterworkControlTest.REQUIRED, MasterworkControlTest.BONUS, 20, 30, List.of())),
                new PlayerView(player.header(), lines, levels, player.preferences(), player.access()));
        fixture.open(ROUTE);

        MasterworkPage.Entry entry = row(fixture, MasterworkPage.Kind.LEVELS, capped.id()).entry();
        assertEquals(ScreenText.MASTERWORK_NO_GAIN.text(), entry.value());
        assertEquals(MasterworkPage.Tone.STILL, entry.tone());
    }

    @Test
    void theFirstPressAsksAgainAndTheSecondSendsOneMasterwork() {
        ScreenFixture fixture = page(MasterworkState.AVAILABLE, false);

        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));
        assertTrue(fixture.sent.isEmpty());
        assertEquals(ScreenText.MASTERWORK_CONFIRM.text(), button(fixture, MasterworkScreen.MASTERWORK).text());

        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));
        assertEquals(List.of(new ClientFrame.Masterwork("agility")), fixture.sent);
    }

    @Test
    void escapeDisarmsFirstAndThenLeavesForTheSkill() {
        ScreenFixture fixture = page(MasterworkState.AVAILABLE, false);
        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));

        assertTrue(fixture.key(UiKey.ESCAPE));
        assertEquals(ROUTE, fixture.current().route());
        assertEquals(ScreenText.MASTERWORK.text(), button(fixture, MasterworkScreen.MASTERWORK).text());

        fixture.key(UiKey.ESCAPE);
        assertEquals(new Route.Skill("agility"), fixture.current().route());
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aSkillBelowTheLevelShowsThePageWithMasterworkDisabledBesideTheLevel() {
        ScreenFixture fixture = page(MasterworkState.LEVEL_TOO_LOW, false);

        assertFalse(button(fixture, MasterworkScreen.MASTERWORK).enabled());
        assertEquals(ScreenText.LEVEL.text(MasterworkControlTest.REQUIRED), status(fixture));
        assertTrue(fixture.shows("masterwork:section:perk"));
        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aMasterworkedSkillShowsWhatItGaveAndNoUndoOutsideDebugMode() {
        ScreenFixture fixture = page(MasterworkState.MASTERWORKED, false);

        assertEquals(ScreenText.MASTERWORKED.text(), status(fixture));
        assertFalse(fixture.shows(MasterworkScreen.MASTERWORK));
        assertFalse(fixture.shows(MasterworkScreen.UNMASTERWORK));
        assertTrue(row(fixture, MasterworkPage.Kind.LEVELS, WALL_JUMP).entry().value().startsWith("II  (I +1)"));
    }

    @Test
    void inDebugModeAMasterworkedSkillOffersTheUndoOnTwoPresses() {
        ScreenFixture fixture = page(MasterworkState.MASTERWORKED, true);
        Button undo = button(fixture, MasterworkScreen.UNMASTERWORK);
        assertTrue(undo.shown());
        assertTrue(fixture.shows("tag:debug"));
        assertTrue(undo.bounds().width() >= undo.preferredWidth(fixture.draw), "the undo keeps its whole label " + undo.bounds());

        fixture.click(undo);
        assertTrue(fixture.sent.isEmpty());
        assertEquals(ScreenText.UNMASTERWORK_CONFIRM.text(), button(fixture, MasterworkScreen.UNMASTERWORK).text());

        fixture.click(button(fixture, MasterworkScreen.UNMASTERWORK));
        assertEquals(List.of(new ClientFrame.Unmasterwork("agility")), fixture.sent);
    }

    @Test
    void debugModeOffersNoUndoBeforeTheSkillIsMasterworked() {
        ScreenFixture fixture = page(MasterworkState.AVAILABLE, true);

        assertFalse(fixture.shows(MasterworkScreen.UNMASTERWORK));
        assertFalse(fixture.shows("tag:debug"));
    }

    private static MasteryCard card(ScreenFixture fixture, String id) {
        return assertInstanceOf(MasteryCard.class, fixture.find(id));
    }

    private static MasteryCard mastery(ScreenFixture fixture, String mastery) {
        return card(fixture, "masterwork:mastery:" + MasterworkPage.MASTERY + mastery);
    }

    private static MasteryCard capstone(ScreenFixture fixture) {
        return card(fixture, "masterwork:capstone:" + MasterworkPage.CAPSTONE);
    }

    private static Label part(ScreenFixture fixture, MasteryCard card, String part) {
        return assertInstanceOf(Label.class, fixture.find(card.id() + ":" + part));
    }

    private static Button buy(ScreenFixture fixture, MasteryCard card) {
        return assertInstanceOf(Button.class, fixture.find(card.id() + ":action"));
    }

    /** Whether {@code card} offers Buy. */
    private static boolean buys(ScreenFixture fixture, MasteryCard card) {
        return fixture.find(card.id() + ":action") != null;
    }

    private static List<UiNode> all(UiNode node) {
        List<UiNode> nodes = new ArrayList<>();
        nodes.add(node);
        for (UiNode child : node.children()) {
            nodes.addAll(all(child));
        }
        return nodes;
    }

    @Test
    void oneMasteriesHeadingStandsOverACardPerMasteryAndTheCapstoneHasItsOwn() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.AVAILABLE, List.of());
        fixture.open(ROUTE);

        List<String> headings = all(fixture.current().root()).stream().filter((UiNode node) -> node instanceof SectionHeading)
                .map(UiNode::label).toList();
        assertEquals(1, headings.stream().filter(ScreenText.MASTERWORK_MASTERIES.text()::equals).count(), headings.toString());
        assertEquals(ScreenText.MASTERWORK_MASTERIES.text(), assertInstanceOf(SectionHeading.class, fixture.find("masterwork:section:mastery")).label());
        assertEquals(ScreenText.MASTERWORK_CAPSTONE.text(), assertInstanceOf(SectionHeading.class, fixture.find("masterwork:section:capstone")).label());
        MasteryCard leaps = mastery(fixture, MasterworkControlTest.LEAPS);
        assertEquals(MasterworkControlTest.GROUP, part(fixture, leaps, "name").text());
        assertEquals(ScreenText.MASTERWORK_LOCKED.text(20), part(fixture, leaps, "state").text());
        assertEquals(MasterworkControlTest.JOINT, part(fixture, leaps, "effect").text());
        assertTrue(leaps.isAncestorOf(fixture.find("masterwork:mastery:agility-wall-jump")));
        assertTrue(leaps.isAncestorOf(fixture.find("masterwork:mastery:agility-super-jump")));
        assertTrue(mastery(fixture, MasterworkControlTest.STRIDES).isAncestorOf(fixture.find("masterwork:mastery:agility-ladder-slide")));
        assertEquals(ScreenText.MASTERWORK_LOCKED.text(30), part(fixture, capstone(fixture), "state").text());
        assertEquals(MasterworkControlTest.CAPSTONE, part(fixture, capstone(fixture), "effect").text());
        assertFalse(buys(fixture, leaps));
        assertFalse(buys(fixture, capstone(fixture)));
        fixture.click(fixture.find(leaps.id() + ":token"));
        assertTrue(fixture.sent.isEmpty());
    }

    @Test
    void aMasterworkedPlayerBuysAMasteryWithItsBuyButtonOnly() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.MASTERWORKED, List.of());
        fixture.open(ROUTE);
        MasteryCard leaps = mastery(fixture, MasterworkControlTest.LEAPS);

        assertEquals(ScreenText.MASTERWORK_PRICE.text(20), part(fixture, leaps, "state").text());
        assertEquals(ScreenText.MASTERWORK_BUY.text(), buy(fixture, leaps).text());
        assertEquals(ScreenText.MASTERWORK_NEED_MASTERIES.text(), part(fixture, capstone(fixture), "state").text());
        assertFalse(buys(fixture, capstone(fixture)));
        fixture.click(fixture.find(leaps.id() + ":token"));
        assertTrue(fixture.sent.isEmpty());

        fixture.click(buy(fixture, leaps));

        assertEquals(List.of(new ClientFrame.BuyMastery("agility", MasterworkControlTest.LEAPS)), fixture.sent);
    }

    @Test
    void withEveryMasteryOwnedTheCapstoneIsBoughtWithItsBuyButton() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.MASTERWORKED,
                List.of(MasterworkControlTest.LEAPS, MasterworkControlTest.STRIDES));
        fixture.open(ROUTE);

        assertEquals(ScreenText.MASTERWORK_OWNED.text(), part(fixture, mastery(fixture, MasterworkControlTest.LEAPS), "state").text());
        assertFalse(buys(fixture, mastery(fixture, MasterworkControlTest.LEAPS)));
        assertEquals(ScreenText.MASTERWORK_PRICE.text(30), part(fixture, capstone(fixture), "state").text());
        fixture.click(buy(fixture, capstone(fixture)));

        assertEquals(List.of(new ClientFrame.BuyMastery("agility", "")), fixture.sent);
    }

    @Test
    void aBoughtMasteryWithItsOwnMenuOpensItFromItsCard() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.MASTERWORKED, List.of(MasterworkControlTest.STRIDES));
        fixture.open(ROUTE);
        MasteryCard strides = mastery(fixture, MasterworkControlTest.STRIDES);

        assertEquals(MasterworkControlTest.STRIDES_MENU, buy(fixture, strides).text());
        assertEquals(ScreenText.MASTERWORK_BUY.text(), buy(fixture, mastery(fixture, MasterworkControlTest.LEAPS)).text());

        fixture.click(buy(fixture, strides));

        assertEquals(List.of(new ClientFrame.OpenMastery("agility", MasterworkControlTest.STRIDES)), fixture.sent);
    }

    @Test
    void anUnboughtMasteryWithItsOwnMenuOffersBuyInstead() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.MASTERWORKED, List.of());
        fixture.open(ROUTE);

        assertEquals(ScreenText.MASTERWORK_BUY.text(), buy(fixture, mastery(fixture, MasterworkControlTest.STRIDES)).text());
    }

    @Test
    void aMemberRowOfAMasteryOpensThatAdaptation() {
        ScreenFixture fixture = MasterworkControlTest.masteries(MasterworkState.MASTERWORKED, List.of());
        fixture.open(ROUTE);

        fixture.click(fixture.find("masterwork:mastery:agility-super-jump"));

        assertEquals(new Route.Adaptation("agility-super-jump"), fixture.current().route());
    }

    @Test
    void aMasterysNameStateAndBuyStayInsideItsCardAtEveryGuiScale() {
        int[][] windows = {{1920, 1080, 1}, {960, 540, 2}, {640, 360, 3}, {480, 270, 4}, {427, 240, 2}};
        for (MasterworkState state : List.of(MasterworkState.AVAILABLE, MasterworkState.MASTERWORKED)) {
            for (int[] window : windows) {
                ScreenFixture fixture = MasterworkControlTest.masteries(state, List.of(), window[0], window[1], window[2], true);
                fixture.open(ROUTE);
                for (MasteryCard card : List.of(mastery(fixture, MasterworkControlTest.LEAPS), mastery(fixture, MasterworkControlTest.STRIDES),
                        capstone(fixture))) {
                    fixture.current().reveal(card);
                    fixture.render();
                    String where = state + " " + window[0] + "x" + window[1] + " " + card.id();
                    assertTrue(card.shown() && card.bounds().width() > 0, where);
                    assertTrue(card.bounds().x() >= 0 && card.bounds().right() <= window[0], where + " " + card.bounds());
                    Label name = part(fixture, card, "name");
                    Label stand = part(fixture, card, "state");
                    for (Label label : List.of(name, stand)) {
                        assertTrue(label.bounds().width() >= fixture.draw.textWidth(label.text()), where + " cuts " + label.text() + " " + label.bounds());
                        assertTrue(label.bounds().x() >= card.bounds().x() && label.bounds().right() <= card.bounds().right(),
                                where + " " + label.text() + " " + label.bounds() + " outside " + card.bounds());
                    }
                    assertTrue(name.bounds().bottom() <= stand.bounds().y(), where + " name over state");
                    if (buys(fixture, card)) {
                        Button button = buy(fixture, card);
                        assertTrue(button.bounds().right() <= card.bounds().right() && button.bounds().x() >= stand.bounds().right()
                                && button.bounds().x() >= name.bounds().right(), where + " buy " + button.bounds());
                    }
                }
            }
        }
    }

    /** Agility masterworked with Executioner's Edge Stance, held at its max level 3 and raised past it, measured as vanilla. */
    private static ScreenFixture longNamed(int width, int height, double scale) {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        for (SkillView skill : base.skills()) {
            List<AdaptationView> adaptations = new ArrayList<>(skill.adaptations());
            if (skill.id().equals("agility")) {
                adaptations.add(new AdaptationView(LONG, "agility", "Executioner's Edge Stance", "", "", skill.icon(), true, 3, false,
                        List.of(1, 1, 1), List.of(1, 1, 1), List.of(0, 0, 0), List.of(), List.of(List.of(), List.of(), List.of()), List.of(), List.of()));
            }
            skills.add(new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(), skill.enabled(),
                    skill.rowGroups(), skill.preferences(), adaptations, skill.masteries()));
        }
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), skills, base.preferences(),
                new MasterworkView(MasterworkControlTest.REQUIRED, MasterworkControlTest.BONUS, 20, 30, List.of(new MasterworkView.Entry("agility",
                        "Windrunner", MasterworkControlTest.PERK, List.of(new MasterworkView.Gain(LONG, "", true))))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.MASTERWORKED) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put(LONG, 3);
        return new ScreenFixture(width, height, scale, catalog, new PlayerView(player.header(), lines, levels, player.preferences(),
                player.access()), true);
    }

    @Test
    void aLongNamesLevelsGoUnderItInsteadOfRunningOffThePage() {
        int[][] windows = {{1920, 1080, 1}, {960, 540, 2}, {640, 360, 3}, {480, 270, 4}};
        for (int[] window : windows) {
            ScreenFixture fixture = longNamed(window[0], window[1], window[2]);
            fixture.open(ROUTE);
            MasterworkScreen.EntryRow row = row(fixture, MasterworkPage.Kind.LEVELS, LONG);
            fixture.current().reveal(row);
            fixture.render();
            Label value = assertInstanceOf(Label.class, fixture.find(row.id() + ":value"));
            String where = window[0] + "x" + window[1] + " " + value.text();
            assertEquals("IV  (III +1)  " + ScreenText.MASTERWORK_PAST_MAX.text(), value.text());
            assertTrue(value.bounds().width() >= fixture.draw.textWidth(value.text()), where + " cuts " + value.bounds());
            assertTrue(value.bounds().x() >= row.bounds().x() && value.bounds().right() <= row.bounds().right()
                    && value.bounds().bottom() <= row.bounds().bottom(), where + " " + value.bounds() + " outside " + row.bounds());
        }
    }

    @Test
    void theLongestPerkAtTheLargestScaleKeepsCostAndClosureBesideTheAction() {
        CatalogView base = PreviewSamples.catalog();
        CatalogView catalog = new CatalogView(base.revision(), base.locale(), base.skills(), base.preferences(),
                new MasterworkView(MasterworkControlTest.REQUIRED, MasterworkControlTest.BONUS, 20, 30,
                        List.of(new MasterworkView.Entry("agility", "Windrunner", AGILITY_PERK))));
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("agility") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.AVAILABLE) : line);
        }
        ScreenFixture fixture = new ScreenFixture(480, 270, 4.0, catalog,
                new PlayerView(player.header(), lines, player.adaptationLevels(), player.preferences(), player.access()));
        fixture.open(ROUTE);
        fixture.render();

        Button action = button(fixture, MasterworkScreen.MASTERWORK);
        UiNode cost = fixture.find(MasterworkScreen.COST);
        UiNode closes = fixture.find(MasterworkScreen.CLOSES);
        for (UiNode node : List.of(action, cost, closes)) {
            assertTrue(node.shown() && node.bounds().height() > 0, node.id() + " is not on the first view");
            assertTrue(node.bounds().y() >= 0 && node.bounds().bottom() <= 270, node.id() + " " + node.bounds());
        }
        assertTrue(cost.bounds().bottom() <= closes.bounds().y() && closes.bounds().bottom() <= action.bounds().y(),
                cost.bounds() + " " + closes.bounds() + " " + action.bounds());
        assertTrue(action.bounds().y() - closes.bounds().bottom() <= 8, "closure is away from the action");
        boolean perk = false;
        for (int leaf = 0; leaf < 6 && !perk; leaf++) {
            UiNode row = fixture.find("masterwork:perk:perk");
            perk = row != null && row.shown() && row.bounds().height() > 0;
            if (!perk) {
                fixture.key(UiKey.PAGE_DOWN);
            }
            UiNode still = fixture.find(MasterworkScreen.CLOSES);
            assertTrue(still.shown() && still.bounds().height() > 0, "closure left the view on leaf " + leaf);
        }
        assertTrue(perk, "the perk is still on the page");
    }

    @Test
    void anAdaptationRowOpensThatAdaptation() {
        ScreenFixture fixture = page(MasterworkState.MASTERWORKED, false);

        fixture.click(row(fixture, MasterworkPage.Kind.LEVELS, WALL_JUMP).token());
        assertEquals(new Route.Adaptation(WALL_JUMP), fixture.router.current().route());

        fixture.open(ROUTE);
        fixture.click(row(fixture, MasterworkPage.Kind.LEVELS, WALL_JUMP));
        assertEquals(new Route.Adaptation(WALL_JUMP), fixture.router.current().route());
    }

    @Test
    void theCostLeavesOnceTheSkillIsMasterworked() {
        ScreenFixture fixture = page(MasterworkState.MASTERWORKED, false);

        assertEquals("", text(fixture, MasterworkScreen.COST));
        assertEquals(ScreenText.MASTERWORK_NO_MUTATION.text() + " \u00b7 " + ScreenText.PERMANENT.text(), text(fixture, MasterworkScreen.CLOSES));
    }

    @Test
    void thirtyLearnedAdaptationsTurnOverLeavesBesideTheAction() {
        ScreenFixture fixture = MasterworkControlTest.crowded(30, 480, 270, 4.0);
        fixture.open(ROUTE);

        Set<String> seen = new HashSet<>();
        int leaves = 0;
        boolean more = true;
        while (more && leaves < 40) {
            leaves++;
            Button action = button(fixture, MasterworkScreen.MASTERWORK);
            if (fixture.current().spread() || leaves == 1) {
                assertTrue(action.shown(), "leaf " + leaves);
                assertTrue(action.bounds().y() >= 0 && action.bounds().bottom() <= 270, "leaf " + leaves + " " + action.bounds());
            }
            for (int index = 0; index < 30; index++) {
                UiNode node = fixture.find("masterwork:levels:agility-extra-" + index);
                if (node != null && node.shown() && node.bounds().height() > 0) {
                    seen.add("extra " + index);
                }
            }
            more = fixture.key(UiKey.PAGE_DOWN) && seen.size() < 30;
        }

        assertTrue(leaves > 1, "one leaf held everything");
        assertEquals(30, seen.size(), seen.toString());
    }

    @Test
    void aMutatedSkillHasNoPage() {
        ScreenFixture fixture = page(MasterworkState.MUTATED, false);

        assertNull(fixture.find("masterwork:section:perk"));
        assertFalse(fixture.shows(MasterworkScreen.MASTERWORK));
    }

    @Test
    void theServersAnswerShowsOnThePage() {
        ScreenFixture fixture = page(MasterworkState.AVAILABLE, false);
        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));
        fixture.click(button(fixture, MasterworkScreen.MASTERWORK));
        assertTrue(fixture.current().pending());

        fixture.current().feedback(FeedbackKind.SUCCESS, "Agility masterworked");

        assertFalse(fixture.current().pending());
    }

    @Test
    void thePageKeepsOneTitleHoweverOftenItRefreshes() {
        ScreenFixture fixture = page(MasterworkState.MASTERWORKED, false);

        fixture.current().feedback(FeedbackKind.SUCCESS, "Owned");
        fixture.current().feedback(FeedbackKind.SUCCESS, "Owned");

        assertEquals(1, titles(fixture.current().root()));
    }

    private static int titles(UiNode node) {
        int found = "page-title".equals(node.id()) ? 1 : 0;
        for (UiNode child : node.children()) {
            found += titles(child);
        }
        return found;
    }
}
