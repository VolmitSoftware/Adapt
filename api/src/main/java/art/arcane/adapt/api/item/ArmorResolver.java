package art.arcane.adapt.api.item;

import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ArmorStats;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The rules behind {@link Armor}, over a port so they run without a server. */
final class ArmorResolver {
  static final List<EquipmentSlot> SLOTS = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final Map<EquipmentSlot, Set<Id>> SLOT_TAGS = Map.of(
      EquipmentSlot.HEAD, tags("minecraft:head_armor", "forge:armors/helmets"),
      EquipmentSlot.CHEST, tags("minecraft:chest_armor", "forge:armors/chestplates"),
      EquipmentSlot.LEGS, tags("minecraft:leg_armor", "forge:armors/leggings"),
      EquipmentSlot.FEET, tags("minecraft:foot_armor", "forge:armors/boots"));
  private static final Set<Id> HINT_TAGS = tags("c:armors/humanoid", "c:armors", "forge:armors",
      "minecraft:trimmable_armor");
  private static final Map<EquipmentSlot, Set<String>> VANILLA = Map.of(
      EquipmentSlot.HEAD, pieces("helmet", "turtle_helmet"),
      EquipmentSlot.CHEST, pieces("chestplate", null),
      EquipmentSlot.LEGS, pieces("leggings", null),
      EquipmentSlot.FEET, pieces("boots", null));

  /** What the resolver reads from the platform. */
  interface Port {
    RegistryLookup registries();

    ArmorRules rules();

    @Nullable EquipmentSlot armorSlot(ItemRef item);

    ArmorStats armorStats(ItemRef item, EquipmentSlot slot);
  }

  private final Port port;

  ArmorResolver(Port port) {
    this.port = port;
  }

  static Set<Id> slotTags(EquipmentSlot slot) {
    return SLOT_TAGS.getOrDefault(slot, Set.of());
  }

  static Set<Id> hintTags() {
    return HINT_TAGS;
  }

  static @Nullable EquipmentSlot vanillaSlot(@Nullable Id item) {
    if (item == null || !item.isMinecraft()) {
      return null;
    }
    for (EquipmentSlot slot : SLOTS) {
      if (VANILLA.get(slot).contains(item.path())) {
        return slot;
      }
    }
    return null;
  }

  ArmorMatch match(@Nullable ItemRef item) {
    if (!present(item)) {
      return ArmorMatch.NONE;
    }
    Id type = item.type();
    ArmorMatch operator = port.rules().operatorMatch(type);
    if (operator != ArmorMatch.NONE) {
      return operator;
    }
    if (taggedSlot(item) != null) {
      return ArmorMatch.TAG;
    }
    EquipmentSlot worn = equippedSlot(item);
    if (worn != null && port.armorStats(item, worn).grantsArmor()) {
      return ArmorMatch.EQUIPPABLE;
    }
    if (statSlot(item) != null) {
      return ArmorMatch.ATTRIBUTE;
    }
    return vanillaSlot(type) != null ? ArmorMatch.VANILLA : ArmorMatch.NONE;
  }

  @Nullable EquipmentSlot slotOf(@Nullable ItemRef item) {
    if (!match(item).matches()) {
      return null;
    }
    EquipmentSlot tagged = taggedSlot(item);
    if (tagged != null) {
      return tagged;
    }
    EquipmentSlot worn = equippedSlot(item);
    if (worn != null) {
      return worn;
    }
    EquipmentSlot stats = statSlot(item);
    return stats != null ? stats : vanillaSlot(item.type());
  }

  boolean isWorn(@Nullable ItemRef item, EquipmentSlot slot) {
    if (!present(item) || !slot.isArmor()) {
      return false;
    }
    ArmorMatch operator = port.rules().operatorMatch(item.type());
    if (operator == ArmorMatch.EXCLUDED) {
      return false;
    }
    return operator == ArmorMatch.OPERATOR || port.armorStats(item, slot).grantsArmor() || match(item).matches();
  }

  double points(@Nullable ItemRef item, EquipmentSlot slot) {
    if (!present(item) || !slot.isArmor() || port.rules().operatorMatch(item.type()) == ArmorMatch.EXCLUDED) {
      return 0D;
    }
    return port.armorStats(item, slot).armor();
  }

  double points(@Nullable LivingRef entity) {
    if (entity == null) {
      return 0D;
    }
    double total = 0D;
    for (EquipmentSlot slot : SLOTS) {
      total += points(entity.equipment(slot), slot);
    }
    return total;
  }

  boolean isArmored(@Nullable LivingRef entity) {
    if (entity == null) {
      return false;
    }
    for (EquipmentSlot slot : SLOTS) {
      if (isWorn(entity.equipment(slot), slot)) {
        return true;
      }
    }
    return false;
  }

  /** The slot of a slot tag naming the item, or its worn slot when a slotless armor tag names it. */
  private @Nullable EquipmentSlot taggedSlot(ItemRef item) {
    RegistryLookup registries = port.registries();
    if (registries == null) {
      return null;
    }
    Id type = item.type();
    for (EquipmentSlot slot : SLOTS) {
      for (Id tag : SLOT_TAGS.get(slot)) {
        if (registries.isTagged(RegistryKind.ITEM, tag, type)) {
          return slot;
        }
      }
    }
    for (Id tag : HINT_TAGS) {
      if (registries.isTagged(RegistryKind.ITEM, tag, type)) {
        return equippedSlot(item);
      }
    }
    return null;
  }

  private @Nullable EquipmentSlot equippedSlot(ItemRef item) {
    EquipmentSlot slot = port.armorSlot(item);
    return slot != null && slot.isArmor() ? slot : null;
  }

  private @Nullable EquipmentSlot statSlot(ItemRef item) {
    for (EquipmentSlot slot : SLOTS) {
      if (port.armorStats(item, slot).grantsArmor()) {
        return slot;
      }
    }
    return null;
  }

  private static boolean present(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && !item.type().isAir();
  }

  private static Set<Id> tags(String... values) {
    Set<Id> out = new LinkedHashSet<>();
    for (String value : values) {
      out.add(Id.parse(value));
    }
    return Collections.unmodifiableSet(out);
  }

  private static Set<String> pieces(String piece, @Nullable String extra) {
    Set<String> out = new LinkedHashSet<>();
    for (String material : List.of("leather", "copper", "chainmail", "iron", "golden", "diamond", "netherite")) {
      out.add(material + "_" + piece);
    }
    if (extra != null) {
      out.add(extra);
    }
    return Collections.unmodifiableSet(out);
  }
}
