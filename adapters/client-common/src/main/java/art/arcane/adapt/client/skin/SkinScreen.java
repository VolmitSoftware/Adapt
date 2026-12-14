package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.List;

/** A vanilla chest or dispenser drawn with its server skin; slots, clicks and tooltips stay the container's own. */
public final class SkinScreen extends AbstractContainerScreen<AbstractContainerMenu> implements SkinBinding.Target {
    private final MinecraftUiDraw draw = new MinecraftUiDraw();
    private final SkinFields fields = new SkinFields();
    private final SkinPainter painter;
    private final ShownSlots slots;
    private final SkinStage stage;

    SkinScreen(AbstractContainerMenu menu, Inventory inventory, Component title, SkinView skin, SkinPlan.Window window) {
        this(menu, inventory, title, skin, window, SkinStage.of(skin.skin(), title.getString(), window.size(), (int slot) -> SkinScreens.holding(menu, slot)));
    }

    private SkinScreen(AbstractContainerMenu menu, Inventory inventory, Component title, SkinView skin, SkinPlan.Window window,
                       SkinStage stage) {
        super(menu, inventory, title, stage == null ? 176 : stage.layout().width(), stage == null ? window.height() : stage.layout().height());
        this.painter = new SkinPainter(skin, window, title.getString(), PageTone.current());
        this.stage = stage;
        this.slots = new ShownSlots(menu, window);
        place();
    }

    @Override
    public int skinId() {
        return painter.view().skinId();
    }

    @Override
    public SkinView view() {
        return painter.view();
    }

    @Override
    public void apply(SkinView skin) {
        SkinPlan.Window before = painter.window();
        painter.apply(skin);
        if (stage != null) {
            StageLayout placed = stage.layout();
            stage.apply(skin.skin());
            if (!stage.layout().equals(placed)) {
                place();
                centre();
            }
        } else if (!painter.window().equals(before)) {
            slots.show(painter.window());
            centre();
        }
        syncFields();
    }

    private void place() {
        if (stage == null) {
            slots.show(painter.window());
        } else {
            slots.place(stage.layout());
        }
    }

    @Override
    protected void init() {
        super.init();
        centre();
        syncFields();
    }

    /**
     * Centres the window as the skin or its stage shows it, which may differ from the container it opened as, and moves
     * the slot widgets with it.
     */
    private void centre() {
        leftPos = (width - shownWidth()) / 2;
        topPos = (height - shownHeight()) / 2;
        if (minecraft != null) {
            updateSlotWidgets();
        }
    }

    private int shownWidth() {
        return stage == null ? imageWidth : stage.layout().width();
    }

    private int shownHeight() {
        return stage == null ? painter.window().height() : stage.layout().height();
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY) {
        return mouseX < leftPos || mouseY < topPos || mouseX >= leftPos + shownWidth() || mouseY >= topPos + shownHeight();
    }

    @Override
    public void added() {
        super.added();
        SkinScreens.shown(this);
    }

    @Override
    public void removed() {
        SkinScreens.binding().hidden(this);
        super.removed();
    }

    @Override
    protected void updateSlotWidgets() {
        SlotWidget.TooltipProvider tooltips = (slot, contents) -> serverLines(minecraft, contents);
        List<SlotWidget> widgets = new ArrayList<>(menu.slots.size());
        for (Slot slot : menu.slots) {
            widgets.add(new SlotWidget(slot, minecraft, imageWidth, leftPos, topPos, tooltips));
        }
        setSlotWidgets(widgets);
    }

    /**
     * The item's tooltip with its lines as sent. The server already wraps skinned windows' lore, and splitting it again
     * at vanilla's 170 pixels leaves stray short lines.
     */
    private static Tooltip serverLines(Minecraft minecraft, ItemStack contents) {
        TooltipDisplay display = contents.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
        ItemStack unsplit = contents.copy();
        unsplit.set(DataComponents.TOOLTIP_DISPLAY, new TooltipDisplay(false, display.hideTooltip(), display.hiddenComponents()));
        return Tooltip.createForItem(Screen.getTooltipFromItem(minecraft, contents), unsplit);
    }

    private Slot hoveredSlot() {
        SlotWidget hovered = getHoveredSlot();
        return hovered == null ? null : hovered.slot();
    }

    private void syncFields() {
        fields.sync(font, menu, painter, leftPos, topPos, this::addWidget, this::removeWidget);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        painter.tone(PageTone.current());
        fields.ink(painter.fieldInk());
        int hovered = SkinFields.windowSlot(hoveredSlot(), painter.window());
        if (stage == null) {
            painter.paintBack(draw.bind(graphics), leftPos, topPos, hovered);
        } else {
            stage.paintBack(draw.bind(graphics), leftPos, topPos, hovered, painter.tone());
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics) {
        super.extractSlots(graphics);
        draw.bind(graphics);
        // Slots are widgets at screen positions here, so this layer is not shifted to the window's corner.
        int hovered = SkinFields.windowSlot(hoveredSlot(), painter.window());
        if (stage == null) {
            painter.paintFront(draw, leftPos, topPos, hovered);
        } else {
            stage.paintFront(draw, leftPos, topPos, hovered, painter.tone());
        }
        for (EditBox box : fields.boxes()) {
            box.extractRenderState(graphics);
        }
    }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        return (stage != null || !painter.blankAt(x, y, width, height)) && super.isHovering(x, y, width, height, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        EditBox field = fields.at(event.x(), event.y());
        if (field != null) {
            // The slot groups come first among this screen's children and cover the field, so it takes its click here.
            field.mouseClicked(event, doubleClick);
            setFocused(field);
            return true;
        }
        fields.blur();
        setFocused(null);
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditBox focused = fields.focused();
        if (focused == null) {
            return super.keyPressed(event);
        }
        if (event.isEscape()) {
            fields.blur();
            setFocused(null);
            return true;
        }
        if (event.isConfirmation()) {
            fields.submit(skinId());
            return true;
        }
        return focused.keyPressed(event) || focused.canConsumeInput();
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        EditBox focused = fields.focused();
        return focused != null ? focused.charTyped(event) : super.charTyped(event);
    }
}
