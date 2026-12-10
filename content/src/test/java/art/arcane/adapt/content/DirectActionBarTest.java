package art.arcane.adapt.content;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Content speaks to the action bar through HudStatus, never by sending action bar text past the HUD. */
class DirectActionBarTest {
  private static final Path ROOT = Path.of("src/main/java/art/arcane/adapt/content");

  @Test
  void noContentSendsActionBarTextDirectly() throws IOException {
    List<String> offenders;
    try (Stream<Path> files = Files.walk(ROOT)) {
      offenders = files.filter((Path file) -> file.toString().endsWith(".java"))
          .filter(DirectActionBarTest::sendsActionBar)
          .map((Path file) -> ROOT.relativize(file).toString())
          .sorted()
          .toList();
    }

    assertThat(offenders).isEmpty();
  }

  private static boolean sendsActionBar(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8).contains(".sendActionBar(");
    } catch (IOException e) {
      throw new IllegalStateException(file.toString(), e);
    }
  }
}
