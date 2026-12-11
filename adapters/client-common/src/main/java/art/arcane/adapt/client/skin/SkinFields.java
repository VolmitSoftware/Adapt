package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.protocol.FrameLimits;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The edit boxes of a skinned chest, over the painter's field rectangles in screen coordinates. Uses only edit box API
 * every supported version shares; the screens forward keys, draw the boxes and register them as widgets.
 */
final class SkinFields {
    /** Text inset from the field's left edge. */
    private static final int INSET = 3;
    private static final int MAX_CHARACTERS = FrameLimits.MAX_INPUT_BYTES / 4;

    private final Map<Integer, Placed> boxes = new LinkedHashMap<>();
    private final Set<Integer> submitted = new HashSet<>();
    private final Map<Integer, Hint> hints = new HashMap<>();
    private AbstractContainerMenu menu;
    private SkinPainter painter;

    private record Placed(SkinPainter.FieldBox field, int left, int top, EditBox box) {
    }

    private record Hint(String text, int colour) {
    }

    /**
     * Matches the boxes to {@code painter}'s fields at container origin ({@code left}, {@code top}): a box already over
     * the same rectangle stays. It takes the server's text when that text changed or the box's text was sent since, and
     * otherwise keeps what the player is typing.
     */
    void sync(Font font, AbstractContainerMenu menu, SkinPainter painter, int left, int top, Consumer<EditBox> added,
              Consumer<EditBox> removed) {
        this.menu = menu;
        this.painter = painter;
        Map<Integer, Placed> kept = new LinkedHashMap<>();
        for (SkinPainter.FieldBox field : painter.fields()) {
            Placed placed = boxes.remove(field.slot());
            if (placed != null && placed.left() == left && placed.top() == top && sameRect(placed.field(), field)) {
                if (submitted.remove(field.slot()) || !placed.field().value().equals(field.value()) || !placed.box().isFocused()) {
                    placed.box().setValue(field.value());
                }
                kept.put(field.slot(), new Placed(field, left, top, placed.box()));
                continue;
            }
            if (placed != null) {
                removed.accept(placed.box());
            }
            hints.remove(field.slot());
            // A borderless box draws its text at its top edge, so the box starts where the centred line does.
            int drop = (field.height() - font.lineHeight) / 2;
            EditBox box = new EditBox(font, left + field.x() + INSET, top + field.y() + drop, field.width() - INSET,
                    field.height() - drop, Component.empty());
            box.setBordered(false);
            box.setMaxLength(MAX_CHARACTERS);
            box.setValue(field.value());
            box.setTextColor(painter.fieldInk());
            kept.put(field.slot(), new Placed(field, left, top, box));
            added.accept(box);
        }
        for (Placed stale : boxes.values()) {
            removed.accept(stale.box());
        }
        boxes.clear();
        boxes.putAll(kept);
        submitted.retainAll(kept.keySet());
        hints.keySet().retainAll(kept.keySet());
    }

    /** The boxes to draw, each placeholder following its button's item name, which can arrive after the box. */
    List<EditBox> boxes() {
        List<EditBox> list = new ArrayList<>(boxes.size());
        for (Placed placed : boxes.values()) {
            hint(placed);
            list.add(placed.box());
        }
        return list;
    }

    private void hint(Placed placed) {
        int slot = placed.field().slot();
        ItemStack item = slot < menu.slots.size() ? menu.slots.get(slot).getItem() : ItemStack.EMPTY;
        String name = item.isEmpty() ? "" : ChatFormatting.stripFormatting(item.getHoverName().getString());
        Hint hint = new Hint(name == null ? "" : name, painter.fieldHint());
        if (!hint.equals(hints.get(slot))) {
            hints.put(slot, hint);
            placed.box().setHint(Component.literal(hint.text()).withStyle(Style.EMPTY.withColor(hint.colour())));
        }
    }

    /** Recolours the typed text for the current page tone. */
    void ink(int colour) {
        for (Placed placed : boxes.values()) {
            placed.box().setTextColor(colour);
        }
    }

    /** The box the player is typing in, or null. */
    EditBox focused() {
        for (Placed placed : boxes.values()) {
            if (placed.box().isFocused()) {
                return placed.box();
            }
        }
        return null;
    }

    boolean contains(double mouseX, double mouseY) {
        return at(mouseX, mouseY) != null;
    }

    /** The box under the mouse, or null. */
    EditBox at(double mouseX, double mouseY) {
        for (Placed placed : boxes.values()) {
            if (placed.box().isMouseOver(mouseX, mouseY)) {
                return placed.box();
            }
        }
        return null;
    }

    void blur() {
        for (Placed placed : boxes.values()) {
            placed.box().setFocused(false);
        }
    }

    /** Sends the focused box's text as the skin's input for its button; the next skin update replaces that text. */
    void submit(int skinId) {
        for (Placed placed : boxes.values()) {
            if (placed.box().isFocused()) {
                SkinScreens.input(skinId, placed.field().slot(), placed.box().getValue());
                submitted.add(placed.field().slot());
                return;
            }
        }
    }

    /** The window slot under {@code slot} (the window's slots come first in its menu), or -1 for an inventory slot or none. */
    static int windowSlot(Slot slot, SkinPlan.Window window) {
        return slot != null && slot.index < window.size() ? slot.getContainerSlot() : -1;
    }

    private static boolean sameRect(SkinPainter.FieldBox a, SkinPainter.FieldBox b) {
        return a.x() == b.x() && a.y() == b.y() && a.width() == b.width() && a.height() == b.height();
    }
}
