package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import java.util.ArrayList;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Excavation, second ability: erasing one of your placed blocks with Mason's Eraser also takes the
 * matching placed blocks touching it, the way Tunneler takes the cells around a dug block.
 */
public final class WideEraser extends PairAbility<WideEraser.Config> {
  private final PlacedBlocks placed = new PlacedBlocks(512);

  public WideEraser(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_shovel"));
    requires(ArchitectDemolition.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().extraBlocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    placed.forget(e.block());
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (placed.isEmpty() || getActiveLevel(player) <= 0 || !placed.placedBy(e.block(), player.uuid(), getConfig().windowMillis)) {
      return;
    }
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser == null || Parents.level(eraser, player) <= 0) {
      return;
    }
    List<BlockRef> extra = placed.connected(e.block(), player.uuid(), getConfig().windowMillis,
        byLevel(getConfig().extraBlocksByLevel, getActiveLevel(player)));
    placed.forget(e.block());
    if (!extra.isEmpty()) {
      fire(player, null, e.block().center(), false, new Extra(extra));
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  private record Extra(List<BlockRef> blocks) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Extra extra = context(Extra.class);
    PlayerRef player = use.player();
    if (extra == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> erased = new ArrayList<>();
    for (BlockRef block : extra.blocks()) {
      if (canBlockBreak(player, block.location())) {
        erased.add(block);
      }
    }
    int taken = erased.size();
    Waves.erase(player, erased, placed, block -> {
      if (!player.isOnline() || !canBlockBreak(player, block.location()) || !Erasing.erase(player, block)) {
        return;
      }
      placed.forget(block);
      cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.ERASE_SCRAPE), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.SCRAPE, 3, 0.3D));
    });
    if (taken == 0) {
      return Outcome.MISSED;
    }
    fx(use.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.BLOCK_STONE_BREAK, 0.6F, 1.2F);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mason's Eraser also takes your matching placed blocks touching the one you erase.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra touching blocks taken per erase at levels 1, 2 and 3.", impact = "Higher values clear more at once.")
    int[] extraBlocksByLevel = {2, 4, 8};
    @ConfigDoc(value = "How long a placement can be erased this way, in milliseconds.", impact = "Higher values let older placements come down.")
    long windowMillis = 60_000L;
  }
}
