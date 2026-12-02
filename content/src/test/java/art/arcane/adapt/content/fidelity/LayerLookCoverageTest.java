package art.arcane.adapt.content.fidelity;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every layer id content sends must have a declared look, or modded clients draw nothing for it. Scans content for
 * layer ids handed to {@code LayerSpec.of} and to the skills' layer helpers, then checks each constant or name is
 * declared through {@code LayerLook.declare}. Ids held in local variables are covered by the constants they come from.
 */
class LayerLookCoverageTest {
    private static final Pattern DECLARED_CONSTANT = Pattern.compile("\\b([A-Z][A-Z0-9_]*)\\s*=\\s*LayerLook\\.declare\\(");
    private static final Pattern STRING = Pattern.compile("\"([a-z0-9_/]+)\"");
    private static final Pattern SPEC = Pattern.compile("LayerSpec\\.of\\(\\s*([A-Za-z_][\\w.]*)\\s*(?:\\(\\s*\"([a-z0-9_/]+)\"\\s*\\))?\\s*\\)");
    private static final Pattern HELPER = Pattern.compile(
            "\\b(?:layer|privateLayer|carried|showLayer)\\(\\s*[^,()]+(?:\\([^()]*\\))?,\\s*([A-Za-z_][\\w.]*|\"[a-z0-9_/]+\")\\s*,");

    @Test
    void everySentLayerHasADeclaredLook() throws IOException {
        Path content = Path.of("src/main/java");
        List<String> declaring = new ArrayList<>();
        declaring.addAll(sources(content));
        declaring.addAll(sources(Path.of("../core/src/main/java")));
        Set<String> constants = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (String source : declaring) {
            Matcher constant = DECLARED_CONSTANT.matcher(source);
            while (constant.find()) {
                constants.add(constant.group(1));
            }
            for (String line : source.split("\n")) {
                if (line.contains("LayerLook.declare(")) {
                    Matcher name = STRING.matcher(line);
                    while (name.find()) {
                        names.add(name.group(1));
                    }
                }
            }
        }
        Set<String> missing = new TreeSet<>();
        int checked = 0;
        for (String source : sources(content)) {
            String flat = source.replaceAll("\\s+", " ");
            Matcher spec = SPEC.matcher(flat);
            while (spec.find()) {
                checked += check(spec.group(2) != null ? "\"" + spec.group(2) + "\"" : spec.group(1), constants, names,
                        missing);
            }
            Matcher helper = HELPER.matcher(flat);
            while (helper.find()) {
                checked += check(helper.group(1), constants, names, missing);
            }
        }
        assertTrue(checked > 150, "found only " + checked + " layer call sites; the scan is broken");
        assertEquals(Set.of(), missing, "layers sent without a declared LayerLook");
    }

    private static int check(String argument, Set<String> constants, Set<String> names, Set<String> missing) {
        if (argument.startsWith("\"")) {
            String name = argument.substring(1, argument.length() - 1);
            if (!names.contains(name)) {
                missing.add(argument);
            }
            return 1;
        }
        String last = argument.substring(argument.lastIndexOf('.') + 1);
        if (last.isEmpty() || !Character.isUpperCase(last.charAt(0)) || !last.equals(last.toUpperCase())) {
            return 0;
        }
        if (!constants.contains(last)) {
            missing.add(argument);
        }
        return 1;
    }

    private static List<String> sources(Path root) throws IOException {
        List<String> sources = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter((Path path) -> path.toString().endsWith(".java")).toList()) {
                sources.add(Files.readString(file));
            }
        }
        return sources;
    }
}
