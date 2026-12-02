package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.platform.value.Id;

/** Book owners of built-in bindings, by id so declaring a binding never loads the ability class. */
final class BindingOwners {
  private BindingOwners() {
  }

  /** The built-in pair ability {@code lead} leading {@code partner} holds in {@code slot}. */
  static Id pair(String lead, String partner, AbilitySlot slot) {
    return Signature.id(new MutationSlot(new SkillPair(Id.adapt(lead), Id.adapt(partner)), slot));
  }
}
