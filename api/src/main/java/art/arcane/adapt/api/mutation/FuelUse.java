package art.arcane.adapt.api.mutation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * One payment of a skill's Fuel for an upgrade's overcharge.
 *
 * @param player the player who pays
 * @param payer  the upgrade the cost is charged through, so ability cost providers see it
 */
@ApiStatus.Experimental
public record FuelUse(PlayerRef player, Adaptation<?> payer) {
  public FuelUse {
    Objects.requireNonNull(player, "player");
    Objects.requireNonNull(payer, "payer");
  }
}
