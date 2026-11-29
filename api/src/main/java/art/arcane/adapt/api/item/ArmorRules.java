package art.arcane.adapt.api.item;

import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * The operator's extra and excluded armor items for {@link Armor}. Entries are item ids such as
 * {@code mekanism:mekasuit_helmet}, or item tags written with a leading {@code #} such as {@code #forge:armors/hazmat}; a bare
 * path means {@code minecraft}.
 */
@ApiStatus.Experimental
public final class ArmorRules {
  /** No operator entries. */
  public static final ArmorRules AUTOMATIC = new ArmorRules(RegistryEntries.NONE, RegistryEntries.NONE, null);

  private final RegistryEntries extra;
  private final RegistryEntries excluded;
  private final @Nullable RegistryLookup registries;

  private ArmorRules(RegistryEntries extra, RegistryEntries excluded, @Nullable RegistryLookup registries) {
    this.extra = extra;
    this.excluded = excluded;
    this.registries = registries;
  }

  /**
   * Reads the operator's lists. {@code source} names the config section, such as {@code adapt.toml armor}. An entry
   * that is not an id or tag is skipped, and one that names no registered item, or a tag with no members, is kept;
   * each is reported once through {@code warnings}. Nothing is thrown.
   */
  public static ArmorRules parse(String source, @Nullable List<String> extraArmor, @Nullable List<String> excludedArmor,
      RegistryLookup registries, Consumer<String> warnings) {
    RegistryEntries.Reader reader = new RegistryEntries.Reader(source, registries, warnings);
    return new ArmorRules(reader.entries("extraArmor", extraArmor, RegistryKind.ITEM),
        reader.entries("excludedArmor", excludedArmor, RegistryKind.ITEM), registries);
  }

  /** {@link ArmorMatch#EXCLUDED}, {@link ArmorMatch#OPERATOR} or {@link ArmorMatch#NONE}; excluded beats extra. */
  public ArmorMatch operatorMatch(Id item) {
    if (excluded.contains(RegistryKind.ITEM, item, registries)) {
      return ArmorMatch.EXCLUDED;
    }
    return extra.contains(RegistryKind.ITEM, item, registries) ? ArmorMatch.OPERATOR : ArmorMatch.NONE;
  }
}
