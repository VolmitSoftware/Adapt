package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * Breaks the rings of soft blocks around a dug block, in the plane the player faces: flat when looking steeply up or
 * down, otherwise upright across the view. The break runs one tick after the dig so the origin is gone first.
 */
public final class ExcavationPlane {
  private final Adaptation<?> owner;
  private final List<int[]> cells;
  private final BiConsumer<PlayerRef, List<BlockRef>> onCarved;

  /**
   * A plane of the eight blocks around the dug one. {@code onCarved} runs on the player's thread with the bonus blocks
   * broken.
   */
  public ExcavationPlane(Adaptation<?> owner, BiConsumer<PlayerRef, List<BlockRef>> onCarved) {
    this(owner, 1, onCarved);
  }

  /** A plane of the {@code reach} rings around the dug block, taken nearest ring first. */
  public ExcavationPlane(Adaptation<?> owner, int reach, BiConsumer<PlayerRef, List<BlockRef>> onCarved) {
    this.owner = owner;
    this.cells = cells(reach);
    this.onCarved = onCarved;
  }

  /** Schedules the plane around {@code origin}; false when no neighbour qualifies. */
  public boolean carve(PlayerRef p, BlockRef origin, int bonus, int durabilityCost, Predicate<Id> allowed) {
    return carve(p, origin, bonus, durabilityCost, allowed, null);
  }

  /** {@link #carve}, with the plane laid across {@code face} of the dug block when it is given. */
  public boolean carve(PlayerRef p, BlockRef origin, int bonus, int durabilityCost, Predicate<Id> allowed,
                       @Nullable BlockFace face) {
    Id originType = origin.type();
    List<int[]> targetOffsets = new ArrayList<>(cells.size());
    for (int[] offset : ring(p, face)) {
      int dx = offset[0];
      int dy = offset[1];
      int dz = offset[2];
      BlockRef target = origin.relative(dx, dy, dz);
      Loc targetLocation = target.location();
      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(targetLocation))
          || !ExcavationBlocks.isShovelable(target.type())
          || !allowed.test(target.type())
          || !owner.canBlockBreak(p, targetLocation)) {
        continue;
      }

      targetOffsets.add(new int[]{dx, dy, dz});
    }

    if (targetOffsets.isEmpty()) {
      return false;
    }

    AdaptApi.scheduler().runEntity(p, () -> breakPlane(p, origin, originType, bonus, durabilityCost, allowed, targetOffsets), 1);
    return true;
  }

  private void breakPlane(PlayerRef player, BlockRef origin, Id originType, int bonus, int durabilityCost,
                          Predicate<Id> allowed, List<int[]> targetOffsets) {
    Loc originLocation = origin.location();
    if (!player.isOnline()
        || !player.world().uid().equals(origin.world().uid())
        || (AdaptApi.scheduler().isRegionized()
        && (!AdaptApi.scheduler().owns(player) || !AdaptApi.scheduler().owns(originLocation)))
        || origin.type().equals(originType)) {
      return;
    }

    ItemRef hand = player.inventory().mainHand();
    if (!ItemKinds.isShovel(hand)) {
      return;
    }

    if (ExcavationFidelity.waves() && wavePlane(player, origin, bonus, durabilityCost, allowed, targetOffsets)) {
      return;
    }

    Loc originCenter = origin.center();
    List<int[]> sweepCells = new ArrayList<>(targetOffsets.size());
    List<BlockStateRef> sweepData = new ArrayList<>(targetOffsets.size());
    List<BlockRef> carved = new ArrayList<>(targetOffsets.size());
    boolean durabilityStop = false;
    for (int[] offset : targetOffsets) {
      if (carved.size() >= bonus) {
        break;
      }

      BlockRef target = origin.relative(offset[0], offset[1], offset[2]);
      Loc targetLocation = target.location();
      if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(targetLocation))
          || !ExcavationBlocks.isShovelable(target.type())
          || !allowed.test(target.type())
          || !owner.canBlockBreak(player, targetLocation)) {
        continue;
      }

      if (!BonusBreaks.canCharge(hand, durabilityCost)) {
        durabilityStop = true;
        break;
      }

      BlockStateRef blockData = target.state();
      if (BonusBreaks.breakBlock(player, target, durabilityCost)) {
        sweepCells.add(offset);
        sweepData.add(blockData);
        carved.add(target);
      }
    }

    if (durabilityStop) {
      ExcavationTunneler.durabilityStopFx(owner, originCenter, player);
    }

    if (carved.isEmpty()) {
      return;
    }

    ExcavationTunneler.planeSweepFx(owner, originCenter, sweepCells, sweepData, carved.size(), player);
    onCarved.accept(player, carved);
  }

  private boolean wavePlane(PlayerRef player, BlockRef origin, int bonus, int durabilityCost, Predicate<Id> allowed,
                            List<int[]> targetOffsets) {
    List<BlockRef> ordered = new ArrayList<>(targetOffsets.size());
    for (int[] offset : ExcavationMotion.ringOrder(targetOffsets)) {
      if (ordered.size() >= bonus) {
        break;
      }
      ordered.add(origin.relative(offset[0], offset[1], offset[2]));
    }
    List<BlockRef> carved = new ArrayList<>(ordered.size());
    return ExcavationFidelity.breakWave(player, ordered, 2, 3, (BlockRef target) -> {
      ItemRef held = player.inventory().mainHand();
      if (!player.isOnline() || !ItemKinds.isShovel(held) || !ExcavationBlocks.isShovelable(target.type())
          || !allowed.test(target.type()) || !owner.canBlockBreak(player, target.location())
          || !BonusBreaks.canCharge(held, durabilityCost)) {
        return;
      }
      if (BonusBreaks.breakBlock(player, target, durabilityCost)) {
        carved.add(target);
      }
    }, () -> {
      if (!carved.isEmpty() && player.isOnline()) {
        onCarved.accept(player, List.copyOf(carved));
      }
    });
  }

  /**
   * The {dx, dy, dz} offsets of this plane's rings around a block: across {@code face} when given, else in the plane
   * the player faces.
   */
  private List<int[]> ring(PlayerRef p, @Nullable BlockFace face) {
    float pitch = p.location().pitch();
    boolean horizontal = face == null ? pitch >= 50 || pitch <= -50 : face.dy() != 0;
    boolean facingX = !horizontal && (face == null ? isFacingX(p.location().yaw()) : face.dx() != 0);
    List<int[]> ring = new ArrayList<>(cells.size());
    for (int[] offset : cells) {
      if (horizontal) {
        ring.add(new int[]{offset[0], 0, offset[1]});
      } else if (facingX) {
        ring.add(new int[]{0, offset[1], offset[0]});
      } else {
        ring.add(new int[]{offset[0], offset[1], 0});
      }
    }
    return ring;
  }

  /** The {a, b} cells of rings 1 to {@code reach} in a plane, each ring's straight cells first and its corners last. */
  private static List<int[]> cells(int reach) {
    List<int[]> cells = new ArrayList<>();
    for (int d = 1; d <= reach; d++) {
      cells.addAll(List.of(new int[]{0, d}, new int[]{0, -d}, new int[]{d, 0}, new int[]{-d, 0}));
      for (int k = 1; k < d; k++) {
        cells.addAll(List.of(new int[]{k, d}, new int[]{-k, d}, new int[]{k, -d}, new int[]{-k, -d},
            new int[]{d, k}, new int[]{d, -k}, new int[]{-d, k}, new int[]{-d, -k}));
      }
      cells.addAll(List.of(new int[]{d, d}, new int[]{-d, d}, new int[]{d, -d}, new int[]{-d, -d}));
    }
    return List.copyOf(cells);
  }

  private static boolean isFacingX(float yaw) {
    float normalized = ((yaw % 360) + 360) % 360;
    return (normalized >= 45 && normalized < 135) || (normalized >= 225 && normalized < 315);
  }
}
