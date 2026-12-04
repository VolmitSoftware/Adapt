package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Chronos, second ability: your Shadow Decoy walks back along the path you took in the last few
 * seconds, as Rewind would replay it, so the hunters follow it away from you.
 */
public final class RetracingDecoy extends PairAbility<RetracingDecoy.Config> {
  private final DecoyWatch watch = new DecoyWatch();
  private Subscription decoyKey = Subscription.NONE;
  private final Map<UUID, Deque<Mark>> paths = new ConcurrentHashMap<>();

  public RetracingDecoy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(PhantomDecoy.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().replayMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.to() == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Deque<Mark> path = paths.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (path) {
      Mark last = path.peekLast();
      if (last != null && now - last.at() < getConfig().sampleMillis) {
        return;
      }
      path.addLast(new Mark(e.to(), now));
      long keep = now - byLevel(getConfig().replayMillisByLevel, getMaxLevel());
      while (!path.isEmpty() && path.peekFirst().at() < keep) {
        path.removeFirst();
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    spotted(e.player());
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = DecoyWatch.onKey(this, this::spotted);
  }

  private void spotted(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    EntityRef decoy = watch.spawned(player);
    if (decoy != null) {
      fire(player, null, decoy.location(), false, decoy);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    watch.forget(e.player().uuid());
    paths.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityRef decoy = context(EntityRef.class);
    PlayerRef player = use.player();
    List<Loc> route = route(player, byLevel(getConfig().replayMillisByLevel, use.level()));
    if (decoy == null || route.isEmpty()) {
      return Outcome.MISSED;
    }
    step(player, decoy, route, 0);
    return Outcome.lasting(decoy, route.size() * getConfig().stepTicks);
  }

  /** The recorded positions from newest to oldest within {@code millis}, so the decoy walks back the way you came. */
  private List<Loc> route(PlayerRef player, long millis) {
    Deque<Mark> path = paths.get(player.uuid());
    List<Loc> route = new ArrayList<>();
    if (path == null) {
      return route;
    }
    long since = System.currentTimeMillis() - millis;
    synchronized (path) {
      for (Iterator<Mark> back = path.descendingIterator(); back.hasNext(); ) {
        Mark mark = back.next();
        if (mark.at() < since) {
          break;
        }
        if (mark.where().sameWorld(player.location())) {
          route.add(mark.where());
        }
      }
    }
    return route;
  }

  private void step(PlayerRef player, EntityRef decoy, List<Loc> route, int index) {
    EntityRef standing = StealthKit.decoy(player);
    if (index >= route.size() || !decoy.isValid() || standing == null || !standing.uuid().equals(decoy.uuid())) {
      return;
    }
    Loc to = route.get(index);
    if (StealthKit.registeredDecoy(decoy) && decoy instanceof MobRef walker) {
      walker.pathTo(to, 1D);
    } else {
      decoy.teleport(to, TeleportCause.PLUGIN);
    }
    if (index % 4 == 0) {
      cue(to.add(0, 0.2D, 0), FxCue.of(StealthDeclarations.cue("rewind_trail")), FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.burst(Particles.REVERSE_PORTAL, 2, 0.2D));
    }
    AdaptApi.scheduler().runEntity(decoy, () -> step(player, decoy, route, index + 1), getConfig().stepTicks);
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    watch.clear();
    paths.clear();
    super.unregister();
  }

  private record Mark(Loc where, long at) {
  }

  @ConfigDescription("Your decoy walks back along the path you took in the last few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much of your recent path the decoy replays at levels 1, 2 and 3, in milliseconds.", impact = "Higher values lead hunters farther away.")
    long[] replayMillisByLevel = {2_000L, 3_000L, 4_000L};
    @ConfigDoc(value = "Time between two recorded points of your path, in milliseconds.", impact = "Lower values follow your path more closely but keep more points.")
    long sampleMillis = 250L;
    @ConfigDoc(value = "Ticks the decoy spends on each recorded point.", impact = "Lower values make the decoy walk faster.")
    int stepTicks = 5;
  }
}
