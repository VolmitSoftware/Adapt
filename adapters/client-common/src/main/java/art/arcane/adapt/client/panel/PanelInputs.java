package art.arcane.adapt.client.panel;

import art.arcane.adapt.client.protocol.HintKind;
import art.arcane.adapt.client.protocol.PanelPaging;
import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.protocol.TileAction;
import art.arcane.adapt.client.protocol.TileHint;
import art.arcane.adapt.client.screen.PanelPageInputs;
import art.arcane.adapt.client.ui.UiHost;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiModifiers;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.LegacyText;
import art.arcane.adapt.client.ui.kit.Popover;
import art.arcane.adapt.client.ui.kit.Tooltip;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.platform.menu.ClickKind;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Where a panel screen's rows, controls, editors and tiles send what the player does: the chest's click on a slot,
 * double clicks included, typed values as input, and the one popover a panel shows at a time. The generic panel and
 * the dressed book page share it, so both reach the server the same way.
 */
public final class PanelInputs implements PanelPageInputs {
    /** What the inputs need from their screen. */
    public interface Owner {
        PanelView view();

        UiHost host();

        long now();

        void openOverlay(Popover popover);

        void closeOverlay(Popover popover);

        /** Where an editor for {@code slot} points, or null when the slot is not on screen. */
        UiRect anchor(int slot);
    }

    private final Owner owner;
    private final PanelActions actions;
    private final PanelClicks clicks = new PanelClicks();
    private final RowHost rowHost = new RowHost();
    private final PanelEditors editors;
    private final Map<Integer, PanelRow> rows = new TreeMap<>();

    public PanelInputs(Owner owner, PanelActions actions) {
        this.owner = Objects.requireNonNull(owner, "owner");
        this.actions = Objects.requireNonNull(actions, "actions");
        editors = new PanelEditors(new EditorHost(), rowHost);
    }

    PanelRow.Host rowHost() {
        return rowHost;
    }

    PanelEditors editors() {
        return editors;
    }

    /** Sends {@code kind} on {@code slot} against the view showing. */
    @Override
    public void click(int slot, ClickKind kind) {
        PanelView view = owner.view();
        actions.click(view.sessionId(), view.revision(), slot, kind);
    }

    /** Sends typed {@code text} for {@code slot} against the view showing. */
    public void input(int slot, String text) {
        PanelView view = owner.view();
        actions.input(view.sessionId(), view.revision(), slot, text);
    }

    /** The click a mouse press on {@code slot} sends at once, or null; see {@link PanelClicks#press}. */
    @Override
    public ClickKind key(UiKey key, UiModifiers modifiers) {
        return PanelClicks.key(key, modifiers);
    }

    @Override
    public void closed() {
        actions.closed(owner.view().sessionId());
    }

    @Override
    public ClickKind press(int slot, UiMouseEvent event) {
        return clicks.press(slot, event, owner.now());
    }

    /** The double click a release on {@code slot} ends, or null. */
    @Override
    public ClickKind release(int slot, UiMouseEvent event) {
        return clicks.release(slot, event);
    }

    /**
     * The generic row of {@code tile}: icon and name with its control, value or button at the right, as the generic
     * panel draws settings. Kept per slot, so focus, hover and a half-typed value survive updates.
     */
    @Override
    public UiNode row(PanelTile tile, boolean ruled) {
        PanelRow row = rows.computeIfAbsent(tile.slot(), (Integer slot) -> new PanelRow(slot, rowHost));
        row.update(tile);
        row.setRuled(ruled);
        return row;
    }

    /** Forgets the rows of slots outside {@code slots}. */
    @Override
    public void keepRows(Set<Integer> slots) {
        rows.keySet().retainAll(slots);
    }

    /** The control on the row of {@code slot}, or null. */
    @Override
    public UiNode control(int slot) {
        PanelRow row = rows.get(slot);
        return row == null ? null : row.control();
    }

    /** The slot of the row or grid tile that holds {@code node}, or -1. */
    @Override
    public int slotOf(UiNode node) {
        for (UiNode current = node; current != null; current = current.parent()) {
            if (current instanceof PanelRow row) {
                return row.slot();
            }
            if (current instanceof PanelGrid.SlotTile tile) {
                return tile.slot();
            }
        }
        return -1;
    }

    /** Whether a plain click on {@code tile} opens a value editor instead of reaching the server. */
    @Override
    public boolean edits(PanelTile tile) {
        TileHint hint = tile.hint();
        if (hint == null) {
            return false;
        }
        return hint.kind() == HintKind.NUMBER || hint.kind() == HintKind.TEXT || hint.kind() == HintKind.CHOICE && hint.typed();
    }

    /** Opens the value editor of an editing tile ({@link #edits}) pointing at {@code anchor}. */
    @Override
    public void openEditor(int slot, UiRect anchor, PanelTile tile) {
        editors.openEditor(slot, anchor, tile);
    }

    /** Opens the list of the clicks {@code tile} answers to besides the plain one. */
    @Override
    public void openActions(int slot, UiRect anchor, PanelTile tile) {
        editors.openActions(slot, anchor, tile, PanelRow.alternates(tile));
    }

    @Override
    public Popover editor() {
        return editors.editor();
    }

    /** Keeps the open editor in step with the view: its value follows, and it closes when its tile no longer edits. */
    @Override
    public void syncEditors() {
        editors.sync();
    }

    /** Points the open editor at its slot again after a layout. */
    @Override
    public void anchorEditors() {
        editors.anchor();
    }

    /** The chrome target a navigation tile moves to (back, first, previous, next, last, page-info), or null. */
    @Override
    public String chromeTarget(PanelTile tile) {
        return NativePanelScreen.navigationTarget(tile);
    }

    /** Whether the tile offers clicks besides the plain one that the server named. */
    @Override
    public boolean namedAlternates(PanelTile tile) {
        for (TileAction action : PanelRow.alternates(tile)) {
            if (!action.label().isBlank()) {
                return true;
            }
        }
        return false;
    }

    /** The tile's name and lore, then each click the server named with its input. */
    @Override
    public Tooltip actionTooltip(PanelTile tile, UiHost host) {
        List<String> lines = new ArrayList<>(tile.lore());
        List<String> named = new ArrayList<>();
        for (TileAction action : tile.actions()) {
            if (!action.label().isBlank()) {
                named.add("§8" + PanelText.click(action.click()).text(host) + ": §7" + LegacyText.strip(action.label()));
            }
        }
        if (!named.isEmpty() && !lines.isEmpty()) {
            lines.add("");
        }
        lines.addAll(named);
        return new Tooltip(tile.name(), lines);
    }

    /** "2 / 3" for a paged view, the page-info tile's name for one without paging, or null for neither. */
    @Override
    public String pageText(PanelView view, Map<String, Integer> chromeSlots, UiHost host) {
        PanelPaging paging = view.paging();
        if (paging != null) {
            return paging.pages() > 1 ? PanelText.PAGE_SHORT.text(host, paging.page() + 1, paging.pages()) : null;
        }
        Integer slot = chromeSlots.get("page-info");
        for (PanelTile tile : view.tiles()) {
            if (slot != null && tile.slot() == slot && !LegacyText.isBlank(tile.name())) {
                return tile.name();
            }
        }
        return null;
    }

    @Override
    public String emptyText(UiHost host) {
        return PanelText.EMPTY.text(host);
    }

    private final class RowHost implements PanelRow.Host {
        @Override
        public ClickKind press(int slot, UiMouseEvent event) {
            return PanelInputs.this.press(slot, event);
        }

        @Override
        public ClickKind release(int slot, UiMouseEvent event) {
            return PanelInputs.this.release(slot, event);
        }

        @Override
        public void openActions(PanelRow row) {
            UiRect anchor = row.moreButton() == null ? row.bounds() : row.moreButton().bounds();
            editors.openActions(row.slot(), anchor, row.data(), row.alternates());
        }

        @Override
        public void openOptions(PanelRow row) {
            editors.openOptions(row.slot(), row.control().bounds(), row.data());
        }

        @Override
        public UiHost host() {
            return owner.host();
        }

        @Override
        public void click(int slot, ClickKind kind) {
            PanelInputs.this.click(slot, kind);
        }

        @Override
        public void input(int slot, String text) {
            PanelInputs.this.input(slot, text);
        }
    }

    private final class EditorHost implements PanelEditors.Host {
        @Override
        public UiHost host() {
            return owner.host();
        }

        @Override
        public void openOverlay(Popover popover) {
            owner.openOverlay(popover);
        }

        @Override
        public void closeOverlay(Popover popover) {
            owner.closeOverlay(popover);
        }

        @Override
        public PanelTile tile(int slot) {
            for (PanelTile tile : owner.view().tiles()) {
                if (tile.slot() == slot) {
                    return tile;
                }
            }
            return null;
        }

        @Override
        public UiRect anchor(int slot) {
            return owner.anchor(slot);
        }
    }
}
