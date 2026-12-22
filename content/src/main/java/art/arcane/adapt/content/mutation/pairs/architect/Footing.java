package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectFoundation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

/** Where Magic Foundation would lay a block under a sneaking player, for abilities that lay something else there. */
final class Footing {
  private Footing() {
  }

  /** True while the player has Magic Foundation, sneaks, and is neither flying nor in creative or spectator. */
  static boolean using(PlayerRef player) {
    ArchitectFoundation foundation = ArchitectBuilds.find(ArchitectFoundation.ID, ArchitectFoundation.class);
    return foundation != null && Parents.level(foundation, player) > 0 && ArchitectFoundation.holding(player) && !player.isFlying()
        && player.gameMode() != GameMode.CREATIVE && player.gameMode() != GameMode.SPECTATOR;
  }

  /** The block straight under the player's feet. */
  static BlockRef under(PlayerRef player) {
    return player.world().blockAt(player.location()).relative(BlockFace.DOWN);
  }

  /** Lays {@code type} at {@code block} as the player, where they may build, recorded as player-placed. */
  static boolean lay(Adaptation<?> owner, PlayerRef player, BlockRef block, Id type) {
    if (!owner.canBlockPlace(player, block.location()) || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    block.setType(type, true);
    if (!block.type().equals(type)) {
      return false;
    }
    XpProvenance.recordPlacement(block, null);
    return true;
  }
}
