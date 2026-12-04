package art.arcane.adapt.engine.asset;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Map;
import java.util.TreeMap;

/**
 * Images a build packed as one file of raw pixels in place of their PNGs, which the plugin jar's payload compresses far
 * smaller. The file is a count, then per image its key, width, height and palette (a colour count, 0 for none, then the
 * ARGB colours), then every image's pixels row by row in the same order: a palette index byte each, or the ARGB colour
 * when the image has no palette. An image read from
 * the pixels and the same image read from its PNG and passed through {@link #canonical} give the same bytes.
 */
public final class AssetPixels {
  /** The Bukkit jar's copy of the built-in GUI and item textures, keyed by their path below {@code assets/adapt/}. */
  public static final String BUILTIN = "assets/adapt/pixels.bin";

  /** One image: its size and its ARGB pixels row by row. */
  public record Image(int width, int height, int[] pixels) {
  }

  private AssetPixels() {
  }

  /** Every image in a pixel file, by key. */
  public static Map<String, Image> read(InputStream in) throws IOException {
    DataInputStream data = new DataInputStream(new BufferedInputStream(in));
    int count = data.readInt();
    String[] keys = new String[count];
    int[] widths = new int[count];
    int[] heights = new int[count];
    int[][] palettes = new int[count][];
    for (int index = 0; index < count; index++) {
      keys[index] = data.readUTF();
      widths[index] = data.readUnsignedShort();
      heights[index] = data.readUnsignedShort();
      palettes[index] = new int[data.readUnsignedShort()];
      for (int colour = 0; colour < palettes[index].length; colour++) {
        palettes[index][colour] = data.readInt();
      }
    }
    Map<String, Image> read = new TreeMap<>();
    for (int index = 0; index < count; index++) {
      int[] palette = palettes[index];
      int[] pixels = new int[widths[index] * heights[index]];
      for (int pixel = 0; pixel < pixels.length; pixel++) {
        pixels[pixel] = palette.length == 0 ? data.readInt() : palette[data.readUnsignedByte()];
      }
      read.put(keys[index], new Image(widths[index], heights[index], pixels));
    }
    return read;
  }

  /** The built-in images {@code loader} holds at {@link #BUILTIN}, by path; empty when it holds none. */
  public static Map<String, Image> builtin(ClassLoader loader) {
    try (InputStream in = loader.getResourceAsStream(BUILTIN)) {
      return in == null ? Map.of() : read(in);
    } catch (IOException failure) {
      throw new UncheckedIOException("Cannot read " + BUILTIN, failure);
    }
  }

  /** {@code image} as a PNG; the same pixels always give the same bytes. */
  public static byte[] png(Image image) {
    return PngImages.encode(image.width(), image.height(), image.pixels());
  }

  /** {@code png} decoded and encoded again: the bytes the packed copy of that image reads as. */
  public static byte[] canonical(byte[] png) {
    int[] size = PngImages.size(png);
    int[] pixels = PngImages.decode(png);
    if (size == null || pixels == null) {
      throw new IllegalArgumentException("not a readable PNG");
    }
    return PngImages.encode(size[0], size[1], pixels);
  }
}
