package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Checks the Excavation abilities share: a parent's learned level, a plain shovel dig, a hostile worth hitting. */
final class Digging {
  private Digging() {
  }

  /**
   * The level of the registered adaptation {@code id}: its own, or the level an upgrade that fuses it lends inside a
   * mutation; 0 when it is missing, disabled or unlearned.
   */
  static <A extends SimpleAdaptation<?>> int level(Id id, Class<A> type, @Nullable PlayerRef player) {
    A adaptation = PairAbility.owned(id, type);
    return adaptation == null || !adaptation.isEnabled() ? 0
        : Mutations.level(adaptation, (Adaptation<?> held) -> held.getActiveLevel(player));
  }

  /** A player's own shovel break of soft ground: no protection probe and no bonus break from a multi-block dig. */
  static boolean shovelDig(BlockBreakEvent e) {
    PlayerRef player = e.player();
    return !e.protectionProbe() && !BonusBreaks.isActive(player) && ItemKinds.isShovel(player.inventory().mainHand())
        && ExcavationBlocks.isShovelable(e.block().type());
  }

  /** A hostile mob nobody tamed: never a player or a pet. */
  static boolean hostile(@Nullable LivingRef target) {
    return target != null && target.isValid() && !target.isDead() && !(target instanceof PlayerRef)
        && target.has(EntityTrait.ENEMY) && target.tameOwner() == null;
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
