package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.content.adaptation.ranged.RangedWebs;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * On a mutated Ranged line the only arrow lift is Hunter's Web, whose cobweb cage holds the creature in place. The
 * abilities that need the creature to rise and fall tear that cage away so its levitation carries it up.
 */
final class WebLift {
  /** Ticks after the hit by which Hunter's Web has spun its cage. */
  static final long CAGE_SPUN_TICKS = 2L;
  private static final Id AIR = Id.minecraft("air");

  private WebLift() {
  }

  /** Removes the Hunter's Web cobwebs caging {@code target}, and lets go of any web cage holding it. */
  static void free(LivingRef target) {
    HoldPort.current().holding(target).ifPresent(Hold::drop);
    HuntersWeb web = PairAbility.owned(HuntersWeb.ID, HuntersWeb.class);
    if (web == null) {
      return;
    }
    Loc feet = target.location();
    for (RangedWebs.WebPlacement placement : RangedWebs.placementCandidates(feet.world(), feet.blockX(),
        feet.blockY() + 1, feet.blockZ())) {
      BlockRef block = feet.world().blockAt(placement.location());
      if (web.webs.isActiveWeb(block)) {
        block.setType(AIR, false);
      }
    }
  }
}
