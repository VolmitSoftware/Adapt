package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * A sneak speed boost: the sneaking speed attribute, or on versions without it movement speed, which scales sneaking
 * the same way. Callers apply it only while the player sneaks and remove it on unsneak, quit, death and world change.
 */
public final class SneakSpeed {
  private SneakSpeed() {
  }

  /** The attribute the boost goes on for {@code player}. */
  public static Id attribute(PlayerRef player) {
    return player.hasAttribute(Attributes.SNEAKING_SPEED) ? Attributes.SNEAKING_SPEED : Attributes.MOVEMENT_SPEED;
  }

  /** Puts the boost on, multiplying sneak speed by {@code 1 + scalar}. */
  public static void apply(PlayerRef player, String adaptationName, String slot, double scalar) {
    AdaptAttributeService.get().apply(player, adaptationName, slot, attribute(player), scalar,
        AttributeOperation.ADD_MULTIPLIED_TOTAL);
  }

  public static void remove(PlayerRef player, String adaptationName, String slot) {
    AdaptAttributeService.get().remove(player, adaptationName, slot, attribute(player));
  }
}
