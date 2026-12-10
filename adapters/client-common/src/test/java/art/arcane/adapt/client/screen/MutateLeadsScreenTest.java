package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.BuildStamp;
import art.arcane.adapt.client.protocol.ClientFrame;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.protocol.ServerInfo;
import art.arcane.adapt.client.protocol.ServerTier;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.kit.UiNode;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MutateLeadsScreenTest {
    private static final int LEADS = ClientProtocol.SCREENS | ClientProtocol.PANEL | ClientProtocol.MUTATE | ClientProtocol.MUTATE_SPREAD
            | ClientProtocol.MUTATE_LEADS;

    @Test
    void theServersRouteOpensTheLeadPageUnderTheSkills() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility", "rift"));

        fixture.router.open(new Route.MutateLeads());
        fixture.render();

        MutateLeadsScreen screen = assertInstanceOf(MutateLeadsScreen.class, fixture.current());
        assertEquals(List.of(new Route.Skills(), new Route.MutateLeads()), fixture.router.path(screen.route()));
        assertEquals("Mutate", fixture.router.label(screen.route()));
        assertEquals("mutate-leads", state(screen).get("route"));
    }

    @Test
    void eachSkillThatCanLeadShowsItsNameAndLevelInOfferOrder() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("rift", "agility"));
        MutateLeadsScreen screen = open(fixture);

        UiNode rift = fixture.find("lead:rift");
        UiNode agility = fixture.find("lead:agility");
        assertEquals("Rift", rift.label());
        assertEquals("Agility", agility.label());
        assertEquals("Level 9", described(rift).get("level"));
        assertEquals("Level 14", described(agility).get("level"));
        assertTrue(rift.bounds().y() < agility.bounds().y());
        assertNull(fixture.find("lead:stealth"));
        assertEquals("2", state(screen).get("leads"));
        assertFalse(fixture.shows("leads:empty"));
    }

    @Test
    void pickingALeadOpensItsSpreadAndAsksForItsPreview() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility", "rift"));
        open(fixture);

        fixture.click(fixture.find("lead:rift"));

        MutateScreen spread = assertInstanceOf(MutateScreen.class, fixture.current());
        assertEquals(new Route.Mutate("rift"), spread.route());
        assertEquals(new ClientFrame.MutationRequest("rift", "", false), fixture.sent.getLast());
    }

    @Test
    void theKeyboardReachesAndPicksALead() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility", "rift"));
        open(fixture);

        UiNode focused = null;
        for (int press = 0; press < 12 && (focused == null || !focused.id().startsWith("lead:")); press++) {
            fixture.key(UiKey.TAB);
            focused = fixture.current().focused();
        }
        assertNotNull(focused);
        assertEquals("lead:agility", focused.id());
        fixture.key(UiKey.ENTER);

        assertInstanceOf(MutateScreen.class, fixture.current());
    }

    @Test
    void newOffersRedrawThePageInPlace() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility"));
        MutateLeadsScreen screen = open(fixture);

        fixture.state.acceptMutateOffers(List.of("agility", "stealth"));
        fixture.render();

        assertTrue(fixture.current() == screen);
        assertNotNull(fixture.find("lead:stealth"));
    }

    @Test
    void withNoSkillToLeadThePageSaysSo() {
        ScreenFixture fixture = fixture();
        MutateLeadsScreen screen = open(fixture);

        assertTrue(fixture.shows("leads:empty"));
        assertEquals(ScreenText.MUTATE_NO_LEADS.text(), fixture.find("leads:empty").label());
        assertEquals("0", state(screen).get("leads"));
    }

    @Test
    void beforeTheCatalogArrivesThePageWaits() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility"));
        fixture.state.reset();
        fixture.state.negotiated(ClientProtocol.VERSION, info());
        fixture.state.acceptMutateOffers(List.of("agility"));
        open(fixture);

        assertEquals(ScreenText.WAITING.text(), fixture.find("leads:empty").label());
        assertNull(fixture.find("lead:agility"));
    }

    @Test
    void backReturnsToTheSkills() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility"));
        open(fixture);

        fixture.key(UiKey.ESCAPE);

        assertInstanceOf(SkillsScreen.class, fixture.current());
    }

    @Test
    void theSkillsPagesMutateMarkOpensTheLeadPage() {
        ScreenFixture fixture = fixture();
        fixture.state.acceptMutateOffers(List.of("agility"));
        fixture.open(new Route.Skills());

        assertTrue(fixture.shows(SkillsScreen.MUTATE));
        fixture.click(fixture.find(SkillsScreen.MUTATE));

        assertInstanceOf(MutateLeadsScreen.class, fixture.current());
    }

    @Test
    void theMutateMarkShowsOnlyWhileASkillCanLead() {
        ScreenFixture fixture = fixture();
        fixture.open(new Route.Skills());
        assertFalse(fixture.shows(SkillsScreen.MUTATE));

        fixture.state.acceptMutateOffers(List.of("agility"));
        fixture.render();
        assertTrue(fixture.shows(SkillsScreen.MUTATE));
    }

    @Test
    void aServerWithoutTheLeadPageGetsNoMutateMark() {
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0);
        fixture.state.negotiated(ClientProtocol.VERSION, new ServerInfo(ServerTier.BUKKIT,
                new BuildStamp("3.0.0", "test", "test", "26.3", Map.of()), LEADS & ~ClientProtocol.MUTATE_LEADS));
        fixture.state.acceptMutateOffers(List.of("agility"));
        fixture.open(new Route.Skills());

        assertFalse(fixture.shows(SkillsScreen.MUTATE));
    }

    private static Map<String, String> state(AdaptScreen screen) {
        Map<String, String> state = new HashMap<>();
        screen.describe(state);
        return state;
    }

    private static Map<String, String> described(UiNode node) {
        Map<String, String> state = new HashMap<>();
        node.describe(state);
        return state;
    }

    private static ServerInfo info() {
        return new ServerInfo(ServerTier.BUKKIT, new BuildStamp("3.0.0", "test", "test", "26.3", Map.of()), LEADS);
    }

    private static ScreenFixture fixture() {
        ScreenFixture fixture = new ScreenFixture(427, 240, 2.0);
        fixture.state.negotiated(ClientProtocol.VERSION, info());
        return fixture;
    }

    private static MutateLeadsScreen open(ScreenFixture fixture) {
        return assertInstanceOf(MutateLeadsScreen.class, fixture.open(new Route.MutateLeads()));
    }
}
