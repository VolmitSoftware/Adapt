package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * One multiplied-base attribute modifier kept on pets. The tier passed to {@link #update} decides when the modifier is
 * rewritten; a pet already holding the same tier is left alone. Health cut off when a max health boost is removed is
 * kept on the pet and given back when the boost returns.
 */
public final class TameAttributeBoost {
  private final LegacyModifierKey key;
  private final Id attribute;
  private final DataKey<Double> clippedHealth;
  private final Consumer<LivingRef> onApplied;
  private final Map<UUID, Integer> appliedTiers = new ConcurrentHashMap<>();

  /** {@code onApplied} runs on the pet's thread each time the modifier is written. */
  public TameAttributeBoost(Id modifierId, Id attribute, Consumer<LivingRef> onApplied) {
    this.key = LegacyModifierKey.of(modifierId);
    this.attribute = attribute;
    this.clippedHealth = DataKey.adapt(modifierId.path() + "-clipped-health", DataCodecs.DOUBLE);
    this.onApplied = onApplied;
  }

  /** Writes {@code amount} for {@code tier}, or removes the modifier when {@code tier} is 0 or less. */
  public void update(LivingRef pet, int tier, double amount) {
    UUID petId = pet.uuid();
    if (!pet.hasAttribute(attribute)) {
      appliedTiers.remove(petId);
      return;
    }

    Integer appliedTier = appliedTiers.get(petId);
    if (tier <= 0) {
      if (appliedTier != null || hasModifier(pet)) {
        removeModifier(pet);
      }
      appliedTiers.remove(petId);
      return;
    }

    if (appliedTier != null && appliedTier == tier && hasModifier(pet)) {
      return;
    }

    key.setTransient(pet, attribute, amount, AttributeOperation.ADD_MULTIPLIED_BASE);
    restoreClippedHealth(pet);
    appliedTiers.put(petId, tier);
    onApplied.accept(pet);
  }

  public void remove(LivingRef pet) {
    if (!pet.isValid() || pet.isDead()) {
      appliedTiers.remove(pet.uuid());
      return;
    }

    if (pet.hasAttribute(attribute) && hasModifier(pet)) {
      removeModifier(pet);
    }
    appliedTiers.remove(pet.uuid());
  }

  public void forget(UUID petId) {
    appliedTiers.remove(petId);
  }

  public boolean isApplied(UUID petId) {
    return appliedTiers.containsKey(petId);
  }

  public boolean isEmpty() {
    return appliedTiers.isEmpty();
  }

  public void clear() {
    appliedTiers.clear();
  }

  private boolean hasModifier(LivingRef pet) {
    return key.present(pet, attribute);
  }

  private void removeModifier(LivingRef pet) {
    double healthBefore = pet.health();
    key.remove(pet, attribute);
    if (pet.isDead() || !Attributes.MAX_HEALTH.equals(attribute)) {
      return;
    }
    // Health is read before the removal because the platform may already clamp it to the lowered maximum.
    double maximum = Math.max(0D, pet.attributeValue(Attributes.MAX_HEALTH));
    if (healthBefore > maximum) {
      Double clipped = pet.data().get(clippedHealth);
      pet.data().set(clippedHealth, (clipped == null ? 0D : clipped) + healthBefore - maximum);
    }
    if (pet.health() > maximum) {
      pet.setHealth(maximum);
    }
  }

  private void restoreClippedHealth(LivingRef pet) {
    if (!Attributes.MAX_HEALTH.equals(attribute) || pet.isDead()) {
      return;
    }
    Double clipped = pet.data().get(clippedHealth);
    if (clipped == null) {
      return;
    }
    pet.data().remove(clippedHealth);
    pet.setHealth(Math.min(pet.attributeValue(Attributes.MAX_HEALTH), pet.health() + Math.max(0D, clipped)));
  }
}
