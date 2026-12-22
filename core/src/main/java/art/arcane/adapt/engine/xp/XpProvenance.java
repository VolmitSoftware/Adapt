/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.data.WorldDataPort.BlockLedger;
import art.arcane.adapt.engine.data.WorldDataPort.Placement;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.api.world.OwnedPlacements;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.engine.telemetry.AdaptRuntimeTelemetry;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.volmlib.util.math.M;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class XpProvenance {
  private static final Id SHROOMLIGHT = Id.minecraft("shroomlight");
  /**
   * The stamp a block had before {@link #recordBreak} wrote over it, read by the placed queries until the tick after
   * the break: the mark lands at MONITOR, so later MONITOR handlers, the drop event and next-tick work would otherwise
   * see a player-placed block as natural.
   */
  private static final Map<Spot, Breaking> BREAKING = new ConcurrentHashMap<>();
  private static volatile long sweptTick = Long.MIN_VALUE;

  private XpProvenance() {
  }

  /** Stamps the block as placed and gives it the placer's ownership mark; with no placer an earlier mark is dropped. */
  public static void recordPlacement(BlockRef block, @Nullable PlayerRef placer) {
    if (block == null) {
      return;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    settle(block);
    WorldDataPort data = data();
    Placement stamp = data.placement(block);
    int brokenAt = stamp == null ? 0 : stamp.brokenAt();
    int bonemealedAt = stamp == null ? 0 : stamp.bonemealedAt();
    data.setPlacement(block, new Placement(nowSeconds(), brokenAt, bonemealedAt));
    BlockLedger ledger = data.ledger(block);
    OwnedPlacements.Mark mark = placer == null ? null
        : new OwnedPlacements.Mark(placer.uuid(), M.ms(), block.type(), (short) 0);
    if (ledger == null && mark == null) {
      return;
    }
    BlockLedger base = ledger == null ? new BlockLedger(null, null, null) : ledger;
    data.setLedger(block, base.withMark(mark).withGrown(null));
  }

  /** The block's ownership mark; a mark left on a block that has since become another type is dropped. */
  public static @Nullable OwnedPlacements.Mark ownedPlacement(BlockRef block) {
    if (block == null) {
      return null;
    }
    Breaking breaking = breaking(block);
    if (breaking != null) {
      return breaking.ledger() == null ? null : breaking.ledger().mark();
    }
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(block);
    OwnedPlacements.Mark mark = ledger == null ? null : ledger.mark();
    if (mark != null && !mark.type().equals(block.type())) {
      data.setLedger(block, ledger.withMark(null));
      return null;
    }
    return mark;
  }

  public static void setOwnedPlacementTag(BlockRef block, short tag) {
    OwnedPlacements.Mark mark = ownedPlacement(block);
    if (mark == null || breaking(block) != null) {
      return;
    }
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(block);
    data.setLedger(block, ledger.withMark(new OwnedPlacements.Mark(mark.owner(), mark.placedAtMillis(), mark.type(), tag)));
  }

  public static void recordBuild(BlockRef block, GrownLedger.Build build) {
    if (block == null || build == null) {
      return;
    }
    settle(block);
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(block);
    data.setLedger(block, (ledger == null ? new BlockLedger(null, null, null) : ledger).withBuild(build));
  }

  public static @Nullable GrownLedger.Build build(BlockRef block) {
    if (block == null) {
      return null;
    }
    Breaking breaking = breaking(block);
    BlockLedger ledger = breaking != null ? breaking.ledger() : data().ledger(block);
    return ledger == null ? null : ledger.build();
  }

  public static void forgetBuild(BlockRef block) {
    if (block == null) {
      return;
    }
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(block);
    if (ledger != null && ledger.build() != null) {
      data.setLedger(block, ledger.withBuild(null));
    }
  }

  /** Stamps the crop as ripened by bone meal or an ability, for its current type. */
  public static void markGrown(BlockRef crop) {
    if (crop == null || crop.isAir()) {
      return;
    }
    settle(crop);
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(crop);
    data.setLedger(crop, (ledger == null ? new BlockLedger(null, null, null) : ledger).withGrown(crop.type()));
  }

  public static boolean isGrown(BlockRef crop) {
    if (crop == null) {
      return false;
    }
    Breaking breaking = breaking(crop);
    if (breaking != null) {
      return breaking.ledger() != null && breaking.ledger().grown() != null;
    }
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(crop);
    if (ledger == null || ledger.grown() == null) {
      return false;
    }
    if (!ledger.grown().equals(crop.type())) {
      data.setLedger(crop, ledger.withGrown(null));
      return false;
    }
    return true;
  }

  public static boolean isPlayerPlaced(BlockRef block) {
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isProvenanceEnabled()) {
      return false;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    Placement stamp = beforeBreak(block);
    return stamp != null && stamp.placedAt() != 0;
  }

  /** Placed within {@code placedBlockTtlMillis}. Only building streaks and replace denial look at age; break XP never does. */
  public static boolean isRecentlyPlaced(BlockRef block) {
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isProvenanceEnabled()) {
      return false;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    Placement stamp = beforeBreak(block);
    return stamp != null && withinTtl(stamp.placedAt(), config.getPlacedBlockTtlMillis());
  }

  public static boolean wasPlaced(BlockRef block) {
    if (block == null) {
      return false;
    }
    return hasPlacement(beforeBreak(block));
  }

  public static boolean forgetPlacement(BlockRef block) {
    settle(block);
    WorldDataPort data = data();
    Placement grown = grown(data.placement(block));
    if (grown == null) {
      return false;
    }
    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    data.setPlacement(block, grown);
    return true;
  }

  public static boolean hasPermanentPlayerModification(BlockRef block) {
    if (block == null) {
      return false;
    }
    return hasPermanentPlacementRecord(beforeBreak(block));
  }

  public static boolean hasPermanentPlacementRecord(Placement stamp) {
    return stamp != null && (stamp.placedAt() != 0 || stamp.brokenAt() != 0);
  }

  public static void transferBlockMovement(BlockRef source, BlockRef destination) {
    if (source == null || destination == null) {
      return;
    }
    settle(source);
    settle(destination);
    WorldDataPort data = data();
    Placement stamp = data.placement(source);
    BlockLedger ledger = data.ledger(source);
    data.clearPlacement(source);
    if (ledger != null) {
      data.setLedger(source, null);
      data.setLedger(destination, ledger);
    }
    if (stamp == null) {
      data.clearPlacement(destination);
      return;
    }
    data.setPlacement(destination, stamp);
  }

  public static boolean resetsOnGrowth(Id type) {
    String name = type.path().toUpperCase(Locale.ROOT);
    return name.endsWith("_LOG") || name.endsWith("_WOOD") || name.endsWith("_STEM") || name.endsWith("_HYPHAE")
        || name.endsWith("_LEAVES") || name.endsWith("_SAPLING") || name.endsWith("_PROPAGULE") || name.endsWith("_WART_BLOCK")
        || type.equals(SHROOMLIGHT);
  }

  public static void clearPlacementRecord(BlockRef block) {
    if (block == null) {
      return;
    }
    settle(block);
    WorldDataPort data = data();
    data.clearPlacement(block);
    if (data.ledger(block) != null) {
      data.setLedger(block, null);
    }
  }

  public static void transferPistonMovement(List<BlockRef> movedBlocks, BlockFace direction) {
    if (movedBlocks == null || movedBlocks.isEmpty() || direction == null) {
      return;
    }
    WorldDataPort data = data();
    int limit = Math.min(12, movedBlocks.size());
    ArrayList<PlacementMovement> movements = new ArrayList<>(limit);
    for (int index = 0; index < limit; index++) {
      BlockRef source = movedBlocks.get(index);
      if (source == null) {
        continue;
      }
      movements.add(new PlacementMovement(source, source.relative(direction), data.placement(source), data.ledger(source)));
    }
    for (PlacementMovement movement : movements) {
      settle(movement.source());
      settle(movement.destination());
      data.clearPlacement(movement.source());
      if (movement.ledger() != null) {
        data.setLedger(movement.source(), null);
      }
    }
    for (PlacementMovement movement : movements) {
      if (movement.stamp() == null) {
        data.clearPlacement(movement.destination());
      } else {
        data.setPlacement(movement.destination(), movement.stamp());
      }
      if (movement.ledger() != null) {
        data.setLedger(movement.destination(), movement.ledger());
      }
    }
  }

  public static void recordBreak(BlockRef block) {
    WorldDataPort data = data();
    BlockLedger ledger = data.ledger(block);
    if (ledger != null) {
      data.setLedger(block, null);
    }
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isProvenanceEnabled()) {
      if (ledger != null) {
        holdThroughBreak(data, block, data.placement(block), ledger);
      }
      return;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    Placement stamp = data.placement(block);
    if (!hasPlacement(stamp)) {
      if (ledger != null) {
        holdThroughBreak(data, block, stamp, ledger);
      }
      return;
    }
    holdThroughBreak(data, block, stamp, ledger);
    int brokenAt = withinTtl(stamp.placedAt(), config.getPlacedBlockTtlMillis()) ? nowSeconds() : stamp.brokenAt();
    data.setPlacement(block, new Placement(0, brokenAt, stamp.bonemealedAt()));
  }

  public static boolean isReplaceDenied(BlockRef block) {
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isProvenanceEnabled()) {
      return false;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    Placement stamp = data().placement(block);
    return stamp != null && withinTtl(stamp.brokenAt(), config.getReplaceDenyTtlMillis());
  }

  /** Stamps a bone meal or ability growth; the crop is also marked grown, whatever the XP tracking config says. */
  public static void recordBonemeal(BlockRef block) {
    markGrown(block);
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isBonemealTrackingEnabled()) {
      return;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    WorldDataPort data = data();
    Placement stamp = data.placement(block);
    int placedAt = stamp == null ? 0 : stamp.placedAt();
    int brokenAt = stamp == null ? 0 : stamp.brokenAt();
    data.setPlacement(block, new Placement(placedAt, brokenAt, nowSeconds()));
  }

  public static boolean isBonemealed(BlockRef block) {
    AdaptConfig.XpIntegrity config = AdaptConfig.get().getXpIntegrity();
    if (!config.isBonemealTrackingEnabled()) {
      return false;
    }

    AdaptRuntimeTelemetry.recordProvenanceOp(System.currentTimeMillis());
    Placement stamp = data().placement(block);
    return stamp != null && withinTtl(stamp.bonemealedAt(), config.getBonemealTtlMillis());
  }

  public static double placeXpMultiplier(XpTuning tuning, BlockRef block) {
    return tuning.protects(XpProtection.PLACED_BLOCKS) && isReplaceDenied(block) ? 0.0 : 1.0;
  }

  public static double breakXpMultiplier(XpTuning tuning, BlockRef block) {
    return tuning.protects(XpProtection.PLACED_BLOCKS) && (isPlayerPlaced(block) || isReplaceDenied(block)) ? 0.0 : 1.0;
  }

  /**
   * For XP paid at this block spot: 1, 1, then 1/2, 1/3 and so on each time the spot pays again, so a stone generator
   * or a block mined over and over at one spot pays less. The count is kept when the skill's repeatBlocks rule is off,
   * but the spot pays 1.
   */
  public static double repeatBreakMultiplier(XpTuning tuning, BlockRef block) {
    double repeat = data().reportEarnings(block);
    return tuning.protects(XpProtection.REPEAT_BLOCKS) ? repeat : 1.0;
  }

  public static double harvestXpMultiplier(XpTuning tuning, BlockRef block) {
    return tuning.protects(XpProtection.PLACED_BLOCKS) && isBonemealed(block)
        ? AdaptConfig.get().getXpIntegrity().getBonemealHarvestMultiplier() : 1.0;
  }

  /** The stored stamp, or the one the block had before a break in this or the previous tick. */
  private static Placement beforeBreak(BlockRef block) {
    if (block == null) {
      return null;
    }
    Breaking breaking = breaking(block);
    return breaking != null ? breaking.before() : data().placement(block);
  }

  /** The hold of a block broken in this or the previous tick, or null. */
  private static Breaking breaking(BlockRef block) {
    if (BREAKING.isEmpty()) {
      return null;
    }
    Breaking breaking = BREAKING.get(Spot.of(block));
    return breaking != null && breaking.data() == data() && Engine.clock().tick() <= breaking.tick() + 1L ? breaking : null;
  }

  /** Keeps the pre-break stamp readable for the rest of the break; without a running core no tick would end it. */
  private static void holdThroughBreak(WorldDataPort data, BlockRef block, Placement before, BlockLedger ledger) {
    if (!Engine.isRunning()) {
      return;
    }
    long tick = Engine.clock().tick();
    if (tick != sweptTick) {
      sweptTick = tick;
      BREAKING.values().removeIf((Breaking breaking) -> tick > breaking.tick() + 1L || breaking.data() != data);
    }
    BREAKING.put(Spot.of(block), new Breaking(before, ledger, tick, data));
  }

  /** The block changed again after its break, so the stored stamp is the truth from now on. */
  private static void settle(BlockRef block) {
    if (block != null && !BREAKING.isEmpty()) {
      BREAKING.remove(Spot.of(block));
    }
  }

  private static WorldDataPort data() {
    return AdaptPorts.get(WorldDataPort.class, WorldDataPort.NONE);
  }

  private static boolean hasPlacement(Placement stamp) {
    return stamp != null && stamp.placedAt() != 0;
  }

  private static Placement grown(Placement stamp) {
    if (stamp == null || stamp.placedAt() == 0) {
      return null;
    }
    return new Placement(0, stamp.brokenAt(), stamp.bonemealedAt());
  }

  private static boolean withinTtl(int stampSeconds, long ttlMillis) {
    if (stampSeconds == 0) {
      return false;
    }

    if (ttlMillis <= 0) {
      return true;
    }

    long ageMillis = (nowSeconds() - (long) stampSeconds) * 1000L;
    return ageMillis <= ttlMillis;
  }

  private static int nowSeconds() {
    return (int) (M.ms() / 1000L);
  }

  private record PlacementMovement(BlockRef source, BlockRef destination, Placement stamp, BlockLedger ledger) {
  }

  private record Spot(UUID world, BlockPos pos) {
    static Spot of(BlockRef block) {
      return new Spot(block.world() == null ? null : block.world().uid(), block.pos());
    }
  }

  /** {@code data} is the store the stamp came from; a reinstalled store (a restarted core) ends the hold. */
  private record Breaking(Placement before, BlockLedger ledger, long tick, WorldDataPort data) {
  }
}
