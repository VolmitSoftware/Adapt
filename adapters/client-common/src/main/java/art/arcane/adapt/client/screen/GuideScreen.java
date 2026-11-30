package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.view.CatalogIndex;
import art.arcane.adapt.client.view.GuideGate;
import art.arcane.adapt.client.view.GuideView;
import art.arcane.adapt.client.view.PlayerView;
import art.arcane.adapt.client.view.SkillView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A skill's guide in the skill's book. The index lists the pages the player sees under their sections' headings, a
 * locked page dimmed behind a lock with what unlocks it; picking one opens it. A page shows its title, then its blocks
 * top to bottom: lines of text, recipes framed as the adaptation pages frame them, numbered steps over their items and
 * rows of items under a label. A locked page shows what unlocks it over the same content veiled. Pages too long for the
 * spread turn like any other leaf. What shows follows the player's levels live; back goes from a page to the index and
 * from the index to the skill.
 */
public final class GuideScreen extends AdaptScreen {
    /** Space above a step, a recipe or a row of items. */
    static final int BLOCK_GAP = 6;

    private final String skillId;
    private final String pageId;
    private final Label notice = new Label("notice", "").setWrap(true);
    private final Map<String, SectionHeading> headings = new HashMap<>();
    private final Map<String, GuideParts.Tile> tiles = new HashMap<>();
    private final List<UiNode> index = new ArrayList<>();
    private final GuideParts.Title title = new GuideParts.Title();
    private final Label unlock = new Label("guide:unlock", "").setWrap(true);
    private final List<UiNode> blocks = new ArrayList<>();
    private GuideView.Entry shown;
    private boolean locked;

    GuideScreen(ScreenRouter router, Route.Guide route) {
        super(router.label(route), route, router);
        skillId = route.skillId();
        pageId = route.pageId();
        refresh();
    }

    @Override
    protected String themeSkill() {
        return skillId;
    }

    @Override
    protected String probeKind() {
        return "adapt-guide";
    }

    @Override
    protected boolean turnsOpen() {
        return true;
    }

    @Override
    protected void describe(Map<String, String> state) {
        super.describe(state);
        state.put("skill", skillId);
        state.put("page", pageId);
        state.put("pages", Integer.toString(tiles.size()));
        state.put("locked", Boolean.toString(locked));
    }

    @Override
    protected void compose(Flow flow, UiDraw metrics, int width) {
        flow.holdPitch();
        flow.add(notice);
        if (pageId.isEmpty()) {
            for (UiNode node : index) {
                if (node instanceof SectionHeading) {
                    flow.heading(node);
                } else {
                    flow.row(node, TileGrid.ROW_GAP);
                }
            }
            return;
        }
        if (shown == null) {
            return;
        }
        flow.add(title);
        if (locked) {
            flow.add(unlock);
        }
        int column = 0;
        for (UiNode block : blocks) {
            if (block instanceof GuideParts.Items row) {
                column = Math.max(column, row.labelWidth(metrics));
            }
        }
        for (UiNode block : blocks) {
            if (block instanceof RecipesSection.Shelf shelf) {
                flow.text(shelf, shelf.least(width, metrics));
            } else if (block instanceof GuideParts.Items row) {
                row.setColumn(column);
                flow.add(row, BLOCK_GAP);
            } else if (block instanceof GuideParts.Step) {
                flow.add(block, BLOCK_GAP);
            } else {
                flow.add(block);
            }
        }
    }

    @Override
    protected void refresh() {
        updatePath();
        CatalogIndex catalog = router().index();
        PlayerView player = router().state().player();
        SkillView skill = catalog == null ? null : catalog.skill(skillId);
        GuideView guide = router().state().skillGuide(skillId);
        index.clear();
        if (skill == null || player == null || guide == null) {
            show(catalog == null || player == null ? ScreenText.WAITING.text() : ScreenText.UNAVAILABLE.text());
            return;
        }
        setTheme(router().theme().withAccent(Palette.accent(skill.color())));
        if (pageId.isEmpty()) {
            refreshIndex(guide, player);
            return;
        }
        GuideView.Entry entry = null;
        for (GuideView.Entry candidate : guide.entries()) {
            if (candidate.id().equals(pageId)) {
                entry = candidate;
            }
        }
        GuideGate.State gate = entry == null ? GuideGate.State.HIDDEN : GuideGate.state(entry, player);
        if (gate == GuideGate.State.HIDDEN) {
            show(ScreenText.UNAVAILABLE.text());
            return;
        }
        notice.setVisible(false);
        showPage(entry, gate == GuideGate.State.LOCKED);
    }

    /** Shows {@code text} instead of the guide. */
    private void show(String text) {
        notice.setText(text);
        notice.setVisible(true);
        shown = null;
        locked = false;
        blocks.clear();
    }

    private void refreshIndex(GuideView guide, PlayerView player) {
        Map<String, List<GuideView.Entry>> sections = GuideGate.sections(guide, player);
        notice.setVisible(sections.isEmpty());
        notice.setText(ScreenText.UNAVAILABLE.text());
        for (Map.Entry<String, List<GuideView.Entry>> section : sections.entrySet()) {
            SectionHeading heading = headings.computeIfAbsent(section.getKey(),
                    (String name) -> new SectionHeading("guide:section:" + headings.size(), name));
            index.add(heading);
            for (GuideView.Entry entry : section.getValue()) {
                GuideParts.Tile tile = tiles.computeIfAbsent(entry.id(), (String id) -> {
                    GuideParts.Tile created = new GuideParts.Tile("guide:page:" + id, () -> router().open(new Route.Guide(skillId, id)));
                    created.theme(tileTheming(), skillId);
                    return created;
                });
                tile.update(entry, GuideGate.state(entry, player) == GuideGate.State.LOCKED);
                index.add(tile);
            }
        }
    }

    /** Shows {@code entry}, building its blocks again only for another page. */
    private void showPage(GuideView.Entry entry, boolean nowLocked) {
        if (entry != shown) {
            shown = entry;
            blocks.clear();
            for (int position = 0; position < entry.blocks().size(); position++) {
                blocks.add(block(entry.blocks().get(position), position, entry.title()));
            }
        }
        locked = nowLocked;
        title.show(entry, locked);
        unlock.setText(entry.unlock());
        unlock.setColor(Palette.lock());
        for (UiNode block : blocks) {
            switch (block) {
                case RecipesSection.Shelf shelf -> shelf.level(locked ? 0 : Integer.MAX_VALUE);
                case GuideParts.Step step -> step.setLocked(locked);
                case GuideParts.Items row -> row.setLocked(locked);
                case GuideParts.Line line -> line.setLocked(locked);
                default -> {
                }
            }
        }
    }

    /** The node for {@code block}; a recipe frame leaves out the result's name when the page's {@code title} is that name. */
    private static UiNode block(GuideView.Block block, int position, String title) {
        return switch (block) {
            case GuideView.Line line -> new GuideParts.Line("guide:line:" + position, line.text());
            case GuideView.Recipe recipe -> {
                RecipesSection.Shelf shelf = new RecipesSection.Shelf("guide:recipe:" + position, "guide-recipe:" + position);
                if (LegacyText.strip(RecipeDiagram.title(recipe.recipe().result())).equals(LegacyText.strip(title))) {
                    shelf.unnamed();
                }
                shelf.fill(List.of(recipe.recipe()));
                yield shelf;
            }
            case GuideView.Step step -> new GuideParts.Step("guide:step:" + position, step);
            case GuideView.Row row -> new GuideParts.Items("guide:row:" + position, row);
        };
    }
}
