package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** A claim plugin that keeps the player out of every spot past {@code x}: no interaction there. */
final class NoEntry implements Protector {
  private final double x;

  private NoEntry(double x) {
    this.x = x;
  }

  /** Runs {@code action} with spots past {@code x} closed to the player. */
  static <T> T past(double x, Supplier<T> action) {
    NoEntry claims = new NoEntry(x);
    AdaptApi.protection().register(claims);
    try {
      return action.get();
    } finally {
      AdaptApi.protection().unregister(claims);
    }
  }

  @Override
  public String name() {
    return "claims";
  }

  @Override
  public boolean enabledByDefault() {
    return true;
  }

  @Override
  public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                        @Nullable Id adaptation) {
    return check != ProtectionCheck.INTERACT || location == null || location.x() <= x;
  }
}
