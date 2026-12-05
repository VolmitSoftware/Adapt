package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.kit.TextBox;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.view.AdaptationView;
import art.arcane.adapt.client.view.CatalogView;
import art.arcane.adapt.client.view.MasterworkGroupView;
import art.arcane.adapt.client.view.MasterworkState;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A masterwork group's page: what the group is and its perk, then the next level's gain under a heading per member. */
class GroupPageTest {
    private static final String ABOUT = "Ways across the world.";
    private static final String PERK = "Perk: Gates cost nothing";

    private static ScreenFixture page(String description) {
        CatalogView base = PreviewSamples.catalog();
        List<SkillView> skills = new ArrayList<>();
        for (SkillView skill : base.skills()) {
            if (!skill.id().equals("rift")) {
                skills.add(skill);
                continue;
            }
            AdaptationView gate = skill.adaptations().stream().filter((AdaptationView each) -> each.id().equals("rift-gate")).findFirst().orElseThrow();
            AdaptationView entry = new AdaptationView("rift-paths", "rift", "Paths", description, "", gate.icon(), true, 3, false,
                    List.of(2, 3, 4), List.of(2, 3, 4), List.of(1, 0, 0), List.of(),
                    List.of(List.of("Gate I", "+ 8 blocks", "Resistance I", "+ 10% resistance"),
                            List.of("Gate I → II", "+ 16 blocks", "Resistance I → II", "+ 20% resistance"),
                            List.of("Gate II → III", "+ 24 blocks", "Resistance II")), List.of(), List.of());
            skills.add(new SkillView(skill.id(), skill.name(), skill.description(), skill.icon(), skill.color(), skill.enabled(),
                    skill.rowGroups(), skill.preferences(), skill.adaptations(),
                    List.of(new MasterworkGroupView(entry, List.of("rift-gate", "rift-resistance")))));
        }
        PlayerView player = PreviewSamples.player();
        List<SkillLineView> lines = new ArrayList<>();
        for (SkillLineView line : player.skills()) {
            lines.add(line.skillId().equals("rift") ? new SkillLineView(line.skillId(), line.xp(), line.level(), line.progress(),
                    line.xpToNext(), line.knowledge(), MasterworkState.MASTERWORKED) : line);
        }
        Map<String, Integer> levels = new HashMap<>(player.adaptationLevels());
        levels.put("rift-paths", 1);
        levels.put("rift-gate", 1);
        levels.put("rift-resistance", 1);
        ScreenFixture fixture = new ScreenFixture(640, 360, 2.0, new CatalogView(base.revision(), base.locale(), skills, base.preferences(),
                base.masterwork()), new PlayerView(player.header(), lines, levels, player.preferences(), player.access()));
        fixture.open(new Route.Adaptation("rift-paths"));
        return fixture;
    }

    private static Map<String, String> described(UiNode node) {
        Map<String, String> state = new HashMap<>();
        node.describe(state);
        return state;
    }

    @Test
    void theGroupPageSaysWhatTheGroupIsAndNamesItsPerk() {
        TextBox description = assertInstanceOf(TextBox.class, page(ABOUT + "\n" + PERK).find("description"));

        assertTrue(description.shown());
        assertEquals(ABOUT + "\n" + PERK, description.text());
    }

    @Test
    void aGroupWithNoPerkShowsOnlyWhatItIs() {
        TextBox description = assertInstanceOf(TextBox.class, page(ABOUT).find("description"));

        assertEquals(ABOUT, description.text());
    }

    @Test
    void theNextLevelsGainIsOneHeadingPerMemberOverItsStats() {
        TextBox stats = assertInstanceOf(TextBox.class, page(ABOUT).find("detail.stats"));

        assertEquals("Gate I → II\n+ 16 blocks\nResistance I → II\n+ 20% resistance", stats.text());
        assertEquals("2", described(stats).get("headings"));
    }

    @Test
    void anAdaptationsOwnPageHasNoMemberHeadings() {
        ScreenFixture fixture = new ScreenFixture(640, 360, 2.0, PreviewSamples.catalog(), PreviewSamples.player());
        fixture.open(new Route.Adaptation("rift-gate"));

        assertEquals("0", described(fixture.find("detail.stats")).get("headings"));
    }
}
