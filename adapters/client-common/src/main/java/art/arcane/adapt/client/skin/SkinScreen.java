package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.MinecraftUiDraw;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/** A vanilla chest or dispenser drawn with its server skin; slots, clicks and tooltips stay the container's own. */
public final class SkinScreen extends AbstractContainerScreen<AbstractContainerMenu> implements SkinBinding.Target {
    private final MinecraftUiDraw draw = new MinecraftUiDraw();
    private final SkinFields fields = new SkinFields();
    private final SkinPainter painter;
    private final ShownSlots slots;

    SkinScreen(AbstractContainerMenu menu, Inventory inventory, Component title, SkinView skin, SkinPlan.Window window) {
        super(menu, inventory, title, 176, window.height());
        this.painter = new SkinPainter(skin, window, title.getString(), PageTone.current());
        this.slots = new ShownSlots(menu, window);
        this.slots.show(painter.window());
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
        if (!painter.window().equals(before)) {
            slots.show(painter.window());
            centre();
        }
        syncFields();
    }

    @Override
    protected void init() {
        super.init();
        centre();
        syncFields();
    }

    /** Centres the window as the skin shows it, which may be shorter than the container it opened as. */
    private void centre() {
        topPos = (height - painter.window().height()) / 2;
    }

    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        return mouseX < left || mouseY < top || mouseX >= left + imageWidth || mouseY >= top + painter.window().height();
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

    private void syncFields() {
        fields.sync(font, painter, leftPos, topPos, this::addWidget, this::removeWidget);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        super.extractBackground(graphics, mouseX, mouseY, delta);
        painter.tone(PageTone.current());
        fields.ink(painter.fieldInk());
        painter.paintBack(draw.bind(graphics), leftPos, topPos, SkinFields.windowSlot(hoveredSlot, painter.window()));
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        super.extractSlots(graphics, mouseX, mouseY);
        draw.bind(graphics);
        painter.paintFront(draw, 0, 0, SkinFields.windowSlot(hoveredSlot, painter.window()));
        draw.pushPose();
        draw.translate(-leftPos, -topPos);
        for (EditBox box : fields.boxes()) {
            box.extractRenderState(graphics, mouseX, mouseY, 0.0F);
        }
        draw.popPose();
    }

    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        return !painter.blankAt(x, y, width, height) && super.isHovering(x, y, width, height, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!fields.contains(event.x(), event.y())) {
            fields.blur();
            setFocused(null);
        }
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
