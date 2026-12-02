package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.Route;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.UiNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Every key binding under its category, each category once in the order it first appears: its name, its key and a reset while it is off its default. Picking a key
 * waits for the next key press and binds it with the modifier held; Escape stops waiting. Changes write through the
 * game's key mappings, so Controls shows them, and the page reads the mappings again each time it opens.
 */
public final class KeysScreen extends AdaptScreen {
    private static final int ROW_GAP = 2;

    private final KeyRows rows;
    private final List<UiNode> nodes = new ArrayList<>();

    KeysScreen(ScreenRouter router, KeyBook book) {
        super(ScreenText.KEYS.text(), router);
        this.rows = new KeyRows(Objects.requireNonNull(book, "book"), () -> {
            refresh();
            requestLayout();
        });
        refresh();
    }

    @Override
    protected String probeKind() {
        return "adapt-keys";
    }

    @Override
    protected void describe(Map<String, String> state) {
        super.describe(state);
        String listening = rows.listening();
        state.put("listening", listening == null ? "" : listening);
    }

    @Override
    protected void goBack() {
        if (rows.stop()) {
            return;
        }
        router().open(new Route.Skills());
    }

    @Override
    public boolean keyPressed(UiKeyEvent event) {
        return rows.keyPressed(event) || super.keyPressed(event);
    }

    @Override
    public boolean keyReleased(UiKeyEvent event) {
        return rows.keyReleased(event) || super.keyReleased(event);
    }

    @Override
    public boolean mouseClicked(UiMouseEvent event) {
        return rows.mouseClicked(event) || super.mouseClicked(event);
    }

    @Override
    protected void compose(Flow flow, UiDraw metrics, int width) {
        for (UiNode node : nodes) {
            if (node instanceof SectionHeading) {
                flow.heading(node);
            } else {
                flow.add(node, ROW_GAP);
            }
        }
    }

    @Override
    protected void refresh() {
        nodes.clear();
        Map<String, List<KeyBook.Entry>> categories = new LinkedHashMap<>();
        for (KeyBook.Entry entry : rows.entries()) {
            categories.computeIfAbsent(entry.category(), (String name) -> new ArrayList<>()).add(entry);
        }
        for (Map.Entry<String, List<KeyBook.Entry>> category : categories.entrySet()) {
            nodes.add(new SectionHeading("keys:category:" + nodes.size(), category.getKey()));
            rows.section();
            for (KeyBook.Entry entry : category.getValue()) {
                nodes.add(rows.row("keys", entry));
            }
        }
    }
}
