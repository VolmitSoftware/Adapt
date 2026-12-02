package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Unarmed leading Axes, first ability: punching the base of a natural tree fells it as Timberfall does, a few logs a
 * punch, straight into your inventory.
 */
public final class KnuckleFelling extends PairAbility<KnuckleFelling.Config> {
  private static final Id AIR = Id.minecraft("air");

  public KnuckleFelling(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().logsPerPunchByLevel, level), 1);
    statLore(v, byLevel(getConfig().treeSizeByLevel, level), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || ItemKinds.isItem(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !ItemKinds.isLog(block.type()) || ItemKinds.isLog(block.relative(BlockFace.DOWN).type())) {
      return;
    }
    fire(player, null, block.center(), Mutations.farmed(block), block);
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef base = context(BlockRef.class);
    PlayerRef player = use.player();
    if (base == null || !ItemKinds.isLog(base.type())) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().treeSizeByLevel, use.level());
    List<BlockRef> tree = tree(base, most + 1);
    if (tree.isEmpty() || tree.size() > most) {
      return Outcome.MISSED;
    }
    tree.sort(Comparator.comparingInt((BlockRef log) -> -log.y()));
    List<BlockRef> taken = new ArrayList<>();
    for (BlockRef log : tree) {
      if (taken.size() >= byLevel(getConfig().logsPerPunchByLevel, use.level())) {
        break;
      }
      if (!Mutations.farmed(log) && canBlockBreak(player, log.location())) {
        taken.add(log);
      }
    }
    if (!UnarmedFx.breakWave(player, taken, (BlockRef log) -> take(player, log, true))) {
      for (BlockRef log : taken) {
        take(player, log, false);
      }
    }
    return taken.isEmpty() ? Outcome.MISSED : Outcome.INSTANT;
  }

  private void take(PlayerRef player, BlockRef log, boolean flies) {
    ItemRef item = AdaptApi.platform().host().items().create(log.type(), 1);
    if (!flies || !UnarmedFx.flyIn(item, log.center(), player)) {
      fx(log.center(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
          .particle(Particles.blockCrack(log.state()), 6, 0.3D, 0.3D, 0.3D, 0.1D, 0D);
    }
    log.setType(AIR, true);
    for (ItemRef rest : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), rest);
    }
  }

  /** The logs joined to {@code base}, faces and edges, up to {@code limit}. */
  private static List<BlockRef> tree(BlockRef base, int limit) {
    List<BlockRef> logs = new ArrayList<>();
    Set<BlockPos> seen = new HashSet<>();
    Deque<BlockRef> open = new ArrayDeque<>();
    open.add(base);
    seen.add(base.pos());
    while (!open.isEmpty() && logs.size() < limit) {
      BlockRef log = open.poll();
      logs.add(log);
      for (int dx = -1; dx <= 1; dx++) {
        for (int dy = 0; dy <= 1; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            BlockRef near = log.relative(dx, dy, dz);
            if (seen.add(near.pos()) && ItemKinds.isLog(near.type())) {
              open.add(near);
            }
          }
        }
      }
    }
    return logs;
  }

  @ConfigDescription("Punching the base of a natural tree fells it a few logs a punch, into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Logs one punch takes at levels 1, 2 and 3.", impact = "Higher values fell trees faster.")
    int[] logsPerPunchByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most logs a tree may have to be felled at levels 1, 2 and 3.", impact = "Higher values fell bigger trees.")
    int[] treeSizeByLevel = {16, 32, 48};
  }
}
