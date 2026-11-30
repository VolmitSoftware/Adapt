package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The cut shapes of a block family as the stonecutter makes them: stairs, slabs and walls of one base block. */
final class Shapes {
  private static final List<String> STONE_WORDS = List.of("stone", "brick", "deepslate", "blackstone", "tuff",
      "andesite", "diorite", "granite", "sandstone", "quartz", "prismarine", "purpur", "mud", "basalt");

  private Shapes() {
  }

  /** A cut shape and how many base blocks it is worth. */
  enum Shape {
    STAIRS("_stairs", 1D),
    SLAB("_slab", 0.5D),
    WALL("_wall", 1D);

    final String suffix;
    final double worth;

    Shape(String suffix, double worth) {
      this.suffix = suffix;
      this.worth = worth;
    }
  }

  /** One shaped block: its family stem, its shape and the base block of the family. */
  record Cut(String stem, Shape shape, Id base) {
    Id id() {
      return Id.minecraft(stem + shape.suffix);
    }
  }

  /** The cut {@code type} is, or null for a block that is no stair, slab or wall with a known base. */
  static @Nullable Cut of(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    String path = type.path();
    for (Shape shape : Shape.values()) {
      if (path.endsWith(shape.suffix)) {
        String stem = path.substring(0, path.length() - shape.suffix.length());
        Id base = base(stem);
        return base == null ? null : new Cut(stem, shape, base);
      }
    }
    return null;
  }

  /** The other shapes of the same family that exist as blocks. */
  static List<Cut> others(Cut cut) {
    List<Cut> found = new ArrayList<>();
    for (Shape shape : Shape.values()) {
      Cut other = new Cut(cut.stem(), shape, cut.base());
      if (shape != cut.shape() && AdaptApi.platform().host().items().isBlock(other.id())) {
        found.add(other);
      }
    }
    return found;
  }

  static boolean stone(Cut cut) {
    for (String word : STONE_WORDS) {
      if (cut.stem().contains(word)) {
        return true;
      }
    }
    return false;
  }

  static boolean wood(Cut cut) {
    return AdaptApi.platform().host().items().isBlock(Id.minecraft(cut.stem() + "_planks"));
  }

  private static @Nullable Id base(String stem) {
    for (String candidate : List.of(stem + "_planks", stem + "s", stem, stem + "_block")) {
      Id id = Id.minecraft(candidate);
      if (AdaptApi.platform().host().items().isBlock(id)) {
        return id;
      }
    }
    return null;
  }
}
