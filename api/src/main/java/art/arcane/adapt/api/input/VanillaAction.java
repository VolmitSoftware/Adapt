package art.arcane.adapt.api.input;

import org.jetbrains.annotations.ApiStatus;

/** A vanilla key action a binding can follow: it takes whatever key that action has, also after a rebind. */
@ApiStatus.Experimental
public enum VanillaAction {
  JUMP, SNEAK, SPRINT, ATTACK, USE, SWAP_HANDS, DROP, PICK
}
