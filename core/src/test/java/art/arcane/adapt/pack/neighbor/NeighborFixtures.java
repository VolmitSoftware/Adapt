package art.arcane.adapt.pack.neighbor;

import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.engine.item.look.ItemLookFiles;
import art.arcane.adapt.engine.item.look.VanillaItems;
import art.arcane.adapt.pack.link.PackArtifact;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** An Adapt pack holding the real generated item files, and neighbour packs written to disk. */
final class NeighborFixtures {
  static final String META = "{\"pack\":{\"description\":\"test\",\"min_format\":84,\"max_format\":97},\"overlays\":{\"entries\":[]}}";
  /** A neighbour's paper definition: its own model for custom model data 7, vanilla paper otherwise. */
  static final String THEIR_PAPER = "{\"model\":{\"type\":\"minecraft:range_dispatch\",\"property\":\"minecraft:custom_model_data\","
      + "\"entries\":[{\"threshold\":7,\"model\":{\"type\":\"minecraft:model\",\"model\":\"theirs:item/ruby\"}}],"
      + "\"fallback\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/paper\"}}}";

  /** The Adapt pack's text shader, cut to what a bridge reads. */
  static final String ADAPT_SHADER = """
      #version 330
      in vec3 Position;
      // Adapt: the HUD corner.
      vec3 adaptHudCorner(vec3 position) {
          if (ProjMat[3][3] != 1.0 || position.x < 12288.0) {
              return position;
          }
          return vec3(4.0, position.y, position.z);
      }

      void main() {
          gl_Position = ProjMat * ModelViewMat * vec4(adaptHudCorner(Position), 1.0);
      }
      """;
  /** A neighbour's text shader that moves text its own way. */
  static final String THEIR_SHADER = """
      #version 330
      in vec3 Position;
      in vec2 UV0;
      out vec2 texCoord0;
      vec3 theirWobble(vec3 pos) { return pos; } // } not a close

      void main() {
          vec3 pos = Position;
          if (pos.x > 0.0) { /* } */
              pos = theirWobble(pos);
          }
          gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
          texCoord0 = UV0;
      }
      """;

  private NeighborFixtures() {
  }

  /** The built-in looks drawn on {@code material}. */
  static List<ItemLook> looks(String material) {
    return ItemLooks.LOOKS.stream().filter((ItemLook look) -> look.material().path().equals(material)).toList();
  }

  /** An Adapt pack with the generated item files of every built-in look. */
  static PackArtifact adaptPack() {
    Map<String, byte[]> files = new LinkedHashMap<>();
    files.put("pack.mcmeta", META.getBytes(StandardCharsets.UTF_8));
    files.put("assets/minecraft/shaders/core/rendertype_text.vsh", ADAPT_SHADER.getBytes(StandardCharsets.UTF_8));
    files.putAll(ItemLookFiles.files(ItemLookFiles.Family.MODERN, ItemLooks.LOOKS, VanillaItems.builtin()));
    return PackArtifact.of(zip(files), 84, 97);
  }

  /** Writes a pack zip with {@code files} and a {@code pack.mcmeta} to {@code target}. */
  static Path write(Path target, Map<String, String> files) {
    Map<String, byte[]> all = new LinkedHashMap<>();
    all.put("pack.mcmeta", META.getBytes(StandardCharsets.UTF_8));
    for (Map.Entry<String, String> file : files.entrySet()) {
      all.put(file.getKey(), file.getValue().getBytes(StandardCharsets.UTF_8));
    }
    try {
      Files.createDirectories(target.getParent());
      try (OutputStream out = Files.newOutputStream(target)) {
        out.write(zip(all));
      }
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
    return target;
  }

  private static byte[] zip(Map<String, byte[]> files) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
      for (Map.Entry<String, byte[]> file : files.entrySet()) {
        zip.putNextEntry(new ZipEntry(file.getKey()));
        zip.write(file.getValue());
        zip.closeEntry();
      }
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
    return bytes.toByteArray();
  }
}
