package art.arcane.adapt.engine.asset;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/** Every PNG the encoder writes reads back to exactly the pixels it was given, in its own reader and in ImageIO's. */
class PngImagesTest {
  @Test
  void fewColoursAreIndexedAtTheFewestBitsAndReadBackExactly() throws IOException {
    Random random = new Random(7);
    for (int colours : new int[]{1, 2, 3, 4, 5, 16, 17, 255, 256}) {
      int[] palette = new int[colours];
      for (int index = 0; index < colours; index++) {
        palette[index] = index == 0 ? 0x00123456 : random.nextInt();
      }
      int[] pixels = new int[37 * 11];
      for (int index = 0; index < pixels.length; index++) {
        pixels[index] = palette[index < colours ? index : random.nextInt(colours)];
      }
      byte[] png = PngImages.encode(37, 11, pixels);
      int depth = colours <= 2 ? 1 : colours <= 4 ? 2 : colours <= 16 ? 4 : 8;
      assertThat(png[25]).as(colours + " colours").isEqualTo((byte) 3);
      assertThat(png[24]).as(colours + " colours").isEqualTo((byte) depth);
      assertRoundTrip(37, 11, pixels, png);
    }
  }

  @Test
  void manyColoursKeepEveryChannelWithOrWithoutAlpha() throws IOException {
    Random random = new Random(11);
    int[] opaque = new int[64 * 9];
    int[] translucent = new int[64 * 9];
    for (int index = 0; index < opaque.length; index++) {
      opaque[index] = 0xFF000000 | random.nextInt();
      translucent[index] = random.nextInt();
    }
    byte[] rgb = PngImages.encode(64, 9, opaque);
    byte[] rgba = PngImages.encode(64, 9, translucent);
    assertThat(rgb[25]).isEqualTo((byte) 2);
    assertThat(rgba[25]).isEqualTo((byte) 6);
    assertRoundTrip(64, 9, opaque, rgb);
    assertRoundTrip(64, 9, translucent, rgba);
  }

  @Test
  void theSamePixelsGiveTheSameBytes() {
    int[] pixels = new int[16 * 16];
    for (int index = 0; index < pixels.length; index++) {
      pixels[index] = index % 3 == 0 ? 0 : 0xFF00FF00 + index;
    }
    assertThat(PngImages.encode(16, 16, pixels)).isEqualTo(PngImages.encode(16, 16, pixels.clone()));
  }

  private static void assertRoundTrip(int width, int height, int[] pixels, byte[] png) throws IOException {
    assertThat(PngImages.decode(png)).containsExactly(pixels);
    BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
    int[] read = image.getRGB(0, 0, width, height, null, 0, width);
    for (int index = 0; index < pixels.length; index++) {
      if (pixels[index] >>> 24 != 0) {
        assertThat(read[index]).as("pixel " + index).isEqualTo(pixels[index]);
      }
    }
  }
}
