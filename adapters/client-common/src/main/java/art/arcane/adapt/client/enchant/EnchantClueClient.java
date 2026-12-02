package art.arcane.adapt.client.enchant;

import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.platform.value.Id;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;

/**
 * Every enchantment an offer row of the open enchanting screen hints at, drawn beside the row while it is hovered, with
 * the icon item of each clue that has one.
 */
public final class EnchantClueClient {
    static final int ROWS = 3;
    static final int IMAGE_WIDTH = 176;
    static final int IMAGE_HEIGHT = 166;
    static final int ROW_LEFT = 60;
    static final int ROW_TOP = 14;
    static final int ROW_WIDTH = 108;
    static final int ROW_HEIGHT = 19;
    private static final int PAD = 3;
    private static final int ICON_SIZE = 16;
    private static final int BACK = 0xF0100010;
    private static final int BORDER = 0x805000FF;
    private static final int TEXT = 0xFFA8A8FF;
    private static final FxFrame.EnchantClues[] CLUES = new FxFrame.EnchantClues[ROWS];

    private EnchantClueClient() {
    }

    public static synchronized void accept(FxFrame.EnchantClues frame) {
        if (frame.slot() >= 0 && frame.slot() < ROWS) {
            CLUES[frame.slot()] = frame;
        }
    }

    public static synchronized void reset() {
        for (int row = 0; row < ROWS; row++) {
            CLUES[row] = null;
        }
    }

    /** The row 0 to 2 under the mouse on a screen of this size, or -1. */
    static int row(int screenWidth, int screenHeight, int mouseX, int mouseY) {
        int left = ((screenWidth - IMAGE_WIDTH) / 2) + ROW_LEFT;
        int top = ((screenHeight - IMAGE_HEIGHT) / 2) + ROW_TOP;
        if (mouseX < left || mouseX >= left + ROW_WIDTH || mouseY < top || mouseY >= top + (ROWS * ROW_HEIGHT)) {
            return -1;
        }
        return (mouseY - top) / ROW_HEIGHT;
    }

    /** Draws the hovered row's full clue list left of the cursor when it hints at more than the vanilla one. */
    public static void render(UiDraw draw, int screenWidth, int screenHeight, int mouseX, int mouseY) {
        int row = row(screenWidth, screenHeight, mouseX, mouseY);
        FxFrame.EnchantClues clues;
        synchronized (EnchantClueClient.class) {
            clues = row < 0 ? null : CLUES[row];
        }
        if (clues == null || (clues.enchantments().size() < 2 && clues.icons().isEmpty())
            || clues.enchantments().isEmpty()) {
            return;
        }
        List<String> lines = new ArrayList<>(clues.enchantments().size());
        int width = 0;
        for (int index = 0; index < clues.enchantments().size(); index++) {
            String line = name(clues.enchantments().get(index), clues.levels().get(index));
            lines.add(line);
            width = Math.max(width, draw.textWidth(line));
        }
        int iconColumn = clues.icons().isEmpty() ? 0 : ICON_SIZE + PAD;
        int lineHeight = clues.icons().isEmpty() ? draw.lineHeight() : Math.max(draw.lineHeight(), ICON_SIZE);
        int inner = width + iconColumn;
        int height = lines.size() * lineHeight;
        int left = Math.max(PAD, mouseX - 12 - inner - (PAD * 2));
        int top = Math.max(PAD, mouseY - 12);
        draw.nextLayer();
        draw.fill(left - 1, top - 1, left + inner + (PAD * 2) + 1, top + height + (PAD * 2) + 1, BORDER);
        draw.fill(left, top, left + inner + (PAD * 2), top + height + (PAD * 2), BACK);
        for (int index = 0; index < lines.size(); index++) {
            int rowTop = top + PAD + (index * lineHeight);
            Id icon = clues.icon(index);
            if (icon != null) {
                draw.item(icon.toString(), null, left + PAD, rowTop);
            }
            draw.text(lines.get(index), left + PAD + iconColumn, rowTop + ((lineHeight - draw.lineHeight()) / 2), TEXT,
                true);
        }
    }

    private static String name(Id enchantment, int level) {
        String name = I18n.get("enchantment." + enchantment.namespace() + "." + enchantment.path());
        return level > 0 ? name + " " + I18n.get("enchantment.level." + level) : name;
    }
}
