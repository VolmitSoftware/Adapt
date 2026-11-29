package art.arcane.adapt.client.ui.kit;

import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.client.ui.UiDraw;
import art.arcane.adapt.client.ui.UiNineSlice;

/**
 * Optional textured chrome. A resource pack that provides {@code adapt:textures/gui/kit/<name>.png} with its slice
 * file {@code <name>.json} (see {@link art.arcane.adapt.client.ui.UiAssetCheck}) replaces the flat drawing of that
 * widget. Names: {@code panel}; {@code button}, {@code button_primary}, {@code button_destructive}, each with optional
 * {@code _hover} and {@code _pressed} variants (a disabled button is a stitched outline, never a texture); {@code tile} with {@code tile_hover} and
 * {@code tile_selected}; the tome's {@code spine}, {@code ribbon}, {@code bookmark}, {@code tooltip}, {@code field}, {@code chip}, the checkbox ({@code check}, {@code check_on}, drawn at their own size) and the
 * {@code token} medallion rims ({@code token_learned}, {@code token_maxed}, {@code token_locked}, drawn at their own
 * size). Arrow tabs draw the {@code button} textures. A missing variant uses its base name; a missing base keeps the
 * flat look. The client ships all of them, drawn from the {@link UiRamp} palette, and each slice file also records the
 * smallest size its piece keeps its shape at ({@code minWidth}, {@code minHeight}) or the size it is fixed to
 * ({@code fixedWidth}, {@code fixedHeight}); {@code panel.json} lists the cover thickness per side. The dark book draws
 * the same names from {@code kit/dark/}, each the light piece with its colours turned by
 * {@link art.arcane.adapt.client.theme.ToneRule#dark(int)}.
 */
public final class UiChrome {
    public static final String PANEL = "panel";
    public static final String BUTTON = "button";
    public static final String TILE = "tile";
    private static final String ROOT = "adapt:textures/gui/kit/";
    private static final String DARK_ROOT = ROOT + "dark/";

    private UiChrome() {
    }

    /** The texture of a piece that is art on either paper, such as the bookmark's cloth. */
    public static String artTextureId(String name) {
        return ROOT + name + ".png";
    }

    /** The texture of piece {@code name} in the current tone. */
    public static String textureId(String name) {
        return (PageTone.dark() ? DARK_ROOT : ROOT) + name + ".png";
    }

    /** Draws {@code name} (or its {@code state} variant when there is one) over the box; false when no pack provides it. */
    public static boolean paint(UiDraw draw, String name, String state, UiRect box) {
        UiNineSlice slice = state == null ? null : draw.sprites().nineSlice(textureId(name + '_' + state));
        if (slice == null) {
            slice = draw.sprites().nineSlice(textureId(name));
        }
        if (slice == null) {
            return false;
        }
        slice.paint(draw, box.x(), box.y(), box.width(), box.height());
        return true;
    }
}
