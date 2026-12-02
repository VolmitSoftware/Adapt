package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

/**
 * Lengthens a decoy Phantom Decoy just left to {@code factor} times Phantom Decoy's lifetime. A registered decoy is
 * stretched where it stands; the Bukkit stand's end time is fixed, so it is left again at once instead.
 */
final class DecoyTime {
  static final double AGGRO_RADIUS = 12D;

  private DecoyTime() {
  }

  /** The longer decoy, or null when the player has no Phantom Decoy or it could not be left. */
  static @Nullable EntityRef lengthen(PlayerRef owner, double factor) {
    PhantomDecoy phantom = StealthKit.enabled(PhantomDecoy.ID, PhantomDecoy.class);
    StealthShadowDecoy decoys = StealthKit.decoys();
    int level = phantom == null ? 0 : phantom.getActiveLevel(owner);
    if (decoys == null || level <= 0) {
      return null;
    }
    int ticks = (int) Math.round(phantom.getDecoyTicks(level) * Math.max(1D, factor));
    EntityRef stretched = decoys.extendRegistered(owner.uuid(), ticks);
    if (stretched != null) {
      return stretched;
    }
    return decoys.spawnDecoy(phantom, owner, ticks, AGGRO_RADIUS, (PlayerRef distracted) -> {
    });
  }

  /** Phantom Decoy's lifetime for the owner in ticks, or 0 without it. */
  static int ticks(PlayerRef owner) {
    PhantomDecoy phantom = StealthKit.enabled(PhantomDecoy.ID, PhantomDecoy.class);
    int level = phantom == null ? 0 : phantom.getActiveLevel(owner);
    return level <= 0 ? 0 : phantom.getDecoyTicks(level);
  }
}
