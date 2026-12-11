package art.arcane.adapt.client.skin;

import art.arcane.adapt.client.hud.HudPaint;
import art.arcane.adapt.client.protocol.SkinView;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiNineSlice;
import art.arcane.adapt.client.ui.UiTexture;
import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Draws a {@link SkinPlan} through {@link UiDraw}, version-neutral: {@link #paintBack} before the slots, the screen's
 * items, then {@link #paintFront} for the cells whose ghost replaces the item, the text and the field backings. Origins
 * are the container's top-left in the coordinates the caller draws in.
 */
public final class SkinPainter {
    public static final String ROOT = "adapt:textures/gui/skin/";
    public static final String BUTTON_HOVER = "button_hover";
    /** Lift for the front pass on versions that depth-sort GUI draws; above items, below the carried stack. */
    public static final float FRONT_DEPTH = 300.0F;
    private static final int OPAQUE_WHITE = 0xFFFFFFFF;
    private static final int FIELD_RULE_ALPHA = 0x60;

    private final String title;
    private final SkinPlan.Window container;
    private SkinPlan.Window window;
    private SkinView view;
    private PageTone tone;
    private SkinPlan.Steps steps;
    private List<FieldBox> fields;

    /** A text entry's rectangle in container pixels, its button's slot and the text the server last sent. */
    public record FieldBox(int slot, int x, int y, int width, int height, String value) {
        public FieldBox {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * Paints {@code view} over {@code container}, the window it was claimed by, as the window the skin shows of it
     * ({@link SkinPlan.Window#shown}).
     */
    public SkinPainter(SkinView view, SkinPlan.Window container, String title, PageTone tone) {
        this.view = Objects.requireNonNull(view, "view");
        this.container = Objects.requireNonNull(container, "container");
        this.window = container.shown(view.skin());
        this.title = Objects.requireNonNull(title, "title");
        this.tone = Objects.requireNonNull(tone, "tone");
        replan();
    }

    public SkinView view() {
        return view;
    }

    /** The window as the skin shows it: the claimed container less any trailing rows the skin leaves off. */
    public SkinPlan.Window window() {
        return window;
    }

    public PageTone tone() {
        return tone;
    }

    public SkinPlan.Steps steps() {
        return steps;
    }

    public List<FieldBox> fields() {
        return fields;
    }

    public void apply(SkinView next) {
        view = Objects.requireNonNull(next, "next");
        window = container.shown(next.skin());
        replan();
    }

    /** Follows the client's page tone; plans again only when it changed. */
    public void tone(PageTone next) {
        if (next != tone) {
            tone = Objects.requireNonNull(next, "next");
            replan();
        }
    }

    /** Whether the item in window {@code slot} is covered by its ghost. */
    public boolean hides(int slot) {
        return steps.hidden().contains(slot);
    }

    /**
     * Whether the 16x16 item area at container pixel ({@code x}, {@code y}) is a window slot drawn as page background,
     * which then shows no tooltip or hover highlight.
     */
    public boolean blankAt(int x, int y, int width, int height) {
        int column = (x - window.slotX()) / SkinPlan.CELL;
        int row = (y - window.slotY()) / SkinPlan.CELL;
        if (width != 16 || height != 16 || x < window.slotX() || y < window.slotY() || column >= window.columns()
                || row >= window.rows() || x != window.slotX() + (column * SkinPlan.CELL) || y != window.slotY() + (row * SkinPlan.CELL)) {
            return false;
        }
        MenuSkin.Cell cell = view.skin().cells().get(window.slot(row, column));
        return cell != null && SkinPlan.background(cell);
    }

    /** Every sprite of the plan; the button under {@code hoveredSlot} (a window slot, or -1) shows its hover art. */
    public void paintBack(UiDraw draw, int left, int top, int hoveredSlot) {
        String folder = folder(draw);
        for (SkinPlan.Sprite sprite : steps.sprites()) {
            paint(draw, folder, sprite, left, top, hoveredSlot);
        }
    }

    /**
     * Paper over the items of hidden cells (background filler and ghosted sockets), their wells and ghosts again, the field
     * backings and the text, raised above the items.
     */
    public void paintFront(UiDraw draw, int left, int top, int hoveredSlot) {
        String folder = folder(draw);
        draw.pushPose();
        draw.nextLayer();
        draw.depth(FRONT_DEPTH);
        for (int slot : steps.hidden()) {
            int column = slot % window.columns();
            int row = slot / window.columns();
            int x = left + window.cellX(column) + 1;
            int y = top + window.cellY(row) + 1;
            draw.fill(x, y, x + 16, y + 16, SkinPlan.papers(tone).get(inPanel(column, row) ? 1 : 0));
        }
        for (SkinPlan.Sprite sprite : steps.sprites()) {
            int slot = slotAt(sprite.x(), sprite.y());
            if (slot >= 0 && hides(slot) && !sprite.piece().equals(SkinPlan.PAGE) && !sprite.piece().equals(SkinPlan.PANEL)) {
                paint(draw, folder, sprite, left, top, hoveredSlot);
            }
        }
        int paper = SkinPlan.papers(tone).get(1);
        int rule = (FIELD_RULE_ALPHA << 24) | (SkinPlan.ink(SkinPlan.Ink.TEXT, tone) & 0xFFFFFF);
        for (FieldBox field : fields) {
            int x = left + field.x();
            int y = top + field.y();
            draw.fill(x, y, x + field.width(), y + field.height(), paper);
            draw.fill(x, y + field.height() - 1, x + field.width(), y + field.height(), rule);
        }
        for (SkinPlan.Text text : steps.texts()) {
            List<String> lines = lines(draw, text);
            for (int line = 0; line < lines.size(); line++) {
                String shown = lines.get(line);
                int width = draw.textWidth(shown);
                int x = switch (text.align()) {
                    case CENTER -> text.x() + ((text.width() - width) / 2);
                    case RIGHT -> text.x() + text.width() - width;
                    default -> text.x();
                };
                draw.text(shown, left + x, top + text.y() + (line * SkinPlan.LINE_PITCH), text.colour(), false);
            }
        }
        draw.popPose();
    }

    /** The text broken at spaces into at most its plan's lines, the last cut short when words are left over. */
    static List<String> lines(UiDraw draw, SkinPlan.Text text) {
        if (text.lines() <= 1 || draw.textWidth(text.text()) <= text.width()) {
            return List.of(HudPaint.fit(draw, text.text(), text.width()));
        }
        String[] words = text.text().trim().split(" +");
        List<String> lines = new ArrayList<>();
        int index = 0;
        while (index < words.length && lines.size() < text.lines() - 1) {
            StringBuilder line = new StringBuilder(words[index++]);
            while (index < words.length && draw.textWidth(line + " " + words[index]) <= text.width()) {
                line.append(' ').append(words[index++]);
            }
            lines.add(HudPaint.fit(draw, line.toString(), text.width()));
        }
        if (index < words.length) {
            lines.add(HudPaint.fit(draw, String.join(" ", Arrays.copyOfRange(words, index, words.length)), text.width()));
        }
        return lines;
    }

    /** Whether a panel covers the cell, so its paper is the panel's. */
    private boolean inPanel(int column, int row) {
        for (MenuSkin.Panel panel : view.skin().panels()) {
            if (column >= panel.column() && column < panel.column() + panel.width() && row >= panel.row()
                    && row < panel.row() + panel.height()) {
                return true;
            }
        }
        return false;
    }

    /** The ink typed text is drawn in. */
    public int fieldInk() {
        return SkinPlan.ink(SkinPlan.Ink.TEXT, tone);
    }

    /** The ink of an empty field's placeholder, the kit's idle grey. */
    public int fieldHint() {
        return SkinPlan.tint(MenuSkin.Tone.IDLE, tone);
    }

    private void replan() {
        steps = SkinPlan.plan(view.skin(), window, title, view.skin().cells(), tone);
        List<FieldBox> boxes = new ArrayList<>();
        for (SkinView.SkinField entry : view.fields()) {
            MenuSkin.Field field = entry.field();
            if (field.row() < window.rows() && field.column() + field.width() <= window.columns()) {
                // The first cell holds the field's button; a wider field leaves it showing and starts in the next cell.
                int skip = field.width() > 1 ? 1 : 0;
                boxes.add(new FieldBox(window.slot(field.row(), field.column()), window.cellX(field.column() + skip) + 1,
                        window.cellY(field.row()) + 1, ((field.width() - skip) * SkinPlan.CELL) - 2, SkinPlan.CELL - 2, entry.value()));
            }
        }
        fields = List.copyOf(boxes);
    }

    /** The art folder: the skin's kit when the packs carry it, else {@link SkinPlan#FALLBACK_KIT}; dark art on dark paper. */
    private String folder(UiDraw draw) {
        return folder(draw, view.skin().kit(), tone);
    }

    static String folder(UiDraw draw, String skinKit, PageTone pageTone) {
        String kit = skinKit;
        if (!draw.sprites().exists(ROOT + kit + "/" + SkinPlan.PAGE + ".png")) {
            kit = SkinPlan.FALLBACK_KIT;
        }
        return ROOT + kit + (pageTone == PageTone.DARK ? "/dark/" : "/");
    }

    /** The window slot whose cell starts at container pixel (x, y) or holds it one pixel in, or -1. */
    private int slotAt(int x, int y) {
        int column = Math.floorDiv(x - window.cellX(0), SkinPlan.CELL);
        int row = Math.floorDiv(y - window.cellY(0), SkinPlan.CELL);
        if (x < window.cellX(0) || y < window.cellY(0) || column >= window.columns() || row >= window.rows()) {
            return -1;
        }
        return window.slot(row, column);
    }

    private void paint(UiDraw draw, String folder, SkinPlan.Sprite sprite, int left, int top, int hoveredSlot) {
        String piece = sprite.piece();
        int x = left + sprite.x();
        int y = top + sprite.y();
        int colour = sprite.tint() == -1 ? OPAQUE_WHITE : sprite.tint();
        if (piece.startsWith(SkinPlan.GHOST)) {
            blit(draw, draw.sprites().texture(ROOT + piece + ".png"), x, y, sprite.width(), sprite.height(), colour);
            return;
        }
        if (piece.equals(SkinPlan.PAGE) || piece.equals(SkinPlan.PANEL)) {
            UiNineSlice slice = draw.sprites().nineSlice(folder + piece + ".png");
            if (slice != null) {
                nineSlice(draw, slice, x, y, sprite.width(), sprite.height(), colour);
            }
            return;
        }
        UiTexture texture = null;
        if (piece.equals(SkinPlan.BUTTON) && hoveredSlot >= 0 && slotAt(sprite.x(), sprite.y()) == hoveredSlot) {
            texture = draw.sprites().texture(folder + BUTTON_HOVER + ".png");
        }
        if (texture == null) {
            texture = draw.sprites().texture(folder + piece + ".png");
        }
        blit(draw, texture, x, y, sprite.width(), sprite.height(), colour);
    }

    static void blit(UiDraw draw, UiTexture texture, int x, int y, int width, int height, int colour) {
        if (texture != null) {
            draw.blit(texture, x, y, width, height, 0, 0, texture.width(), texture.height(), colour);
        }
    }

    /** {@code slice} stretched over the box with corners of its border kept, every piece multiplied by {@code colour}. */
    static void nineSlice(UiDraw draw, UiNineSlice slice, int x, int y, int width, int height, int colour) {
        UiTexture texture = slice.texture();
        int edge = Math.max(0, Math.min(slice.border() / slice.scale(), Math.min(width, height) / 2));
        int source = edge * slice.scale();
        int[] targetX = {x, x + edge, x + width - edge};
        int[] targetWidth = {edge, width - (edge * 2), edge};
        int[] targetY = {y, y + edge, y + height - edge};
        int[] targetHeight = {edge, height - (edge * 2), edge};
        int[] sourceX = {0, source, texture.width() - source};
        int[] sourceWidth = {source, texture.width() - (source * 2), source};
        int[] sourceY = {0, source, texture.height() - source};
        int[] sourceHeight = {source, texture.height() - (source * 2), source};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                if (targetWidth[column] > 0 && targetHeight[row] > 0 && sourceWidth[column] > 0 && sourceHeight[row] > 0) {
                    draw.blit(texture, targetX[column], targetY[row], targetWidth[column], targetHeight[row], sourceX[column],
                            sourceY[row], sourceWidth[column], sourceHeight[row], colour);
                }
            }
        }
    }
}
