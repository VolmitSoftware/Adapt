package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.platform.entity.PlayerRef;

/** Lets tests outside the package report a grab that failed, as a sneak-hit that took no hold does. */
public final class UnarmedHoldsProbe {
  private UnarmedHoldsProbe() {
  }

  public static void failedGrab(PlayerRef holder) {
    UnarmedHolds.grabbed(holder, null, false);
  }
}
