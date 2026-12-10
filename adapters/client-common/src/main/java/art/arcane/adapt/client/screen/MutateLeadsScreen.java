package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.UiIcons;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillLineView;
import art.arcane.adapt.client.view.SkillView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Mutate lead pick: every skill the server says can lead a mutation, in its order, as the parent lines the spread
 * shows (icon, name in the skill's colour, level). Picking one opens that skill's spread, where the partner is chosen.
 */
public final class MutateLeadsScreen extends AdaptScreen {
    private final Label empty = new Label("leads:empty", "").setWrap(true).setColor(Palette.muted());
    private final Map<String, SpreadParts.ParentRow> rows = new HashMap<>();
    private final List<SpreadParts.ParentRow> shown = new ArrayList<>();

    MutateLeadsScreen(ScreenRouter router) {
        super(ScreenText.MUTATE.text(), new Route.MutateLeads(), router);
        refresh();
    }

    @Override
    protected String probeKind() {
        return "adapt-mutate-leads";
    }

    @Override
    protected void describe(Map<String, String> state) {
        super.describe(state);
        state.put("leads", Integer.toString(shown.size()));
    }

    @Override
    protected void compose(Flow flow, UiDraw metrics, int width) {
        flow.holdPitch();
        if (empty.visible()) {
            flow.add(empty);
        }
        for (SpreadParts.ParentRow row : shown) {
            flow.add(row, PAGE_GAP);
        }
    }

    @Override
    protected void refresh() {
        updatePath();
        shown.clear();
        CatalogIndex catalog = router().index();
        PlayerView player = router().state().player();
        if (catalog == null || player == null) {
            showEmpty(ScreenText.WAITING.text());
            return;
        }
        for (String skillId : router().state().mutateOffers()) {
            SkillView skill = catalog.skill(skillId);
            if (skill == null) {
                continue;
            }
            SpreadParts.ParentRow row = rows.computeIfAbsent(skillId, (String id) -> new SpreadParts.ParentRow("lead:" + id));
            SkillLineView line = CatalogIndex.line(player, skillId);
            int level = line == null ? 0 : Math.max(0, line.level());
            row.set(UiIcons.skill(skill), skill.name(), Palette.accent(skill.color()), "", ScreenText.LEVEL.text(level));
            row.setOpener(() -> router().open(new Route.Mutate(skillId)));
            shown.add(row);
        }
        showEmpty(shown.isEmpty() ? ScreenText.MUTATE_NO_LEADS.text() : "");
    }

    private void showEmpty(String text) {
        empty.setText(text);
        empty.setVisible(!text.isEmpty());
    }
}
