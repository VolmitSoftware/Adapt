package art.arcane.adapt.engine.notification;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Only the HUD itself sends action bar text; everything else in core goes through AdaptHud. */
class DirectActionBarTest {
  private static final Path ROOT = Path.of("src/main/java");
  private static final Set<String> HUD = Set.of(
      "art/arcane/adapt/engine/notification/AdaptHud.java",
      "art/arcane/adapt/engine/notification/ActionBarHud.java",
      "art/arcane/adapt/pack/hud/PackHudPort.java");

  @Test
  void onlyTheHudSendsActionBarText() throws IOException {
    List<String> offenders;
    try (Stream<Path> files = Files.walk(ROOT)) {
      offenders = files.filter((Path file) -> file.toString().endsWith(".java"))
          .filter(DirectActionBarTest::sendsActionBar)
          .map((Path file) -> ROOT.relativize(file).toString().replace('\\', '/'))
          .filter((String file) -> !HUD.contains(file))
          .sorted()
          .toList();
    }

    assertThat(offenders).isEmpty();
  }

  private static boolean sendsActionBar(Path file) {
    try {
      String source = Files.readString(file, StandardCharsets.UTF_8);
      return source.contains(".sendActionBar(") || source.contains("::sendActionBar");
    } catch (IOException e) {
      throw new IllegalStateException(file.toString(), e);
    }
  }
}
