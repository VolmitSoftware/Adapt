package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemWear;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * A straight shaft dug down through soft ground, one block every few ticks, stopping above lava, open drops, hard
 * blocks and the safe floor margin. Each dug block costs shovel durability.
 */
public final class ExcavationShaft {
  private static final Id LAVA = Id.minecraft("lava");

  private final Adaptation<?> owner;
  private final BiPredicate<PlayerRef, BlockRef> soft;
  private final BiConsumer<PlayerRef, BlockRef> onDug;

  /** {@code onDug} runs on the player's thread for every block the shaft removes. */
  public ExcavationShaft(Adaptation<?> owner, BiConsumer<PlayerRef, BlockRef> onDug) {
    this(owner, (PlayerRef player, BlockRef block) -> ExcavationBlocks.softFor(player, block.type()), onDug);
  }

  /** A shaft through the ground {@code soft} accepts. */
  public ExcavationShaft(Adaptation<?> owner, BiPredicate<PlayerRef, BlockRef> soft,
                         BiConsumer<PlayerRef, BlockRef> onDug) {
    this.owner = owner;
    this.soft = soft;
    this.onDug = onDug;
  }

  /** The blocks from {@code start} downward that the shaft may dig, at most {@code maxDepth}. */
  public List<BlockRef> plan(PlayerRef p, BlockRef start, int maxDepth, int safeFloorMargin) {
    WorldRef world = start.world();
    List<BlockRef> plan = new ArrayList<>(maxDepth);
    BlockRef current = start;
    for (int i = 0; i < maxDepth; i++) {
      if (atFloor(current.y(), world.minHeight(), safeFloorMargin)
          || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(current.location()))) {
        break;
      }

      if (!soft.test(p, current)) {
        break;
      }

      if (!owner.canBlockBreak(p, current.location())) {
        break;
      }

      BlockRef below = current.relative(BlockFace.DOWN);
      Id belowType = below.type();
      if (belowType.equals(LAVA)) {
        break;
      }

      if (belowType.isAir() && below.relative(BlockFace.DOWN).type().isAir()) {
        break;
      }

      plan.add(current);
      current = below;
    }

    return plan;
  }

  /** Whether {@code y} lies within {@code safeFloorMargin} blocks of the world floor, where shafts stop. */
  static boolean atFloor(int y, int minHeight, int safeFloorMargin) {
    return y <= minHeight + Math.max(0, safeFloorMargin);
  }

  /** Digs every planned block after the first, one per {@code ticksPerBlock}, then plays the bottom-out burst. */
  public void schedule(PlayerRef player, List<BlockRef> plan, BlockStateRef floorData, int ticksPerBlock,
                       int durabilityCost) {
    int interval = Math.max(1, ticksPerBlock);
    int size = plan.size();
    Loc floor = plan.get(size - 1).location().add(0.5, 0.0, 0.5);
    if (size > 1) {
      ExcavationFidelity.charge(player, ExcavationMotion.BURROW_DESCENT, owner.getActiveLevel(player),
          Map.of("depth", (double) (size - 1), "speed", 1D / interval), 1);
    }
    if (ExcavationFidelity.waves() && size > 1) {
      Map<Integer, Float> pitches = new HashMap<>();
      for (int i = 1; i < size; i++) {
        pitches.put(plan.get(i).y(), (float) (1.1D + (0.4D * ((double) i / size))));
      }
      if (ExcavationFidelity.breakWave(player, plan.subList(1, size), 1, interval,
          (BlockRef block) -> dig(player, block, pitches.getOrDefault(block.y(), 1.1F), durabilityCost),
          () -> AdaptApi.scheduler().runAt(floor, () -> bottomOut(player, floor, floorData)))) {
        return;
      }
    }
    for (int i = 1; i < size; i++) {
      BlockRef block = plan.get(i);
      float pitch = (float) (1.1D + (0.4D * ((double) i / size)));
      int delay = i * interval;
      AdaptApi.scheduler().runEntity(player, () -> dig(player, block, pitch, durabilityCost), delay);
    }

    AdaptApi.scheduler().runAt(floor, () -> bottomOut(player, floor, floorData), (size * interval) + interval);
  }

  private void bottomOut(PlayerRef player, Loc floor, BlockStateRef floorData) {
    ExcavationBurrow.bottomOutFx(owner, floor, floorData, player);
  }

  /** Digs one block of the shaft; false when it is no longer diggable or the shovel cannot pay. */
  public boolean dig(PlayerRef player, BlockRef block, float pitch, int durabilityCost) {
    Loc location = block.location();
    if (!player.isOnline()
        || !player.world().uid().equals(block.world().uid())
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(player) || !AdaptApi.scheduler().owns(location)))) {
      return false;
    }

    if (!soft.test(player, block)
        || block.relative(BlockFace.DOWN).type().equals(LAVA)
        || !owner.canBlockBreak(player, location)) {
      return false;
    }

    ItemRef hand = ShovelInHand.resolve(player);
    if (hand == null
        || !canApplyDurability(hand, durabilityCost)
        || !ProtectionProbes.attemptBlockBreakProbe(player, block)) {
      return false;
    }

    BlockStateRef data = block.state();
    if (!ExcavationBatches.breakNaturally(player, block, hand)) {
      return false;
    }

    applyDurability(player, hand, durabilityCost);
    onDug.accept(player, block);
    ExcavationBurrow.digFx(owner, block.center(), data, pitch, player);
    return true;
  }

  public static boolean canApplyDurability(ItemRef hand, int cost) {
    if (cost <= 0) {
      return true;
    }

    if (hand == null || hand.isEmpty()) {
      return false;
    }

    return hand.damage() + cost < maxDurability(hand);
  }

  private static void applyDurability(PlayerRef p, ItemRef hand, int cost) {
    if (cost <= 0 || hand == null || hand.isEmpty()) {
      return;
    }

    int currentDamage = hand.damage();
    if (currentDamage + cost >= maxDurability(hand)) {
      return;
    }

    ItemWear.setDamage(p, p.inventory().heldSlot(), currentDamage + cost);
  }

  public static int maxDurability(ItemRef hand) {
    return AdaptApi.platform().host().items().maxDurability(hand.type());
  }
}
