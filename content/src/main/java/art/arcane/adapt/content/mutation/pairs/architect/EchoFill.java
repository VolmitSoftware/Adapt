package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectMarks;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;

/**
 * Architect leading Chronos, third ability: a Builder's Wand fill echoes, as Temporal Echo repeats a shot. A couple of
 * seconds later the same fill runs again one layer further out, paid from your inventory.
 */
public final class EchoFill extends PairAbility<EchoFill.Config> {
  private static final String CHANNEL = "architect/echo_fill";
  public EchoFill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().layersByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    PlayerRef player = e.player();
    if (e.against() == null || getActiveLevel(player) <= 0 || !WandFace.armed(player)) {
      return;
    }
    BlockFace side = side(e.against(), e.block());
    if (side != null && e.against().type().equals(e.block().type())) {
      fire(player, null, e.block().center(), false, new Fill(e.against(), side, e.itemInHand().copyWithAmount(1)));
    }
  }

  /** The face a wand fill ran on and one unit of what it laid. */
  record Fill(BlockRef against, BlockFace side, ItemRef unit) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Fill fill = context(Fill.class);
    PlayerRef player = use.player();
    BlockStateRef state = fill == null ? null : ArchitectBuilds.placedState(fill.unit());
    if (state == null) {
      return Outcome.MISSED;
    }
    int reach = WandFace.reach(player);
    int most = (reach * 2 + 1) * (reach * 2 + 1);
    List<BlockRef> face = WandFace.around(fill.against(), fill.side(), reach, most, WandFace.sameType(fill.against().type()));
    int layers = byLevel(getConfig().layersByLevel, use.level());
    int every = (int) (getConfig().layerDelayMillis / 50L);
    if (ArchitectMarks.renders(player)) {
      for (int layer = 1; layer <= layers; layer++) {
        int wait = Math.max(1, layer * every);
        for (BlockRef source : face) {
          BlockRef spot = source.relative(fill.side(), layer + 1);
          if (spot.isAir()) {
            ArchitectMarks.ghost(player, CHANNEL, ArchitectMarks.key(spot), spot.location(), state, ArchitectMarks.GHOST,
                wait);
          }
        }
      }
    }
    for (int layer = 1; layer <= layers; layer++) {
      int depth = layer + 1;
      AdaptApi.scheduler().runEntity(player, () -> echo(player, face, fill, state, depth), Math.max(1, layer * every));
    }
    return Outcome.INSTANT;
  }

  private void echo(PlayerRef player, List<BlockRef> face, Fill fill, BlockStateRef state, int depth) {
    if (!player.isOnline()) {
      return;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(16);
    int planned = 0;
    for (BlockRef source : face) {
      BlockRef spot = source.relative(fill.side(), depth);
      if (spot.isAir() || spot.isReplaceable()) {
        batch.place(spot, state, fill.unit());
        planned++;
      }
    }
    if (planned > 0 && BuildBatches.start(batch.build())) {
      cue(fill.against().relative(fill.side(), depth).center(), FxCue.of(ArchitectDeclarations.Cues.FILL_WAVE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> fallback
          .burst(Particles.REVERSE_PORTAL, 10, 0.6D));
    }
  }

  private static BlockFace side(BlockRef from, BlockRef to) {
    for (BlockFace face : BlockFace.values()) {
      if (from.relative(face).equals(to)) {
        return face;
      }
    }
    return null;
  }

  @ConfigDescription("A Builder's Wand fill runs again a layer further out, a few seconds later.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Echo layers after each fill at levels 1, 2 and 3.", impact = "Higher values build thicker walls from one fill.")
    int[] layersByLevel = {1, 2, 3};
    @ConfigDoc(value = "Time between echo layers, in milliseconds.", impact = "Lower values echo sooner.")
    long layerDelayMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{4_000L, 4_000L, 4_000L};
    }
  }
}
