package art.arcane.adapt.pack.bake;

import art.arcane.adapt.api.asset.AssetEntry;
import art.arcane.adapt.client.skin.SkinPlan;
import art.arcane.adapt.client.theme.PageTone;
import art.arcane.adapt.engine.asset.AssetCatalog;
import art.arcane.adapt.engine.asset.InstalledBundle;
import art.arcane.adapt.pack.layout.PackArt;
import art.arcane.adapt.pack.layout.SkinArt;
import art.arcane.adapt.pack.manifest.PackKeys;
import art.arcane.adapt.pack.raster.Raster;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/**
 * The glyphs of skinned chest pages ({@link SkinArt#pieces}) for every kit folder under {@code gui/skin/} that has a page,
 * from the same art the client mod draws: the kit's pieces on light paper and its {@code dark/} copies on dark paper (its
 * light pieces turned by {@link ArtRules#dark} when it has none), rims and ghosts tinted as {@link SkinPlan} tints them.
 */
final class SkinBake {
    private static final String SKIN = "gui/skin/";
    private static final String GHOSTS = SKIN + "ghost/";

    private SkinBake() {
    }

    /** One glyph: its paint piece and its art on light and on dark paper. */
    record Piece(PackArt.Paint paint, Raster light, Raster dark) {
    }

    static List<Piece> pieces(AssetCatalog catalog) {
        TreeMap<String, String> kits = new TreeMap<>();
        TreeMap<String, Id> ghosts = new TreeMap<>();
        for (InstalledBundle bundle : catalog.bundles()) {
            for (AssetEntry entry : bundle.entries()) {
                String path = entry.id().path();
                if (!PackBake.reads(entry) || !path.startsWith(SKIN)) {
                    continue;
                }
                String[] parts = path.substring(SKIN.length()).split("/");
                if (path.startsWith(GHOSTS)) {
                    ghosts.putIfAbsent(path.substring(GHOSTS.length()), entry.id());
                } else if (parts.length == 2 && parts[1].equals(SkinPlan.PAGE)) {
                    kits.putIfAbsent(parts[0], entry.id().namespace());
                }
            }
        }
        List<Piece> pieces = new ArrayList<>();
        for (String kit : kits.keySet()) {
            String folder = SKIN + kit + "/";
            for (SkinArt.Piece piece : SkinArt.pieces(kit, new ArrayList<>(ghosts.keySet()))) {
                Raster light = PageTone.call(PageTone.LIGHT, () -> draw(catalog, kits.get(kit), folder, ghosts, piece, ""));
                Raster dark = PageTone.call(PageTone.DARK, () -> draw(catalog, kits.get(kit), folder, ghosts, piece, PackKeys.DARK));
                if (light != null && dark != null) {
                    pieces.add(new Piece(new PackArt.Paint(piece.key(), PackArt.Kind.ART, piece.piece(), piece.width(), piece.height(), piece.y(), 0),
                            light, dark));
                }
            }
        }
        return pieces;
    }

    /**
     * {@code piece} drawn in the current tone from the art in {@code namespace}'s {@code folder} ({@code tone} is
     * {@code dark/} on dark paper); null when it is missing.
     */
    private static Raster draw(AssetCatalog catalog, String namespace, String folder, TreeMap<String, Id> ghosts, SkinArt.Piece piece,
                               String tone) {
        if (piece.piece().startsWith(SkinPlan.GHOST)) {
            byte[] png = catalog.sprite(ghosts.get(piece.piece().substring(SkinPlan.GHOST.length()))).orElse(null);
            int ink = SkinPlan.ink(SkinPlan.Ink.TEXT, PageTone.current());
            return png == null ? null : tinted(Raster.decode(png), (SkinPlan.GHOST_ALPHA << 24) | (ink & 0xFFFFFF));
        }
        byte[] png = art(catalog, namespace, folder, piece.piece(), tone);
        if (png == null) {
            return null;
        }
        return switch (piece.piece()) {
            case SkinPlan.PAGE -> KitBake.nine(png, piece.width(), piece.height(), SkinArt.PAGE_BORDER);
            case SkinPlan.PANEL -> panel(png, piece);
            case SkinPlan.RIM -> tinted(Raster.decode(png), SkinPlan.tint(piece.tone(), PageTone.current()));
            default -> Raster.decode(png);
        };
    }

    /**
     * A panel part, cut from the panel nine-sliced one cell wide: its caps, or the cell between them. Strips compose any
     * width exactly while the art's middle columns repeat, as the shipped panels' do.
     */
    private static Raster panel(byte[] png, SkinArt.Piece piece) {
        Raster whole = KitBake.nine(png, (2 * SkinArt.PANEL_CAP) + SkinPlan.CELL, piece.height(), SkinArt.PANEL_BORDER);
        int from = switch (piece.part()) {
            case SkinArt.LEFT -> 0;
            case SkinArt.MIDDLE -> SkinArt.PANEL_CAP;
            default -> SkinArt.PANEL_CAP + SkinPlan.CELL;
        };
        return whole.crop(from, 0, piece.width(), piece.height());
    }

    /** The kit's PNG of {@code name} for {@code tone}: the dark copy when asked and present, else the light one turned dark. */
    private static byte[] art(AssetCatalog catalog, String namespace, String folder, String name, String tone) {
        byte[] light = catalog.sprite(Id.of(namespace, folder + name)).orElse(null);
        if (tone.isEmpty() || light == null) {
            return light;
        }
        byte[] dark = catalog.sprite(Id.of(namespace, folder + tone + name)).orElse(null);
        return dark != null ? dark : ArtRules.dark(Raster.decode(light)).png();
    }

    /** {@code raster} multiplied channel by channel, alpha too, by the ARGB {@code tint}. */
    private static Raster tinted(Raster raster, int tint) {
        Raster out = new Raster(raster.width(), raster.height());
        for (int y = 0; y < raster.height(); y++) {
            for (int x = 0; x < raster.width(); x++) {
                int argb = raster.get(x, y);
                int value = 0;
                for (int shift = 0; shift < 32; shift += 8) {
                    value |= ((((argb >>> shift) & 0xFF) * ((tint >>> shift) & 0xFF)) / 255) << shift;
                }
                out.set(x, y, value);
            }
        }
        return out;
    }
}
