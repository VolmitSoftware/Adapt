package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.sword.SwordsMachete;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Swords leading Axes, second ability: Machete swings chain through connected leaves into your inventory. */
public final class JunglePath extends PairAbility<JunglePath.Config> {
  private static final BlockFace[] NEIGHBOURS = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};

  public JunglePath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("jungle_leaves"));
    requires(SwordsMachete.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().leavesByLevel, level), 1);
  }

  @Handle(priority = EventPriority.LOW, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) <= 0) {
      return;
    }
    SwordsKit.MacheteSwing swing = SwordsKit.macheteSwing(e);
    if (swing != null) {
      fire(swing.player(), null, swing.center(), false, swing);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    SwordsKit.MacheteSwing swing = context(SwordsKit.MacheteSwing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> chain = chain(player, Cuttings.sphere(swing.center(), swing.radius(), 4, this::cuttable),
        byLevel(getConfig().leavesByLevel, use.level()), getConfig().reach);
    if (chain.isEmpty()) {
      return Outcome.MISSED;
    }
    Cuttings.each(player, chain, (BlockRef leaf) -> Cuttings.harvest(player, leaf, swing.sword()));
    cue(swing.center(), new FxCue(SwordsPairCues.JUNGLE_PATH, FxArgs.builder().vector("to", player.location().add(0, 1, 0).position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D));
    return Outcome.INSTANT;
  }

  private List<BlockRef> chain(PlayerRef player, List<BlockRef> seeds, int limit, double reach) {
    List<BlockRef> cut = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>(seeds);
    for (BlockRef seed : seeds) {
      seen.add(seed.pos());
    }
    double reachSquared = reach * reach;
    while (!open.isEmpty() && cut.size() < limit) {
      BlockRef leaf = open.poll();
      if (!Cuttings.mayCut(this, player, leaf)) {
        continue;
      }
      cut.add(leaf);
      for (BlockFace face : NEIGHBOURS) {
        BlockRef next = leaf.relative(face);
        if (seen.add(next.pos()) && cuttable(next) && next.center().distanceSquared(player.location()) <= reachSquared) {
          open.add(next);
        }
      }
    }
    return cut;
  }

  private boolean cuttable(BlockRef block) {
    return ItemKinds.isLeaves(block.type()) && !Mutations.farmed(block);
  }

  @ConfigDescription("Machete swings chain through connected leaves and put them in your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most leaves one swing cuts at levels 1, 2 and 3.", impact = "Higher values clear wider paths per swing.")
    int[] leavesByLevel = {8, 16, 24};
    @ConfigDoc(value = "Farthest a chained leaf may be from you, in blocks.", impact = "Higher values let a chain reach deeper into the canopy.")
    double reach = 8D;

    public Config() {
      cooldownMillisByLevel = new long[]{1_500L, 1_250L, 1_000L};
    }
  }
}
