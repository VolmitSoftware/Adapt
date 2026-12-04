package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiTexture;
import art.arcane.adapt.client.view.IconSprites;

/**
 * The masterwork emblem, a fleur-de-lis drawn as a white sprite tinted at draw time. The vanilla bitmap font has no
 * glyph for it and the unifont fallback stands taller than the text, so server text carrying the emblem character is
 * drawn with the character taken out and the sprite in its place, {@link #GAP} from the text on either side.
 */
public final class Hallmark {
    public static final int SIZE = 7;
    public static final int GAP = 2;
    private static final int EMBLEM = 0x269C;
    private static final String SPRITE = IconSprites.mark("masterwork");

    private Hallmark() {
    }

    /** Draws the emblem with its top left at (x, top), the cap height of a text line drawn at {@code top}. */
    public static void draw(UiDraw draw, int x, int top, int argb) {
        UiTexture texture = draw.sprites().texture(SPRITE);
        if (texture != null) {
            draw.blit(texture, x, top, SIZE, SIZE, 0, 0, texture.width(), texture.height(), argb);
        }
    }

    public static boolean in(String text) {
        return text != null && text.indexOf(EMBLEM) >= 0;
    }

    /** Width of {@code text} as {@link #text} draws it; the font's width for text without the emblem. */
    public static int width(UiDraw draw, String text) {
        if (!in(text)) {
            return draw.textWidth(text);
        }
        String before = before(text);
        String after = after(text);
        int width = (before.isEmpty() ? 0 : draw.textWidth(before) + GAP) + SIZE;
        return LegacyText.isBlank(after) ? width : width + GAP + draw.textWidth(after);
    }

    /** Draws {@code text} on one line with its emblem as the sprite in {@code emblem}; plain text is drawn as it is. */
    public static void text(UiDraw draw, String text, int x, int y, int argb, boolean shadow, int emblem) {
        if (!in(text)) {
            draw.text(text, x, y, argb, shadow);
            return;
        }
        String before = before(text);
        String after = after(text);
        int left = x;
        if (!before.isEmpty()) {
            draw.text(before, left, y, argb, shadow);
            left += draw.textWidth(before) + GAP;
        }
        draw(draw, left, y, emblem);
        if (!LegacyText.isBlank(after)) {
            draw.text(after, left + SIZE + GAP, y, argb, shadow);
        }
    }

    /** {@code text} cut before its emblem with an ellipsis until it fits {@code maxWidth}, keeping the emblem and what follows. */
    public static String fit(UiDraw draw, String text, int maxWidth) {
        if (!in(text)) {
            return LegacyText.truncate(draw, text, maxWidth);
        }
        if (width(draw, text) <= maxWidth) {
            return text;
        }
        String before = before(text);
        String rest = text.substring(text.indexOf(EMBLEM));
        int room = maxWidth - (width(draw, text) - draw.textWidth(before));
        return LegacyText.truncate(draw, before, Math.max(0, room)) + " " + rest;
    }

    /** The text before the emblem without the spaces and formatting codes that lead up to it. */
    private static String before(String text) {
        int end = text.indexOf(EMBLEM);
        while (end > 0) {
            if (text.charAt(end - 1) == ' ') {
                end--;
            } else if (end > 1 && text.charAt(end - 2) == LegacyText.SECTION) {
                end -= 2;
            } else {
                break;
            }
        }
        return text.substring(0, end);
    }

    /** The text after the emblem without the spaces between it and the next visible character; codes are kept. */
    private static String after(String text) {
        String rest = text.substring(text.indexOf(EMBLEM) + Character.charCount(EMBLEM));
        StringBuilder out = new StringBuilder(rest.length());
        int index = 0;
        while (index < rest.length()) {
            char next = rest.charAt(index);
            if (next == LegacyText.SECTION && index + 1 < rest.length()) {
                out.append(next).append(rest.charAt(index + 1));
                index += 2;
            } else if (next == ' ') {
                index++;
            } else {
                break;
            }
        }
        return out.append(rest, index, rest.length()).toString();
    }
}
