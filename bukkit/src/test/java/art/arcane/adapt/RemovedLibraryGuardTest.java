package art.arcane.adapt;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RemovedLibraryGuardTest {
  private static final Path BUKKIT_BUILD = Path.of("build.gradle");
  private static final String SHRINK_ANALYSIS_MAP =
      "add(distributionShrinkLibraries.name, 'com.googlecode.concurrentlinkedhashmap:concurrentlinkedhashmap-lru:1.4.2')";
  private static final List<Path> MAIN_ROOTS = List.of(Path.of("src/main"), Path.of("../core/src/main"), Path.of("../content/src/main"));
  private static final List<String> REMOVED_PACKAGES = List.of(
      "art.arcane.chrono",
      "art.arcane.spatial",
      "art.arcane.curse",
      "art.arcane.amulet",
      "art.arcane.fukkit",
      "com.googlecode.concurrentlinkedhashmap",
      "Fukkit.extensions",
      "Amulet.extensions"
  );
  private static final String MANIFOLD = "manifold";
  private static final List<String> REMOVED_BUILD_WORDS = List.of(
      "volmitdev",
      "fukkit",
      "amulet",
      MANIFOLD,
      "art.arcane.chrono",
      "art.arcane.spatial",
      "art.arcane.curse",
      "libs.chrono",
      "libs.spatial",
      "libs.curse",
      "concurrentlinkedhashmap",
      "libs.lur"
  );
  private static final List<Path> BUILD_FILES = List.of(
      BUKKIT_BUILD,
      Path.of("packaging"),
      Path.of("../build.gradle"),
      Path.of("../settings.gradle"),
      Path.of("../gradle.properties"),
      Path.of("../gradle/libs.versions.toml"),
      Path.of("../core/build.gradle")
  );
  private static final List<String> REMOVED_CLASSES = List.of(
      "manifold.rt.api.util.Pair",
      "manifold.ext.rt.api.Extension",
      "art.arcane.chrono.ChronoLatch",
      "art.arcane.chrono.PrecisionStopwatch",
      "art.arcane.chrono.RollingSequence",
      "art.arcane.spatial.matter.SpatialMatter",
      "art.arcane.spatial.mantle.Mantle",
      "art.arcane.curse.Curse",
      "art.arcane.amulet.Amulet",
      "art.arcane.fukkit.Fukkit",
      "com.googlecode.concurrentlinkedhashmap.ConcurrentLinkedHashMap"
  );

  @Test
  void mainSourcesAndResourcesDoNotMentionRemovedLibraries() throws IOException {
    List<Path> files = new ArrayList<>();
    for (Path mainRoot : MAIN_ROOTS) {
      files.addAll(regularFiles(mainRoot));
    }
    List<String> needles = new ArrayList<>(dotAndSlashForms(REMOVED_PACKAGES));
    needles.add(MANIFOLD);

    assertThat(files).hasSizeGreaterThan(1000);
    assertThat(mentions(files, needles, false)).isEmpty();
  }

  @Test
  void buildFilesDoNotMentionRemovedLibraries() throws IOException {
    List<Path> files = new ArrayList<>();
    for (Path buildFile : BUILD_FILES) {
      assertThat(buildFile).exists();
      files.addAll(regularFiles(buildFile));
    }

    files.remove(BUKKIT_BUILD);
    List<String> violations = mentions(files, REMOVED_BUILD_WORDS, true);
    List<String> bukkitBuild = new ArrayList<>(
        Files.readAllLines(BUKKIT_BUILD, StandardCharsets.ISO_8859_1).stream().map(String::strip).toList());
    bukkitBuild.remove(SHRINK_ANALYSIS_MAP);
    violations.addAll(mentions(BUKKIT_BUILD, String.join("\n", bukkitBuild), REMOVED_BUILD_WORDS, true));

    assertThat(violations).isEmpty();
  }

  @Test
  void compiledMainClassesDoNotLinkRemovedLibraries() throws IOException, URISyntaxException {
    List<String> needles = new ArrayList<>(dotAndSlashForms(REMOVED_PACKAGES));
    needles.add(MANIFOLD + "/");
    needles.add(MANIFOLD + ".");
    int classCount = 0;
    List<String> found = new ArrayList<>();
    for (Class<?> anchor : List.of(Adapt.class, AdaptCore.class)) {
      Path location = Path.of(anchor.getProtectionDomain().getCodeSource().getLocation().toURI());
      if (Files.isDirectory(location)) {
        List<Path> classFiles = classFiles(location);
        classCount += classFiles.size();
        found.addAll(mentions(classFiles, needles, false));
        continue;
      }
      try (FileSystem jar = FileSystems.newFileSystem(location)) {
        List<Path> classFiles = classFiles(jar.getPath("/"));
        classCount += classFiles.size();
        found.addAll(mentions(classFiles, needles, false));
      }
    }

    assertThat(classCount).isGreaterThan(1000);
    assertThat(found).isEmpty();
  }

  private static List<Path> classFiles(Path root) throws IOException {
    return regularFiles(root).stream()
        .filter(path -> path.toString().endsWith(".class"))
        .toList();
  }


  @Test
  void removedLibraryClassesAreNotOnTheTestClasspath() {
    ClassLoader loader = getClass().getClassLoader();
    for (String removed : REMOVED_CLASSES) {
      assertThatThrownBy(() -> Class.forName(removed, false, loader))
          .as(removed)
          .isInstanceOf(ClassNotFoundException.class);
      assertThat(loader.getResource(removed.replace('.', '/') + ".class")).as(removed).isNull();
    }
  }

  @Test
  void removedLibraryJarsAreNotOnTheTestClasspath() {
    List<String> jars = Stream.of(System.getProperty("java.class.path").split(File.pathSeparator))
        .map(entry -> Path.of(entry).getFileName().toString().toLowerCase(Locale.ROOT))
        .filter(name -> name.endsWith(".jar"))
        .toList();

    assertThat(jars).isNotEmpty();
    assertThat(jars).noneMatch(name -> name.startsWith("fukkit-")
        || name.startsWith("amulet-")
        || name.startsWith("chrono-")
        || name.startsWith("spatial-")
        || name.startsWith("curse-")
        || name.startsWith("concurrentlinkedhashmap-")
        || name.startsWith(MANIFOLD));
  }

  private static List<String> dotAndSlashForms(List<String> packages) {
    List<String> forms = new ArrayList<>();
    for (String name : packages) {
      forms.add(name);
      forms.add(name.replace('.', '/'));
    }
    return forms;
  }

  private static List<Path> regularFiles(Path root) throws IOException {
    try (Stream<Path> files = Files.walk(root)) {
      return files.filter(Files::isRegularFile).sorted().toList();
    }
  }

  private static List<String> mentions(List<Path> files, List<String> needles, boolean ignoreCase) throws IOException {
    List<String> found = new ArrayList<>();
    for (Path file : files) {
      String content = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
      found.addAll(mentions(file, content, needles, ignoreCase));
    }
    return found;
  }

  private static List<String> mentions(Path file, String content, List<String> needles, boolean ignoreCase) {
    List<String> found = new ArrayList<>();
    String haystack = ignoreCase ? content.toLowerCase(Locale.ROOT) : content;
    for (String needle : needles) {
      if (haystack.contains(ignoreCase ? needle.toLowerCase(Locale.ROOT) : needle)) {
        found.add(file + " mentions " + needle);
      }
    }
    return found;
  }
}
