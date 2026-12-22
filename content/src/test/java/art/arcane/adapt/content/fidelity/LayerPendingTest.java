package art.arcane.adapt.content.fidelity;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.TamingDeclarations;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Every layer declared with no look is listed in {@code fx/layer-pending.tsv} with the lane that owns it: {@code row}
 * when a spec row replaces or removes it, {@code pending} when no row covers it and the lane must give it a look. A lane
 * that gives a layer a look deletes its line, so the list only shrinks.
 */
class LayerPendingTest {
    private static final Pattern NONE = Pattern.compile(
            "LayerLook\\.declare\\(\\s*((?:[^()]|\\([^()]*\\))+?)\\s*,\\s*LayerLook\\.NONE\\s*\\)");
    private static final Pattern NAME = Pattern.compile("\"([a-z0-9_/]+)\"");
    private static final Set<String> KINDS = Set.of("row", "pending");

    @Test
    void everyLayerWithoutALookIsOwnedByALane() throws IOException {
        Set<String> declared = new TreeSet<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("../core/src/main/java"))) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter((Path path) -> path.toString().endsWith(".java")).toList()) {
                    String flat = Files.readString(file).replaceAll("\\s+", " ");
                    Matcher none = NONE.matcher(flat);
                    while (none.find()) {
                        Matcher name = NAME.matcher(none.group(1));
                        assertTrue(name.find(), "no layer name in " + file + ": " + none.group(1));
                        declared.add(file.getFileName() + "\t" + name.group(1));
                    }
                }
            }
        }
        Set<String> listed = new TreeSet<>();
        for (String line : pendingLines()) {
            String[] fields = line.split("\t");
            assertEquals(4, fields.length, "malformed line: " + line);
            assertTrue(KINDS.contains(fields[2]), "kind must be row or pending: " + line);
            assertTrue(!fields[3].isBlank(), "no owning lane: " + line);
            listed.add(fields[0] + "\t" + fields[1]);
        }
        Set<String> unowned = new TreeSet<>(declared);
        unowned.removeAll(listed);
        Set<String> stale = new TreeSet<>(listed);
        stale.removeAll(declared);
        assertEquals(Set.of(), unowned, "layers declared with LayerLook.NONE and no line in fx/layer-pending.tsv");
        assertEquals(Set.of(), stale, "fx/layer-pending.tsv lines whose layer now has a look; delete them");
    }

    @Test
    void theSunderFamilySharesTheArmourCrack() {
        assertSame(LayerLook.ARMOR_CRACK, LayerLook.of(RangedFidelity.LAYER_SUNDER));
        assertSame(LayerLook.ARMOR_CRACK, LayerLook.of(RiftFidelity.SUNDER_LAYER));
        assertSame(LayerLook.ARMOR_CRACK, LayerLook.of(SeaborneDeclarations.Layers.SUNDER_CRACK));
        assertSame(LayerLook.ARMOR_CRACK, LayerLook.of(BlockingDeclarations.LAYER_ARMOR_CRACK));
        assertSame(LayerLook.ARMOR_CRACK, LayerLook.of(TamingDeclarations.LAYER_DENT));
    }

    private static List<String> pendingLines() throws IOException {
        try (InputStream in = LayerPendingTest.class.getResourceAsStream("/fx/layer-pending.tsv")) {
            assertNotNull(in, "fx/layer-pending.tsv is missing");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .filter((String line) -> !line.isBlank() && !line.startsWith("#"))
                    .toList();
        }
    }
}
