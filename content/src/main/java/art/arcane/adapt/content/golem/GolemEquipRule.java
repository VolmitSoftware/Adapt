package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Admits an item into an equipment slot of a golem whose body does not carry equipment on its own. */
@FunctionalInterface
public interface GolemEquipRule {
  Map<Id, GolemEquipRule> RULES = new ConcurrentHashMap<>();

  boolean admits(GolemHandle golem, GolemEquipmentSlot slot, ItemRef item);

  /** Adds or replaces the rule {@code source} contributes. */
  static void contribute(Id source, GolemEquipRule rule) {
    RULES.put(Objects.requireNonNull(source), Objects.requireNonNull(rule));
  }

  static void remove(Id source) {
    RULES.remove(source);
  }

  /** Bone bodies take whatever fits the slot; any other body needs a contributed rule to admit the item. */
  static boolean allows(GolemHandle golem, GolemEquipmentSlot slot, ItemRef item) {
    if (!slot.accepts(item)) {
      return false;
    }
    if (golem.body() == GolemBody.BONE) {
      return true;
    }
    for (GolemEquipRule rule : RULES.values()) {
      if (rule.admits(golem, slot, item)) {
        return true;
      }
    }
    return false;
  }
}
