package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** A claim plugin that keeps the player out of every spot past {@code z}: no interaction there. */
public final class ClosedLanding implements Protector {
  private final double z;

  private ClosedLanding(double z) {
    this.z = z;
  }

  /** Runs {@code action} with spots past {@code z} closed to the player. */
  public static <T> T past(double z, Supplier<T> action) {
    ClosedLanding claims = new ClosedLanding(z);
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
    return check != ProtectionCheck.INTERACT || location == null || location.z() <= z;
  }
}
