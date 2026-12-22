package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Blocks, tinted glass unless the owner names others, that stand for a while and then go away. While it stands it cannot be broken, pushed or blown up, so
 * it never drops. Every block is journaled in its chunk's data and cleared when the chunk next loads, so a restart or a
 * crash leaves none behind:
 * recovery clears a journaled position holding any of this journal's materials. The owner forwards its events here, keeps its own journal and shows its own effects when a
 * block goes away on its timer.
 */
public final class ArchitectTemporaryBlocks {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id AIR = Id.minecraft("air");
  private final SimpleAdaptation<?> owner;
  private final TemporaryBlockJournal journal;
  private final Consumer<BlockRef> expired;
  private final ArchitectBlockMarks activeBlocks = new ArchitectBlockMarks();
  private final Map<Spot, Long> raisedGenerations = new ConcurrentHashMap<>();
  private final AtomicLong nextGeneration = new AtomicLong();
  private final int variant;
  private final boolean foundation;
  private final List<Id> materials;
  private volatile boolean breakable;

  public ArchitectTemporaryBlocks(SimpleAdaptation<?> owner, String journal, Consumer<BlockRef> expired) {
    this(owner, journal, ArchitectDeclarations.PLAIN, expired);
  }

  /** As the plain form, raising the registered foundation in {@code variant} where blocks are registered. */
  public ArchitectTemporaryBlocks(SimpleAdaptation<?> owner, String journal, int variant, Consumer<BlockRef> expired) {
    this(owner, journal, variant, true, List.of(TINTED_GLASS), expired);
  }

  /**
   * Raises {@code materials} (the first unless a raise names another) everywhere, never the registered foundation.
   * Keep the list stable: recovery after a restart clears only blocks of these types.
   */
  public ArchitectTemporaryBlocks(SimpleAdaptation<?> owner, String journal, List<Id> materials, Consumer<BlockRef> expired) {
    this(owner, journal, ArchitectDeclarations.PLAIN, false, materials, expired);
  }

  private ArchitectTemporaryBlocks(SimpleAdaptation<?> owner, String journal, int variant, boolean foundation,
                                   List<Id> materials, Consumer<BlockRef> expired) {
    if (materials.isEmpty()) {
      throw new IllegalArgumentException("Temporary blocks need at least one material");
    }
    this.owner = owner;
    this.journal = new TemporaryBlockJournal(owner, journal, (BlockRef block, int tag) -> recover(block));
    this.expired = expired;
    this.variant = variant;
    this.foundation = foundation;
    this.materials = List.copyOf(materials);
  }

  /**
   * Raises one block of the first material where the player may build, for {@code durationTicks}; false when nothing
   * was raised.
   */
  public boolean raise(PlayerRef player, BlockRef block, int durationTicks) {
    return raise(player, block, durationTicks, materials.get(0));
  }

  /** As {@link #raise(PlayerRef, BlockRef, int)}, placing {@code material}, which must be one of this journal's materials. */
  public boolean raise(PlayerRef player, BlockRef block, int durationTicks, Id material) {
    if (!materials.contains(material)) {
      throw new IllegalArgumentException(material + " is not a material of this journal");
    }
    Loc location = block.location();
    if (!AdaptApi.scheduler().owns(location)
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(player))) {
      return false;
    }
    if (!block.type().isAir()) {
      return false;
    }

    Loc center = location.add(0.5D, 0.5D, 0.5D);
    if ((AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, 0.5D, 0.5D))
        || hasHangingDecoration(block.world().nearbyEntities(center.position(), .5, .5, .5))) {
      return false;
    }

    if (!owner.canBlockPlace(player, location)
        || !ProtectionProbes.attemptBlockPlaceProbe(player, block)) {
      return false;
    }
    boolean held = HighSteel.owns(owner, player);
    if (foundation && !held && raiseRegistered(player, block, durationTicks)) {
      return true;
    }
    if (!AdaptApi.scheduler().owns(location)
        || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(player))
        || !block.type().isAir()
        || !journal.journal(block)) {
      return false;
    }
    boolean cleanupScheduled = false;
    Spot spot = Spot.of(block);
    long generation = nextGeneration.incrementAndGet();
    try {
      block.setType(material, false);
      hold(block);
      raisedGenerations.put(spot, generation);
      UUID raiser = held ? player.uuid() : null;
      cleanupScheduled = AdaptApi.scheduler().runAt(location, () -> expire(block, spot, generation, raiser, 0), Math.max(1, durationTicks));
      return cleanupScheduled;
    } finally {
      if (!cleanupScheduled) {
        raisedGenerations.remove(spot, generation);
        release(block);
        if (material.equals(block.type())) {
          block.setType(AIR, false);
        }
        journal.unjournal(block);
      }
    }
  }

  /**
   * The registered foundation: it removes itself, so nothing is journaled; its phase runs forming, solid, flickering
   * and fading, and the owner stands on it at once through a player surface.
   */
  private boolean raiseRegistered(PlayerRef player, BlockRef block, int durationTicks) {
    if (!ArchitectDeclarations.FOUNDATION.place(block, durationTicks)) {
      return false;
    }
    ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.VARIANT, variant);
    ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, ArchitectDeclarations.FORMING);
    Spot spot = Spot.of(block);
    long generation = nextGeneration.incrementAndGet();
    hold(block);
    raisedGenerations.put(spot, generation);
    ArchitectSurfaces.add(player, block.pos());
    Loc location = block.location();
    int ticks = Math.max(1, durationTicks);
    AdaptApi.scheduler().runAt(location, () -> phase(block, spot, generation, ArchitectDeclarations.SOLID), Math.min(4, ticks));
    AdaptApi.scheduler().runAt(location, () -> phase(block, spot, generation, ArchitectDeclarations.FLICKERING), Math.max(1, ticks - 20));
    AdaptApi.scheduler().runAt(location, () -> phase(block, spot, generation, ArchitectDeclarations.FADING), Math.max(1, ticks - 5));
    AdaptApi.scheduler().runAt(location, () -> {
      if (raisedGenerations.remove(spot, generation)) {
        release(block);
        ArchitectSurfaces.remove(player, block.pos());
        expired.accept(block);
      }
    }, ticks);
    return true;
  }

  private void phase(BlockRef block, Spot spot, long generation, int value) {
    Long current = raisedGenerations.get(spot);
    if (current != null && current == generation) {
      ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, value);
    }
  }

  private static boolean hasHangingDecoration(List<EntityRef> entities) {
    for (EntityRef entity : entities) {
      if (entity.has(EntityTrait.ITEM_FRAME) || entity.has(EntityTrait.PAINTING)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Runs when a raise's timer ends; a block taken down early and raised again since belongs to the newer raise. While
   * High Steel holds a block for {@code raiser}, the timer is checked again later instead, until the block has stood
   * {@code heldSoFar} ticks past its timer up to the cap.
   */
  private void expire(BlockRef block, Spot spot, long generation, @Nullable UUID raiser, int heldSoFar) {
    Long current = raisedGenerations.get(spot);
    if (current == null || current != generation) {
      return;
    }
    int held = HighSteel.heldTicks(owner, raiser, block, heldSoFar);
    if (held > 0 && AdaptApi.scheduler().runAt(block.location(), () -> expire(block, spot, generation, raiser, heldSoFar + held), held)) {
      return;
    }
    if (raisedGenerations.remove(spot, generation)) {
      remove(block, true);
    }
  }

  public void remove(BlockRef block, boolean renderEffects) {
    raisedGenerations.remove(Spot.of(block));
    release(block);
    WorldRef world = block.world();
    if (!world.isChunkLoaded(block.x() >> 4, block.z() >> 4)) {
      return;
    }
    if (ArchitectDeclarations.FOUNDATION.is(block)) {
      ArchitectDeclarations.FOUNDATION.remove(block);
      if (renderEffects) {
        expired.accept(block);
      }
      return;
    }
    boolean removed = materials.contains(block.type());
    if (removed) {
      block.setType(AIR, false);
    }
    journal.unjournal(block);
    if (removed && renderEffects) {
      expired.accept(block);
    }
  }

  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (activeBlocks.contains(block)) {
        AdaptApi.log().verbose(e.extending()
            ? "Cancelled Piston Extend on a temporary Architect block"
            : "Cancelled Piston Retract on a temporary Architect block");
        e.setCancelled(true);
        return;
      }
    }
  }

  public void on(BlockBreakEvent e) {
    if (activeBlocks.contains(e.block())) {
      e.setCancelled(true);
      if (breakable) {
        remove(e.block(), true);
      }
    }
  }

  /** Lets a player break a raised block: it goes away early with no drops instead of the break being refused. */
  public ArchitectTemporaryBlocks breakable(boolean breakable) {
    this.breakable = breakable;
    return this;
  }

  /** Whether this effect still holds the block at this position. */
  public boolean contains(BlockRef block) {
    return activeBlocks.contains(block);
  }

  /** Spares the temporary blocks from an explosion's block list. */
  public void spare(List<BlockRef> exploded) {
    activeBlocks.spare(exploded);
  }

  public void on(ChunkEvent event) {
    journal.on(event);
  }

  /** Clears journaled blocks left in every loaded chunk; call when the owner starts. */
  public void recoverLoadedChunks() {
    journal.recoverLoadedChunks();
  }

  /** Takes every standing block down; call when the owner stops. */
  public void clear() {
    journal.stop();
    raisedGenerations.clear();
    for (BlockRef block : activeBlocks.clear()) {
      TemporaryBlocks.release(block);
      AdaptApi.scheduler().runAt(block.location(), () -> remove(block, false));
    }
  }

  /** A block left from before a restart: taken down when it still holds one of this journal's materials. */
  private void recover(BlockRef block) {
    raisedGenerations.remove(Spot.of(block));
    release(block);
    if (materials.contains(block.type())) {
      block.setType(AIR, false);
    }
  }

  private void hold(BlockRef block) {
    activeBlocks.add(block);
    TemporaryBlocks.hold(block);
  }

  private void release(BlockRef block) {
    activeBlocks.remove(block);
    TemporaryBlocks.release(block);
  }

  private record Spot(UUID worldId, BlockPos pos) {
    private static Spot of(BlockRef block) {
      return new Spot(block.world().uid(), block.pos());
    }
  }
}
