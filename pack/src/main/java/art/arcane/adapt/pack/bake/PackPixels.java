package art.arcane.adapt.pack.bake;

import art.arcane.adapt.engine.asset.AssetPixels;
import art.arcane.adapt.pack.raster.Raster;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;

/**
 * The pack project's images as the build packs them: one file of raw pixels in place of the PNGs, which the plugin
 * jar's payload compresses far smaller. It holds the fixed art ({@code art/...}), the kit overrides' atlases
 * ({@code kits/...}) and the client's effect textures ({@code fx/...}), each under its path without {@code .png}.
 * The file has the format {@link AssetPixels} reads.
 */
public final class PackPixels {
    public static final String RESOURCE = "/art/arcane/adapt/pack/art/pixels.bin";
    private static volatile Map<String, Raster> images;

    private PackPixels() {
    }

    /** A copy of the image at {@code key}, or null when the build packed none. */
    public static Raster raster(String key) {
        Raster image = images().get(key);
        return image == null ? null : image.copy();
    }

    /** The image at {@code key} as a PNG, or null when the build packed none. */
    public static byte[] png(String key) {
        Raster image = images().get(key);
        return image == null ? null : image.png();
    }

    /** The whole file, for hashing a bake's inputs. */
    public static byte[] bytes() {
        try (InputStream in = PackPixels.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing " + RESOURCE);
            }
            return in.readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Map<String, Raster> images() {
        Map<String, Raster> loaded = images;
        if (loaded == null) {
            synchronized (PackPixels.class) {
                loaded = images;
                if (loaded == null) {
                    loaded = read();
                    images = loaded;
                }
            }
        }
        return loaded;
    }

    private static Map<String, Raster> read() {
        Map<String, Raster> read = new TreeMap<>();
        try (InputStream in = PackPixels.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("missing " + RESOURCE);
            }
            for (Map.Entry<String, AssetPixels.Image> image : AssetPixels.read(in).entrySet()) {
                Raster raster = new Raster(image.getValue().width(), image.getValue().height());
                System.arraycopy(image.getValue().pixels(), 0, raster.pixels(), 0, raster.pixels().length);
                read.put(image.getKey(), raster);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        return read;
    }
}
