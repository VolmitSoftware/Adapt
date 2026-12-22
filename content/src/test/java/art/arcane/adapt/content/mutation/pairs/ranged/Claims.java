package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.function.Predicate;

/** A claim for the Ranged pair tests that refuses block placement wherever {@code claimed} holds. */
final class Claims {
  private Claims() {
  }

  static Protector refusingPlace(Predicate<Loc> claimed) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_PLACE || !claimed.test(location);
      }
    };
  }
}
