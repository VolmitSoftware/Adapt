package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Architect leading Chronos, first ability: blocks you placed remember themselves for a while. One broken by an
 * explosion, fire or another player comes back after a delay at no cost, up to a number per blast.
 */
public final class BuildMemory extends PairAbility<BuildMemory.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(1024);

  public BuildMemory(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lodestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rememberMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().delayMillisByLevel, level), 0), 2);
    statLore(v, byLevel(getConfig().blocksPerBlastByLevel, level), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    placed.forget(e.block());
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExplodeEvent e) {
    blasted(e.blocks());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockExplodeEvent e) {
    blasted(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBurnEvent e) {
    lost(List.of(e.block()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlacedBlocks.Placement placement = placed.at(e.block());
    if (placement == null) {
      return;
    }
    if (!e.dropItems() || placement.owner().equals(e.player().uuid())) {
      placed.forget(e.block());
    } else if (!lost(List.of(e.block())).isEmpty()) {
      e.setDropItems(false);
      e.setExperience(0);
    }
  }

  /** Blocks a blast will restore are taken out of it and cleared without drops, so the blast cannot copy them. */
  private void blasted(List<BlockRef> blocks) {
    for (BlockRef block : lost(blocks)) {
      blocks.remove(block);
      block.setType(Id.minecraft("air"), false);
    }
  }

  /** One restore: the blocks as they were and when the owner first placed them. */
  record Restore(List<BlockRef> blocks, List<BlockStateRef> states, List<Long> placedAt) {
  }

  /** Queues the remembered blocks among {@code blocks} for restoring and returns them. */
  private List<BlockRef> lost(List<BlockRef> blocks) {
    List<BlockRef> kept = new ArrayList<>();
    if (placed.isEmpty() || blocks.isEmpty()) {
      return kept;
    }
    Map<UUID, Restore> byOwner = new HashMap<>();
    long now = System.currentTimeMillis();
    for (BlockRef block : blocks) {
      PlacedBlocks.Placement placement = placed.at(block);
      if (placement == null) {
        continue;
      }
      if (Erasing.keeps(block)) {
        placed.forget(block);
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(placement.owner());
      int level = owner == null ? 0 : getActiveLevel(owner);
      placed.forget(block);
      if (level <= 0 || !placement.placedWithin(now, byLevel(getConfig().rememberMillisByLevel, level))) {
        continue;
      }
      Restore restore = byOwner.computeIfAbsent(owner.uuid(), (UUID id) -> new Restore(new ArrayList<>(), new ArrayList<>(), new ArrayList<>()));
      if (restore.blocks().size() < byLevel(getConfig().blocksPerBlastByLevel, level)) {
        restore.blocks().add(block);
        restore.states().add(block.state());
        restore.placedAt().add(placement.atMillis());
      }
    }
    for (Map.Entry<UUID, Restore> entry : byOwner.entrySet()) {
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      if (owner != null && !entry.getValue().blocks().isEmpty()
          && fire(owner, null, entry.getValue().blocks().getFirst().center(), false, entry.getValue())) {
        kept.addAll(entry.getValue().blocks());
      }
    }
    return kept;
  }

  /** Ticks the refill outline shows before the block comes back. */
  private static final int OUTLINE_LEAD_TICKS = 16;

  @Override
  public Outcome run(BlockUse use) {
    Restore restore = context(Restore.class);
    if (restore == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int ticks = Math.max(1, (int) (byLevel(getConfig().delayMillisByLevel, use.level()) / 50L));
    int lead = Math.min(OUTLINE_LEAD_TICKS, ticks - 1);
    for (int index = 0; index < restore.blocks().size(); index++) {
      BlockRef block = restore.blocks().get(index);
      BlockStateRef state = restore.states().get(index);
      long placedAt = restore.placedAt().get(index);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (block.isAir() || block.isReplaceable()) {
          cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.GHOST_REFILL), FxPriority.AMBIENT, FxKind.AESTHETIC, owner,
              (FxEmitter fallback) -> fallback.burst(Particles.REVERSE_PORTAL, 4, 0.3D));
        }
      }, ticks - lead);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if ((block.isAir() || block.isReplaceable()) && canBlockPlace(owner, block.location())
            && ProtectionProbes.attemptBlockPlaceProbe(owner, block)) {
          block.setState(state, true);
          placed.record(owner.uuid(), block, placedAt);
        }
      }, ticks);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Your placed blocks broken by blasts, fire or other players come back after a delay.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a placed block is remembered at levels 1, 2 and 3, in milliseconds.", impact = "Higher values protect older builds.")
    long[] rememberMillisByLevel = {300_000L, 600_000L, 900_000L};
    @ConfigDoc(value = "Delay before a lost block comes back at levels 1, 2 and 3, in milliseconds.", impact = "Lower values repair sooner.")
    long[] delayMillisByLevel = {30_000L, 20_000L, 15_000L};
    @ConfigDoc(value = "Most blocks one blast restores at levels 1, 2 and 3.", impact = "Higher values repair bigger holes.")
    int[] blocksPerBlastByLevel = {16, 32, 64};
  }
}
