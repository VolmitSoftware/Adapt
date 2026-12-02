package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/**
 * The real offers of the enchanting table a player has open, so the offer the screen shows is the offer the button
 * grants. Where {@link #available()} is false the calls report empty and false.
 */
@ApiStatus.Experimental
public interface EnchantOffersPort {
  EnchantOffersPort NONE = new EnchantOffersPort() {
  };

  static EnchantOffersPort current() {
    return Engine.port(EnchantOffersPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** The offers of the open table; empty when the player has none open. */
  default List<EnchantOffer> offers(PlayerRef player) {
    return List.of();
  }

  /** Writes costs and clues into the open table. False when the player has none open. */
  default boolean setOffers(PlayerRef player, List<EnchantOffer> offers) {
    return false;
  }

  /** Reseeds the player's enchanting and recomputes the open table's offers. False when the player has none open. */
  default boolean reroll(PlayerRef player) {
    return false;
  }
}
