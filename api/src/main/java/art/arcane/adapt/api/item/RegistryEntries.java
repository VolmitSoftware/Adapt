package art.arcane.adapt.api.item;

import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** An operator's list of item or block ids and {@code #tags}, as {@link ToolRules} and {@link ArmorRules} read them. */
record RegistryEntries(Set<Id> ids, Set<Id> tags) {
  static final RegistryEntries NONE = new RegistryEntries(Set.of(), Set.of());

  boolean contains(RegistryKind kind, Id value, @Nullable RegistryLookup registries) {
    if (ids.contains(value)) {
      return true;
    }
    if (registries != null) {
      for (Id tag : tags) {
        if (registries.isTagged(kind, tag, value)) {
          return true;
        }
      }
    }
    return false;
  }

  /** One parsed entry: an id, or a tag when it was written with a leading {@code #}. */
  record Entry(Id id, boolean tag) {
  }

  /** Reads entries of one config file, reporting each bad one through {@code warnings} with the file and key. */
  record Reader(String source, RegistryLookup registries, Consumer<String> warnings) {
    RegistryEntries entries(String key, @Nullable List<String> values, RegistryKind kind) {
      if (values == null || values.isEmpty()) {
        return NONE;
      }
      Set<Id> ids = new LinkedHashSet<>();
      Set<Id> tags = new LinkedHashSet<>();
      for (String value : values) {
        Entry parsed = entry(key, value, kind);
        if (parsed != null) {
          (parsed.tag() ? tags : ids).add(parsed.id());
        }
      }
      return new RegistryEntries(Set.copyOf(ids), Set.copyOf(tags));
    }

    @Nullable Entry entry(String key, @Nullable String raw, RegistryKind kind) {
      String text = raw == null ? "" : raw.trim();
      boolean tag = text.startsWith("#");
      Id id = Id.tryParse(tag ? text.substring(1) : text);
      String noun = kind == RegistryKind.ITEM ? "item" : "block";
      if (id == null) {
        warnings.accept(source + " " + key + ": '" + raw + "' is not " + (kind == RegistryKind.ITEM ? "an " : "a ") + noun
            + " id or #tag; skipped");
        return null;
      }
      if (tag && registries.tagValues(kind, id).isEmpty()) {
        warnings.accept(source + " " + key + ": tag #" + id + " has no " + noun + "s on this server");
      } else if (!tag && !registries.exists(kind, id)) {
        warnings.accept(source + " " + key + ": " + id + " is not a registered " + noun + " on this server");
      }
      return new Entry(id, tag);
    }
  }
}
