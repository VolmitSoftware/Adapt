package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/** The ground a player stands on, for abilities that only work on land nobody built. */
final class Footing {
  private Footing() {
  }

  /** The block the player's feet rest on. */
  static BlockRef under(PlayerRef player) {
    Loc at = player.location();
    return at.world().blockAt(at.blockX(), (int) Math.floor(at.y() - 0.01D), at.blockZ());
  }

  /** Solid ground that no player placed. */
  static boolean natural(PlayerRef player) {
    BlockRef ground = under(player);
    return ground.isSolid() && !XpProvenance.isPlayerPlaced(ground);
  }
}
