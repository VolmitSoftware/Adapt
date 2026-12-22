package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The launchers and projectiles a ranged ability works with, as its config lists them: item or entity ids and
 * {@code #tags}, modded ones included. A launcher entry names the held item; a projectile entry names the projectile's
 * entity type or the item it carries, so {@code minecraft:tipped_arrow} or {@code #minecraft:arrows} match a tipped
 * arrow in flight. A riptide trident is never a launcher: it throws its holder, not a projectile.
 */
public final class ShotFilter {
  public static final List<String> BOW = List.of("minecraft:bow");
  public static final List<String> BOWS = List.of("minecraft:bow", "minecraft:crossbow");
  public static final List<String> BOWS_AND_TRIDENTS = List.of("minecraft:bow", "minecraft:crossbow",
      "minecraft:trident");
  public static final List<String> ARROWS = List.of("minecraft:arrow", "minecraft:spectral_arrow", "#minecraft:arrows");
  public static final List<String> ARROWS_AND_TRIDENTS = List.of("minecraft:arrow", "minecraft:spectral_arrow",
      "#minecraft:arrows", "minecraft:trident");
  public static final List<String> ANY = List.of("*");

  public static final String LAUNCHERS_DOC = "Item ids or #tags of the bows, crossbows and other launchers it works with, modded ones included; * for any.";
  public static final String LAUNCHERS_IMPACT = "Only shots from a listed launcher trigger it; a riptide trident never does.";
  public static final String PROJECTILES_DOC = "Entity or item ids or #tags of the projectiles it works with, such as minecraft:trident or #minecraft:arrows; * for any.";
  public static final String PROJECTILES_IMPACT = "Only listed projectiles are changed; tipped and spectral arrows keep their effects.";

  private static final Id TRIDENT = Id.minecraft("trident");
  private static final Id RIPTIDE = Id.minecraft("riptide");
  private static final Map<List<String>, Entries> PARSED = new ConcurrentHashMap<>();

  private ShotFilter() {
  }

  /** Whether {@code item} is a listed launcher; never a riptide trident, and an empty hand only under {@code *}. */
  public static boolean launcher(@Nullable List<String> launchers, @Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return entries(launchers).any();
    }
    return !riptide(item) && launcher(launchers, item.type());
  }

  /** Whether the item kind {@code type} is a listed launcher. */
  public static boolean launcher(@Nullable List<String> launchers, @Nullable Id type) {
    return type != null && entries(launchers).matches(RegistryKind.ITEM, type);
  }

  /** Whether the projectile is listed, by its entity type or by the item it carries. */
  public static boolean projectile(@Nullable List<String> projectiles, @Nullable ProjectileRef projectile) {
    if (projectile == null) {
      return false;
    }
    Entries entries = entries(projectiles);
    if (entries.matches(RegistryKind.ENTITY_TYPE, projectile.type())) {
      return true;
    }
    ItemRef carried = projectile.item();
    return carried != null && !carried.isEmpty() && entries.matches(RegistryKind.ITEM, carried.type());
  }

  /**
   * Whether {@code e} is shard damage: an ability's own strike, such as splinters or a burst, dealt through
   * {@link AbilityDamage}. Ranged on-hit hooks skip it so one shot cannot chain through its own fragments.
   */
  public static boolean isShard(EntityDamageEvent e) {
    return AbilityDamage.dealing();
  }

  /** A trident enchanted with Riptide, which launches its holder instead of a projectile. */
  public static boolean riptide(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && TRIDENT.equals(item.type()) && item.enchantmentLevel(RIPTIDE) > 0;
  }

  private static Entries entries(@Nullable List<String> values) {
    if (values == null || values.isEmpty()) {
      return Entries.NONE;
    }
    return PARSED.computeIfAbsent(List.copyOf(values), ShotFilter::parse);
  }

  private static Entries parse(List<String> values) {
    Set<Id> ids = new LinkedHashSet<>();
    Set<Id> tags = new LinkedHashSet<>();
    boolean any = false;
    for (String raw : values) {
      String text = raw == null ? "" : raw.trim();
      if (text.equals("*")) {
        any = true;
        continue;
      }
      boolean tag = text.startsWith("#");
      Id id = Id.tryParse(tag ? text.substring(1) : text);
      if (id == null) {
        AdaptApi.log().warn("Ranged shot list entry '" + raw + "' is not an id or #tag; skipped.");
        continue;
      }
      (tag ? tags : ids).add(id);
    }
    return new Entries(Set.copyOf(ids), Set.copyOf(tags), any);
  }

  private record Entries(Set<Id> ids, Set<Id> tags, boolean any) {
    static final Entries NONE = new Entries(Set.of(), Set.of(), false);

    boolean matches(RegistryKind kind, Id value) {
      if (any || ids.contains(value)) {
        return true;
      }
      if (tags.isEmpty()) {
        return false;
      }
      RegistryLookup registries = AdaptApi.platform().host().registries();
      for (Id tag : tags) {
        if (registries != null && registries.isTagged(kind, tag, value)) {
          return true;
        }
      }
      return false;
    }
  }
}
