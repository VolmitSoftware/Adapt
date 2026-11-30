package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/** What a log or sapling turns into or grows on, for code that shapes wood or replants it. */
public final class AxeWood {
  private static final Set<Id> SAPLING_SOIL = Set.of(
      Id.minecraft("grass_block"), Id.minecraft("dirt"), Id.minecraft("coarse_dirt"), Id.minecraft("podzol"),
      Id.minecraft("rooted_dirt"), Id.minecraft("mycelium"), Id.minecraft("moss_block"), Id.minecraft("pale_moss_block"),
      Id.minecraft("mud"), Id.minecraft("muddy_mangrove_roots"), Id.minecraft("farmland"));
  private static final Set<Id> CLAY_PLANTS = Set.of(
      Id.minecraft("mangrove_propagule"), Id.minecraft("azalea"), Id.minecraft("flowering_azalea"));
  private static final Id CLAY = Id.minecraft("clay");

  private AxeWood() {
  }

  /** The stripped form of a natural log or wood block; null when it has none or is stripped already. */
  public static @Nullable Id strippedOf(Id log) {
    String path = log.path();
    if (!log.isMinecraft() || path.startsWith("stripped_") || !(path.endsWith("_log") || path.endsWith("_wood"))) {
      return null;
    }
    return Id.minecraft("stripped_" + path);
  }

  /** The planks a log or wood block crafts into; null when it crafts into none. */
  public static @Nullable Id planksOf(Id log) {
    String path = log.path();
    if (!log.isMinecraft() || !(path.endsWith("_log") || path.endsWith("_wood"))) {
      return null;
    }
    String wood = path.startsWith("stripped_") ? path.substring("stripped_".length()) : path;
    return Id.minecraft(wood.substring(0, wood.lastIndexOf('_')) + "_planks");
  }

  /** Whether {@code sapling} may be planted on {@code soil}. */
  public static boolean growsOn(Id sapling, Id soil) {
    return SAPLING_SOIL.contains(soil) || (soil.equals(CLAY) && CLAY_PLANTS.contains(sapling));
  }
}
