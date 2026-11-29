package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.theme.ToneRule;

/**
 * Colour, spacing and type tokens for every kit widget. Colours are ARGB. The default look is an open tome: ink on
 * parchment inside a leather cover, the Minecraft font with no shadow under ink, and muted gold, moss, wine and dusty
 * blue for accents, every colour taken from {@link UiRamp}; {@link #DARK} is the same book on dark paper. Section-sign colour codes in text are redrawn in {@link #legacyColours} so server text stays
 * readable on the page. The density is compact (14 unit controls, 4 unit padding) because the font cannot shrink, so
 * space is won through layout. Screens pass a skill's colour through {@link #withAccent(int)}.
 *
 * @param frame         thickness of a panel's cover rim, inside which padding starts
 * @param ribbon        the title ribbon's cloth
 * @param textInverse   text on dark fills such as the ribbon and learned level pips, cream on either paper
 * @param controlHeight height of buttons, fields and tabs
 * @param tileSize      default icon tile size; a vanilla slot is 18
 * @param legacyColours the 16 colours legacy codes 0-9 and a-f draw in
 */
public record UiTheme(
        int panel,
        int panelBorder,
        int panelHighlight,
        int header,
        int surface,
        int surfaceHover,
        int surfacePressed,
        int surfaceBorder,
        int tile,
        int tileBorder,
        int text,
        int textMuted,
        int textDisabled,
        int accent,
        int destructive,
        int focus,
        int tooltip,
        int tooltipBorderTop,
        int tooltipBorderBottom,
        int scrim,
        int selection,
        int caret,
        int ribbon,
        int textInverse,
        int gap,
        int padding,
        int frame,
        int controlHeight,
        int tileSize,
        int[] legacyColours) {
    /** Section-sign colours 0-9 and a-f as ink that keeps WCAG AA on every parchment surface; dark paper mirrors them. */
    public static final int[] INK = {
            0xFF2E2216, 0xFF23406E, 0xFF2A4A18, 0xFF1C545A, 0xFF7E1E1A, 0xFF5E2A72, 0xFF6B440C, 0xFF5A4430,
            0xFF57493B, 0xFF2A4B86, 0xFF2E5619, 0xFF195260, 0xFF8D261D, 0xFF763078, 0xFF604807, 0xFF2E2216};

    /** The book on cream parchment. */
    public static final UiTheme LIGHT = of(PageTone.LIGHT);
    /** The same book on dark paper: paper and ink by {@link ToneRule#dark(int)}, leather and gilt kept. */
    public static final UiTheme DARK = of(PageTone.DARK);

    /** The theme of {@code tone}. */
    public static UiTheme of(PageTone tone) {
        return PageTone.call(tone, () -> new UiTheme(
                UiRamp.page(1),
                UiRamp.LEATHER[1],
                UiRamp.alpha(UiRamp.page(0), 0x30),
                UiRamp.alpha(UiRamp.ink(1), 0x18),
                UiRamp.page(3),
                UiRamp.page(2),
                UiRamp.page(4),
                UiRamp.page(7),
                UiRamp.alpha(UiRamp.ink(1), 0x14),
                UiRamp.page(5),
                UiRamp.ink(0),
                UiRamp.ink(1),
                UiRamp.ink(2),
                tone == PageTone.DARK ? UiRamp.blue(0) : UiRamp.BLUE[1],
                UiRamp.wine(2),
                UiRamp.blue(0),
                UiRamp.page(0),
                UiRamp.page(7),
                UiRamp.LEATHER[1],
                UiRamp.alpha(UiRamp.LEATHER[0], 0x80),
                UiRamp.blue(3),
                UiRamp.ink(0),
                UiRamp.LEATHER[2],
                UiRamp.PAGE[0],
                2,
                4,
                4,
                14,
                18,
                legacy(tone)));
    }

    /** The theme of the current tone. */
    public static UiTheme current() {
        return PageTone.dark() ? DARK : LIGHT;
    }

    private static int[] legacy(PageTone tone) {
        int[] colours = new int[INK.length];
        for (int code = 0; code < colours.length; code++) {
            colours[code] = ToneRule.toned(INK[code], tone);
        }
        return colours;
    }

    /** The page colour, opaque: what icons and text drawn on a panel stand on. */
    public int backdrop() {
        return UiContrast.over(panel, 0xFF000000);
    }

    public UiTheme withAccent(int color) {
        return new UiTheme(panel, panelBorder, panelHighlight, header, surface, surfaceHover, surfacePressed, surfaceBorder, tile,
                tileBorder, text, textMuted, textDisabled, color, destructive, focus, tooltip, tooltipBorderTop, tooltipBorderBottom,
                scrim, selection, caret, ribbon, textInverse, gap, padding, frame, controlHeight, tileSize, legacyColours);
    }
}
