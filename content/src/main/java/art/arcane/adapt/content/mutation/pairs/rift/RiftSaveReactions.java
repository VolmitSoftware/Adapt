package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.rift.RiftVoidEscape;
import art.arcane.adapt.content.adaptation.rift.RiftVoidSkin;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Death-save escapes for the Rift abilities that react to one, and where a save may land. A player who mutated Rift
 * escapes through Voidborn, which stands in for Void Skin with its own escape, so both are checked.
 */
public final class RiftSaveReactions {
  private RiftSaveReactions() {
  }

  /** Whether a Void Skin or Voidborn escape is under way for the player. */
  public static boolean escaping(PlayerRef player) {
    RiftVoidSkin skin = PairAbility.owned(RiftVoidSkin.ID, RiftVoidSkin.class);
    return voidbornEscaping(player) || (skin != null && skin.escape.isEscaping(player));
  }

  /**
   * The plain pearls the escape that would answer a killing hit right now keeps back, or -1 when no escape is ready:
   * none is learned, it is switched off, or the shared death-save cooldown runs.
   */
  public static int reserve(PlayerRef player, long now) {
    if (RiftVoidEscape.DEATH_SAVE.remaining(player, now) > 0L) {
      return -1;
    }
    Voidborn voidborn = PairAbility.owned(Voidborn.ID, Voidborn.class);
    if (voidborn != null && voidborn.escape.isAccepting() && voidborn.getActiveLevel(player) > 0) {
      return 0;
    }
    RiftVoidSkin skin = PairAbility.owned(RiftVoidSkin.ID, RiftVoidSkin.class);
    if (skin != null && skin.escape.isAccepting() && skin.getActiveLevel(player) > 0) {
      return switch (skin.preference(player, RiftVoidSkin.RESERVE)) {
        case NONE -> 0;
        case ONE -> 1;
        case FOUR -> 4;
      };
    }
    return -1;
  }

  /**
   * The standing spot nearest {@code center} within {@code radius} blocks across and {@code vertical} up or down, with
   * room for a player, solid ground and no hazard; null when there is none.
   */
  public static @Nullable Loc nearestStandable(Loc center, int radius, int vertical) {
    WorldRef world = center.world();
    BlockRef origin = world.blockAt(center);
    Loc best = null;
    double bestSquared = Double.MAX_VALUE;
    for (int dy = -vertical; dy <= vertical; dy++) {
      for (int dx = -radius; dx <= radius; dx++) {
        for (int dz = -radius; dz <= radius; dz++) {
          BlockRef feet = origin.relative(dx, dy, dz);
          Loc spot = feet.location().add(0.5D, 0D, 0.5D);
          double squared = spot.distanceSquared(center);
          if (squared < bestSquared && AdaptApi.scheduler().owns(spot) && standable(feet)) {
            best = spot;
            bestSquared = squared;
          }
        }
      }
    }
    return best;
  }

  /** Room for a player at {@code feet}, on solid ground, with no hazard in or under it. */
  public static boolean standable(BlockRef feet) {
    BlockRef head = feet.relative(BlockFace.UP);
    BlockRef ground = feet.relative(BlockFace.DOWN);
    return feet.isPassable() && head.isPassable() && ground.isSolid()
        && !RiftVoidSkin.HAZARDS.contains(ground.type()) && !RiftVoidSkin.HAZARDS.contains(feet.type())
        && !RiftVoidSkin.HAZARDS.contains(head.type());
  }

  private static boolean voidbornEscaping(PlayerRef player) {
    Voidborn voidborn = PairAbility.owned(Voidborn.ID, Voidborn.class);
    return voidborn != null && voidborn.escape.isEscaping(player);
  }
}
