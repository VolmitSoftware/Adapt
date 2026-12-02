package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiKeyEvent;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.Button;
import art.arcane.adapt.client.ui.kit.Label;
import art.arcane.adapt.client.ui.kit.UiGroup;
import art.arcane.adapt.client.ui.kit.UiLayoutPolicy;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Binding rows over a {@link KeyBook}: a name, the key as a button that waits for the next key press, and a reset
 * while the key is off its default. Shared by the key page and the adaptation page, where the row also shows the
 * adaptation's cooldown. The keys of one section share a column at the right, so they line up whatever the names.
 */
final class KeyRows {
    private static final int GAP = 4;

    private final KeyBook book;
    private final Runnable changed;
    private String listening;
    private Column column = new Column();

    KeyRows(KeyBook book, Runnable changed) {
        this.book = Objects.requireNonNull(book, "book");
        this.changed = Objects.requireNonNull(changed, "changed");
    }

    /** The id of the binding waiting for a key, or null. */
    String listening() {
        return listening;
    }

    /** Stops waiting for a key; false when nothing was waiting. */
    boolean stop() {
        if (listening == null) {
            return false;
        }
        listening = null;
        changed.run();
        return true;
    }

    /** Takes the key press while a row waits for one: Escape stops waiting, any bindable key binds. */
    boolean keyPressed(UiKeyEvent event) {
        if (listening == null) {
            return false;
        }
        if (event.key() == UiKey.ESCAPE) {
            return stop();
        }
        if (book.bindPressed(listening)) {
            listening = null;
            changed.run();
        }
        return true;
    }

    /** Takes the key release while a row waits: a modifier key let go with no other key binds on its own. */
    boolean keyReleased(UiKeyEvent event) {
        if (listening == null) {
            return false;
        }
        if (book.bindReleased(listening)) {
            listening = null;
            changed.run();
        }
        return true;
    }

    /** Takes the mouse click while a row waits: the button binds. */
    boolean mouseClicked(UiMouseEvent event) {
        if (listening == null) {
            return false;
        }
        if (book.bindMouse(listening, event.button())) {
            listening = null;
            changed.run();
        }
        return true;
    }

    /** Starts a new section: the rows made after this line their keys up with each other only. */
    void section() {
        column = new Column();
    }

    UiNode row(String prefix, KeyBook.Entry entry) {
        return row(prefix, entry, null);
    }

    /** A row that also shows {@code adaptationId}'s cooldown or charges after its buttons, when it is not null. */
    UiNode row(String prefix, KeyBook.Entry entry, String adaptationId) {
        Label name = new Label(prefix + ":name:" + entry.id(), entry.name());
        boolean waiting = entry.id().equals(listening);
        Button key = new Button(prefix + ":key:" + entry.id(), waiting ? ScreenText.PRESS_KEY.text() : entry.key(), () -> {
            listening = entry.id();
            changed.run();
        });
        key.setAlert(entry.conflict() && !waiting);
        column.keys.add(key);
        Button reset = new Button(prefix + ":reset:" + entry.id(), ScreenText.RESET.text(), () -> {
            book.reset(entry.id());
            changed.run();
        });
        reset.setVisible(!entry.standard());
        column.changed |= !entry.standard();
        List<UiNode> trailing = adaptationId == null ? List.of(reset)
                : List.of(reset, new CooldownMark(prefix + ":cooldown:" + entry.id(), adaptationId));
        UiGroup row = new UiGroup(prefix + ":row:" + entry.id(), layout(column, name, key, trailing));
        row.add(name);
        row.add(key);
        for (UiNode node : trailing) {
            row.add(node);
        }
        return row;
    }

    /**
     * Lays a row out from the right: the {@code trailing} nodes (a hidden reset keeps its room while any key of the
     * section is off its default), the key at the section's key width, then the name in what is left, cut with an
     * ellipsis when it does not fit.
     */
    private static UiLayoutPolicy layout(Column column, UiNode name, UiNode key, List<UiNode> trailing) {
        return new UiLayoutPolicy() {
            @Override
            public void layout(List<UiNode> children, UiRect area, UiDraw metrics) {
                int right = area.right();
                for (int index = trailing.size() - 1; index >= 0; index--) {
                    UiNode node = trailing.get(index);
                    if (!node.visible() && !column.changed) {
                        continue;
                    }
                    int width = node.preferredWidth(metrics);
                    node.place(new UiRect(right - width, area.y(), width, area.height()), metrics);
                    right -= width + GAP;
                }
                int room = Math.max(0, right - area.x());
                int keyWidth = Math.min(column.width(metrics), room * 3 / 5);
                key.place(new UiRect(right - keyWidth, area.y(), keyWidth, area.height()), metrics);
                right -= keyWidth + GAP;
                name.place(new UiRect(area.x(), area.y(), Math.max(0, right - area.x()), area.height()), metrics);
            }

            @Override
            public int preferredHeight(List<UiNode> children, int width, UiDraw metrics) {
                int tallest = 0;
                for (UiNode child : children) {
                    tallest = Math.max(tallest, child.preferredHeight(Math.max(1, child.preferredWidth(metrics)), metrics));
                }
                return tallest;
            }
        };
    }

    /** The key buttons of one section, as wide as the widest of them, and whether any of them is off its default. */
    private static final class Column {
        private final List<Button> keys = new ArrayList<>();
        private boolean changed;

        int width(UiDraw metrics) {
            int widest = 0;
            for (Button key : keys) {
                widest = Math.max(widest, key.preferredWidth(metrics));
            }
            return widest;
        }
    }

    List<KeyBook.Entry> entries() {
        return book.entries();
    }

    List<KeyBook.Entry> entries(String owner) {
        return book.entries(owner);
    }
}
