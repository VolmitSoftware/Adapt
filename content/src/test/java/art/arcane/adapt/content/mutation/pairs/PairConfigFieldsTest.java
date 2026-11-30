package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.mutation.Signature;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A config field that shares its name with an inherited one is written twice, so the saved file never matches the
 * defaults and is rewritten on every boot.
 */
class PairConfigFieldsTest {
  @Test
  void noAbilityConfigRedeclaresAnInheritedField() throws IOException, URISyntaxException, ClassNotFoundException {
    List<Class<?>> configs = abilityConfigs();
    List<String> clashes = new ArrayList<>();
    for (Class<?> config : configs) {
      Set<String> inherited = new HashSet<>();
      for (Class<?> parent = config.getSuperclass(); parent != null; parent = parent.getSuperclass()) {
        for (Field field : parent.getDeclaredFields()) {
          if (!Modifier.isStatic(field.getModifiers())) {
            inherited.add(field.getName());
          }
        }
      }
      for (Field field : config.getDeclaredFields()) {
        if (!Modifier.isStatic(field.getModifiers()) && inherited.contains(field.getName())) {
          clashes.add(config.getName() + "#" + field.getName());
        }
      }
    }

    assertThat(configs).hasSizeGreaterThan(1_000);
    assertThat(clashes).isEmpty();
  }

  private static List<Class<?>> abilityConfigs() throws IOException, URISyntaxException, ClassNotFoundException {
    Path root = Path.of(PairAbility.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    ClassLoader loader = PairAbility.class.getClassLoader();
    List<Class<?>> configs = new ArrayList<>();
    List<Path> files;
    try (Stream<Path> walk = Files.walk(root.resolve("art/arcane/adapt/content/mutation"))) {
      files = walk.filter((Path file) -> file.toString().endsWith(".class")).toList();
    }
    for (Path file : files) {
      String path = root.relativize(file).toString();
      String name = path.substring(0, path.length() - ".class".length()).replace(file.getFileSystem().getSeparator(), ".");
      Class<?> type = Class.forName(name, false, loader);
      if (type != Signature.Config.class && Signature.Config.class.isAssignableFrom(type)) {
        configs.add(type);
      }
    }
    return configs;
  }
}
