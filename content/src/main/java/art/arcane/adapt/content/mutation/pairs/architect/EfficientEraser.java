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
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;

/**
 * Architect leading Enchanting, third ability: Mason's Eraser with an Efficiency tool takes back several of your
 * placements at once, the block you hit and the matching placements touching it.
 */
public final class EfficientEraser extends PairAbility<EfficientEraser.Config> {
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private final PlacedBlocks placed = new PlacedBlocks(512);

  public EfficientEraser(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    requires(ArchitectDemolition.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, byLevel(getConfig().efficiencyByLevel, level), 2);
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
    ItemRef tool = player.inventory().mainHand();
    int level = getActiveLevel(player);
    if (placed.isEmpty() || level <= 0 || tool == null || tool.enchantmentLevel(EFFICIENCY) < byLevel(getConfig().efficiencyByLevel, level)
        || !placed.placedBy(e.block(), player.uuid(), getConfig().windowMillis)) {
      return;
    }
    ArchitectDemolition eraser = owned(ArchitectDemolition.ID, ArchitectDemolition.class);
    if (eraser == null || Parents.level(eraser, player) <= 0) {
      return;
    }
    List<BlockRef> extra = placed.connected(e.block(), player.uuid(), getConfig().windowMillis,
        byLevel(getConfig().blocksByLevel, level) - 1);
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
      cue(block.center(), FxCue.of(ArchitectDeclarations.Cues.GLYPH_STREAM), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 3, 0.3D));
    });
    return taken > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Mason's Eraser with an Efficiency tool takes your touching placements at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks one hit takes, the one you hit included, at levels 1, 2 and 3.", impact = "Higher values clear more at once.")
    int[] blocksByLevel = {3, 5, 9};
    @ConfigDoc(value = "Efficiency level the tool needs at levels 1, 2 and 3.", impact = "Higher values need better tools.")
    int[] efficiencyByLevel = {1, 2, 3};
    @ConfigDoc(value = "How long a placement can be erased this way, in milliseconds.", impact = "Higher values let older placements come down.")
    long windowMillis = 60_000L;
  }
}
