package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemTarget;
import art.arcane.adapt.content.golem.GolemTask;
import art.arcane.adapt.content.golem.GolemTaskBoard;
import art.arcane.adapt.content.golem.GolemTaskBoards;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Nether, second ability: your Breaker golems clear Nether rock faster in the Nether. Walking and
 * pickups take most of a Breaker's time, so a shorter swing barely shows; instead each block one breaks there banks a
 * share of one more break, and each whole one brings down the nearest basalt, blackstone or netherrack its node lists.
 */
public final class BasaltBreakers extends PairAbility<BasaltBreakers.Config> {
  private static final Set<Id> NETHER_ROCK = Set.of(Id.minecraft("basalt"), Id.minecraft("blackstone"),
      Id.minecraft("netherrack"));
  private static final Id PICKAXE = Id.minecraft("iron_pickaxe");
  private final Map<UUID, Double> banked = new ConcurrentHashMap<>();

  public BasaltBreakers(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("basalt"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Override
  public void unregister() {
    banked.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    WorldRef world = e.at().world();
    if (GolemWork.BREAK.equals(e.task().type()) && Golems.runs(e.golem(), GolemCoreType.BREAKER) && world != null
        && world.environment() == Environment.NETHER && getActiveLevel(e.owner()) > 0) {
      fire(e.owner(), null, e.at(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemTaskDoneEvent done = context(GolemTaskDoneEvent.class);
    if (done == null) {
      return Outcome.MISSED;
    }
    UUID golem = done.golem().id();
    double credit = banked.getOrDefault(golem, 0D) + byLevel(getConfig().fasterByLevel, use.level());
    if (credit >= 1D && breakNextRock(use.player(), done)) {
      banked.put(golem, credit - 1D);
      return Outcome.INSTANT;
    }
    banked.put(golem, Math.min(1D, credit));
    return Outcome.MISSED;
  }

  /** Breaks the nearest Nether rock that is an open task of the finished task's node, in reach of the golem. */
  private boolean breakNextRock(PlayerRef owner, GolemTaskDoneEvent done) {
    NodeKey node = done.task().node().orElse(null);
    GolemTaskBoard board = node == null ? null
        : GolemancyRuntime.boards().map((GolemTaskBoards boards) -> boards.board(node.world())).orElse(null);
    Loc at = done.at();
    WorldRef world = at.world();
    if (board == null || world == null) {
      return false;
    }
    long now = System.currentTimeMillis();
    double nearestSquared = getConfig().reach * getConfig().reach;
    GolemTask next = null;
    BlockRef rock = null;
    for (GolemTask task : board.tasks(node)) {
      if (!GolemWork.BREAK.equals(task.type()) || task.isClosed() || task.holder(now).isPresent()) {
        continue;
      }
      GolemTarget target = task.target();
      BlockRef block = world.blockAt(target.blockX(), target.blockY(), target.blockZ());
      double distanceSquared = block.center().distanceSquared(at);
      if (distanceSquared <= nearestSquared && NETHER_ROCK.contains(block.type())) {
        nearestSquared = distanceSquared;
        next = task;
        rock = block;
      }
    }
    if (next == null) {
      return false;
    }
    BlockStateRef broken = rock.state();
    List<ItemRef> drops = GolemWork.breakFor(this, owner, rock, AdaptApi.platform().host().items().create(PICKAXE));
    if (!rock.isAir()) {
      return false;
    }
    board.withdraw(next);
    GolemWork.deliver(done.golem(), drops);
    fx(rock.center(), FxPriority.AMBIENT, FxKind.AESTHETIC, owner)
        .sound(broken.breakSound(), 0.8F, 0.9F)
        .particle(Particles.blockCrack(broken), 12, 0D, 0D, 0D, 0.25D, 0.05D);
    return true;
  }

  @ConfigDescription("Your Breaker golems break basalt, blackstone and netherrack faster in the Nether.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster Breakers clear Nether rock in the Nether at levels 1, 2 and 3: each block they break there banks this share of one more basalt, blackstone or netherrack break. 0.25 is 25% faster.", impact = "Higher values clear Nether rock faster.")
    double[] fasterByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "How far from the golem a banked break reaches, in blocks.", impact = "Higher values let it bring down rock farther away.")
    double reach = 3D;
  }
}
