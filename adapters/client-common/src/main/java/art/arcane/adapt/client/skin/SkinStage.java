package art.arcane.adapt.client.skin;

import art.arcane.adapt.api.internal.SkinData;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.menu.MenuSkin;

/**
 * A skin drawn as its own screen instead of a chest: the stage sizes the window, places each container slot and paints
 * under and over the items. Slots stay the container's own, so every click is still the server's slot click.
 */
public interface SkinStage {
    StageLayout layout();

    /** Takes the skin the server sent since; the layout may change. */
    void apply(MenuSkin skin);

    /** Everything under the items; {@code hoveredSlot} is the container slot under the mouse, or -1. */
    void paintBack(UiDraw draw, int left, int top, int hoveredSlot, PageTone tone);

    /** Everything over the items: covers for items a picture replaces, and the text. */
    void paintFront(UiDraw draw, int left, int top, int hoveredSlot, PageTone tone);

    /** The stage for {@code skin}'s layout, or null when the skin is drawn as a chest. */
    static SkinStage of(MenuSkin skin, String title, int containerSlots) {
        return SkinData.GOLEM.equals(skin.id()) ? new GolemStage(skin, title, containerSlots) : null;
    }
}
