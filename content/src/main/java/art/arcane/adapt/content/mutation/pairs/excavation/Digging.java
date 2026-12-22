package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Checks the Excavation abilities share: a parent's learned level, a plain shovel dig, a hostile worth hitting. */
final class Digging {
  private Digging() {
  }

  /** {@link Mutations#workingLevel} of the registered adaptation {@code id}; 0 when it or the player is missing. */
  static <A extends SimpleAdaptation<?>> int level(Id id, Class<A> type, @Nullable PlayerRef player) {
    return player == null ? 0 : Mutations.workingLevel(PairAbility.owned(id, type), player);
  }

  /** A player's own shovel break of soft ground: no protection probe and no bonus break from a multi-block dig. */
  static boolean shovelDig(BlockBreakEvent e) {
    PlayerRef player = e.player();
    return !e.protectionProbe() && !BonusBreaks.isActive(player) && ShovelInHand.resolve(player) != null
        && ExcavationBlocks.isShovelable(e.block().type());
  }

  /**
   * A player's own shovel swing on natural soft ground: {@link #shovelDig} on a block not recorded as placed. True once
   * per swing however many blocks Landshaper carves, since its bonus breaks are not swings.
   */
  static boolean naturalSwing(BlockBreakEvent e) {
    return shovelDig(e) && !XpProvenance.isPlayerPlaced(e.block());
  }

  /** A hostile mob nobody tamed: never a player or a pet. */
  static boolean hostile(@Nullable LivingRef target) {
    return target != null && target.isValid() && !target.isDead() && !(target instanceof PlayerRef)
        && target.has(EntityTrait.ENEMY) && target.tameOwner() == null;
  }

  /** Standing in water, or out in rain that falls where the player stands. */
  static boolean wet(PlayerRef player) {
    Loc at = player.location();
    return player.isInWater() || player.world().isRainingAt(at.blockX(), at.blockY(), at.blockZ());
  }

  static boolean sameBlock(BlockRef a, BlockRef b) {
    return a.x() == b.x() && a.y() == b.y() && a.z() == b.z() && a.world().uid().equals(b.world().uid());
  }

  /** Whether {@code type} is a minecraft block whose path is one of {@code paths}. */
  static boolean is(Id type, String... paths) {
    if (!type.isMinecraft()) {
      return false;
    }
    for (String path : paths) {
      if (path.equals(type.path())) {
        return true;
      }
    }
    return false;
  }
}
