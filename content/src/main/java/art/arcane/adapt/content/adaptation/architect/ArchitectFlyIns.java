package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;

/** Item sprites flying back to a builder's hand. They only draw; callers still move the real items. */
public final class ArchitectFlyIns {
  private ArchitectFlyIns() {
  }

  /** Whether sprites fly here, so a caller may hand the item over instead of dropping it. */
  public static boolean available() {
    return FlyInPort.current().available();
  }

  /** Flies {@code item} from {@code from} to the player; false where nothing flies. */
  public static boolean toPlayer(ItemRef item, Loc from, PlayerRef player) {
    FlyInPort port = FlyInPort.current();
    return port.available() && item != null && !item.isEmpty() && port.fly(item, from, player, FlyInSpec.SINGLE);
  }
}
