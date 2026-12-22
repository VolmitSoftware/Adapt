package art.arcane.adapt.content.adaptation.tragoul;

/** What a skeletal servant fights as; each slot of the owner's loadout names one. */
public enum ServantRole {
  GUARD, BOWMAN, BERSERKER;

  /** The role after this one, wrapping around. */
  ServantRole next() {
    ServantRole[] roles = values();
    return roles[(ordinal() + 1) % roles.length];
  }

  /** True for the roles that fight with a melee weapon. */
  boolean melee() {
    return this != BOWMAN;
  }
}
