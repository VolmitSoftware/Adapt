package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInRig;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** An item flight on every tier: mod clients draw the sprite, everyone else sees the real item on a display rig. */
public final class HerbalismFlights {
  /** Height of a composter's mouth above its block centre. */
  public static final double COMPOST_MOUTH = 0.45D;

  private HerbalismFlights() {
  }

  public static void fly(ContentComponent owner, @Nullable PlayerRef cause, ItemRef item, Loc from, Loc to,
                         FlyInSpec spec) {
    boolean flown = FlyInPort.current().fly(item, from, to, spec);
    FlyInRig.fly(owner, item, from, to, spec, cause, audience(flown));
  }

  public static void fly(ContentComponent owner, @Nullable PlayerRef cause, ItemRef item, Loc from, EntityRef to,
                         FlyInSpec spec) {
    boolean flown = FlyInPort.current().fly(item, from, to, spec);
    FlyInRig.fly(owner, item, from, to, spec, cause, audience(flown));
  }

  private static Predicate<PlayerRef> audience(boolean flown) {
    return flown ? DisplayRig::fallbackViewer : (PlayerRef viewer) -> true;
  }
}
