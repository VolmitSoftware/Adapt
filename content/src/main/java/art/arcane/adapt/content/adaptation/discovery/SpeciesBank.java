package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * The per-species bank Field Notes and Explorer's Luck share, read for whoever holds either: a bank only counts while
 * one of them does, capped at the larger of their caps.
 */
public final class SpeciesBank {
  private static final Id PLAYER = Id.minecraft("player");

  private SpeciesBank() {
  }

  /** Whether the player banked anything against the species and holds Field Notes or Explorer's Luck. */
  public static boolean has(PlayerRef player, Id species) {
    return bonus(player, species) > 0D;
  }

  /** The banked bonus against the species under the cap of the player's Field Notes or Explorer's Luck; 0 without. */
  public static double bonus(PlayerRef player, Id species) {
    if (!AdaptApi.isRunning() || PLAYER.equals(species)) {
      return 0D;
    }
    PlayerProfile data = AdaptApi.players().find(player).orElse(null);
    double cap = cap(player);
    return data == null || cap <= 0D ? 0D : SpeciesNotes.bankedBonus(data, species, cap);
  }

  static double cap(PlayerRef player) {
    double cap = 0D;
    DiscoveryFieldNotes notes = AdaptApi.content().adaptation(DiscoveryFieldNotes.ID)
        .filter(DiscoveryFieldNotes.class::isInstance).map(DiscoveryFieldNotes.class::cast).orElse(null);
    if (notes != null) {
      cap = notes.capFor(player);
    }
    ExplorersLuck luck = AdaptApi.content().adaptation(ExplorersLuck.ID)
        .filter(ExplorersLuck.class::isInstance).map(ExplorersLuck.class::cast).orElse(null);
    if (luck != null) {
      int level = luck.getActiveLevel(player);
      if (level > 0) {
        cap = Math.max(cap, luck.getSpeciesCap(level));
      }
    }
    return cap;
  }
}
