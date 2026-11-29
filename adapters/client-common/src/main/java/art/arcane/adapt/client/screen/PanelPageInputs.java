package art.arcane.adapt.client.screen;

import art.arcane.adapt.client.protocol.PanelTile;
import art.arcane.adapt.client.protocol.PanelView;
import art.arcane.adapt.client.ui.UiHost;
import art.arcane.adapt.client.ui.UiKey;
import art.arcane.adapt.client.ui.UiModifiers;
import art.arcane.adapt.client.ui.UiMouseEvent;
import art.arcane.adapt.client.ui.kit.Popover;
import art.arcane.adapt.client.ui.kit.Tooltip;
import art.arcane.adapt.client.ui.kit.UiNode;
import art.arcane.adapt.client.ui.kit.UiRect;
import art.arcane.adapt.platform.menu.ClickKind;

import java.util.Map;
import java.util.Set;

/**
 * What a {@link ThemedPanelScreen} sends through the generic panel's inputs: the chest's clicks on a slot, typed
 * values, the generic rows with their real controls and their editors, and the close. The panel side gives it, so a
 * dressed page reaches the server exactly as the generic panel does.
 */
public interface PanelPageInputs {
    void click(int slot, ClickKind kind);

    /** The click a mouse press on {@code slot} sends at once, or null. */
    ClickKind press(int slot, UiMouseEvent event);

    /** The double click a release on {@code slot} ends, or null. */
    ClickKind release(int slot, UiMouseEvent event);

    /** The click a key press over a slot sends, or null when the key does nothing there. */
    ClickKind key(UiKey key, UiModifiers modifiers);

    /** The generic row of {@code tile} with its control, kept per slot. */
    UiNode row(PanelTile tile, boolean ruled);

    /** Forgets the rows of slots outside {@code slots}. */
    void keepRows(Set<Integer> slots);

    /** The control on the generic row of {@code slot}, or null. */
    UiNode control(int slot);

    /** The slot of the generic row that holds {@code node}, or -1. */
    int slotOf(UiNode node);

    /** Whether a plain click on {@code tile} opens a value editor instead of reaching the server. */
    boolean edits(PanelTile tile);

    void openEditor(int slot, UiRect anchor, PanelTile tile);

    /** Opens the list of the clicks {@code tile} answers to besides the plain one. */
    void openActions(int slot, UiRect anchor, PanelTile tile);

    Popover editor();

    void syncEditors();

    void anchorEditors();

    /** The chrome target of a navigation tile (back, first, previous, next, last, page-info), or null. */
    String chromeTarget(PanelTile tile);

    /** Whether the tile offers clicks besides the plain one that the server named. */
    boolean namedAlternates(PanelTile tile);

    /** The tile's name and lore, then each click the server named with its input. */
    Tooltip actionTooltip(PanelTile tile, UiHost host);

    /** "2 / 3" for a paged view, the page-info tile's name for one without paging, or null for neither. */
    String pageText(PanelView view, Map<String, Integer> chromeSlots, UiHost host);

    String emptyText(UiHost host);

    /** Tells the server the player closed the panel. */
    void closed();
}
