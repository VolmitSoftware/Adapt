package art.arcane.adapt.api.world;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;

/**
 * Per-player prices in a merchant's offers, shown on the trade screen as a struck-through old price. Where
 * {@link #available()} is false no hook runs and content keeps its effects.
 */
@ApiStatus.Experimental
public interface MerchantPort {
  MerchantPort NONE = new MerchantPort() {
  };

  static MerchantPort current() {
    return Engine.port(MerchantPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Runs after vanilla sets special prices each time a player opens trading. */
  default Subscription onPrices(PriceHook hook) {
    return Subscription.NONE;
  }

  @FunctionalInterface
  interface PriceHook {
    /** The new special price change of one offer; negative is cheaper. Return {@code specialPrice} to leave it. */
    int specialPrice(PlayerRef trader, EntityRef merchant, ItemRef result, int baseCost, int specialPrice);
  }
}
