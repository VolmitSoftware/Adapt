package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockHit;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/** Placing the held block where the player aims beyond their normal reach, or onto a chalk guide near their aim. */
public final class ArchitectReach {
  /** A survival player's block reach where the server has no reach attribute. */
  public static final double VANILLA_REACH = 4.5D;
  private static final double SNAP_DISTANCE = 1.5D;
  private static final double STEP_BACK = 0.05D;
  private static final String BONUS_OWNER = "architect/reach";
  private static final Map<Id, ToDoubleFunction<PlayerRef>> CONTRIBUTIONS = new ConcurrentHashMap<>();
  private static final Map<UUID, Map<Id, Bonus>> BONUSES = new ConcurrentHashMap<>();

  private record Bonus(double blocks, long untilMillis) {
  }

  private ArchitectReach() {
  }

  /**
   * Adds {@code blocks} of reach for {@code ticks} under {@code source}, replacing that source's earlier bonus: the block
   * interaction range attribute where the server has one, and {@link #reach} for every Architect aim.
   */
  public static void bonus(PlayerRef player, Id source, double blocks, int ticks) {
    if (ticks <= 0 || blocks <= 0D) {
      BONUSES.computeIfPresent(player.uuid(), (UUID id, Map<Id, Bonus> held) -> {
        held.remove(source);
        return held.isEmpty() ? null : held;
      });
      AdaptAttributeService.get().remove(player, BONUS_OWNER, source.toString(), Attributes.BLOCK_INTERACTION_RANGE);
      return;
    }
    BONUSES.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(source, new Bonus(blocks, System.currentTimeMillis() + (ticks * 50L)));
    if (!player.hasAttribute(Attributes.BLOCK_INTERACTION_RANGE)) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, BONUS_OWNER, source.toString(), Attributes.BLOCK_INTERACTION_RANGE,
        blocks, AttributeOperation.ADD_VALUE, ticks);
  }

  /**
   * Lets {@code source} set a player's point-setting reach for Architect aims; the largest contribution wins over the
   * aim's own reach. Never touches the interaction range attribute. {@code source} replaces its earlier contribution.
   */
  public static void contribute(Id source, ToDoubleFunction<PlayerRef> reach) {
    CONTRIBUTIONS.put(source, reach);
  }

  /** Drops the contribution added under {@code source}. */
  public static void withdraw(Id source) {
    CONTRIBUTIONS.remove(source);
  }

  /** The reach an Architect aim whose own reach is {@code base} has for this player, after contributions and bonuses. */
  public static double reach(PlayerRef player, double base) {
    double best = base;
    for (ToDoubleFunction<PlayerRef> contribution : CONTRIBUTIONS.values()) {
      best = Math.max(best, contribution.applyAsDouble(player));
    }
    return best + activeBonus(player);
  }

  private static double activeBonus(PlayerRef player) {
    Map<Id, Bonus> held = BONUSES.get(player.uuid());
    if (held == null) {
      return 0D;
    }
    long now = System.currentTimeMillis();
    double total = 0D;
    for (Map.Entry<Id, Bonus> entry : held.entrySet()) {
      if (entry.getValue().untilMillis() <= now) {
        held.remove(entry.getKey(), entry.getValue());
      } else {
        total += entry.getValue().blocks();
      }
    }
    if (held.isEmpty()) {
      BONUSES.remove(player.uuid(), held);
    }
    return total;
  }

  /** The open spot in front of the first block the look ray meets within {@code reach}, or null. */
  public static BlockRef aimed(PlayerRef player, double reach) {
    BlockHit hit = aimedHit(player, reach);
    return hit == null ? null : hit.block();
  }

  /**
   * The open spot in front of the first block the look ray meets within {@code reach}, with the struck face of that
   * block (pointing from it toward the spot, null when unknown), or null.
   */
  public static BlockHit aimedHit(PlayerRef player, double reach) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    BlockHit hit = player.world().rayTraceBlockHit(eye.position(), look, reach, false);
    if (hit == null) {
      return null;
    }
    // The top of a slab, path or farmland lies inside its own block, so stepping back from it finds that block again.
    BlockRef spot = hit.face() == null ? player.world().blockAt(hit.position().subtract(look.multiply(STEP_BACK)).toBlockPos())
        : hit.block().relative(hit.face());
    return open(spot) ? new BlockHit(hit.position(), spot, hit.face()) : null;
  }

  /** The open guide spot within {@code reach} closest to the look ray, at most 1.5 blocks off it, or null. */
  public static BlockRef snapped(PlayerRef player, List<BlockRef> guide, double reach) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().normalize();
    BlockRef best = null;
    double bestOffset = SNAP_DISTANCE * SNAP_DISTANCE;
    for (BlockRef spot : guide) {
      Vec3 toward = spot.center().position().subtract(eye.position());
      double along = toward.dot(look);
      double offset = toward.lengthSquared() - (along * along);
      if (along > 0D && toward.lengthSquared() <= reach * reach && offset <= bestOffset) {
        best = spot;
        bestOffset = offset;
      }
    }
    return best;
  }

  /**
   * Places one of the held blocks at the spot as the player, where they may build and protection allows it, and records
   * it as player-placed; false when nothing was placed.
   */
  public static boolean placeHeld(Adaptation<?> owner, PlayerRef player, BlockRef spot) {
    ItemRef hand = player.inventory().mainHand();
    if (!open(spot)) {
      return false;
    }
    BlockStateRef state = ArchitectBuilds.placedState(hand);
    if (state == null || !owner.canBlockPlace(player, spot.location())
        || !ProtectionProbes.attemptBlockPlaceProbe(player, spot)) {
      return false;
    }
    spot.setState(state, true);
    XpProvenance.recordPlacement(spot, player);
    if (player.gameMode() != GameMode.CREATIVE) {
      hand.setAmount(hand.amount() - 1);
      player.inventory().setMainHand(hand);
    }
    return true;
  }

  private static boolean open(BlockRef spot) {
    return ArchitectChalkLine.isGuideSpaceDrawable(spot);
  }
}
