package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosAberrantTouch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRoot;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Excavation leading Chronos, second ability: mobs Earth Mover throws come down rooted in place. */
public final class RootedLaunch extends PairAbility<RootedLaunch.Config> {
  private Subscription waveHook = Subscription.NONE;

  private final Launches launches = new Launches();

  public RootedLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobweb"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    waveHook = launches.follow(this);
  }

  @Override
  public void unregister() {
    waveHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    int rootTicks = byLevel(getConfig().rootTicksByLevel, use.level());
    int checks = Math.max(1, getConfig().maxFallTicks / Math.max(1, getConfig().checkTicks));
    AtomicInteger left = new AtomicInteger(checks);
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    handle.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      if (!target.isValid() || target.isDead() || left.decrementAndGet() < 0) {
        cancel(handle);
        return;
      }
      if (target.isOnGround()) {
        TimePort time = TimePort.current();
        if (time.entitiesAvailable() && time.scale(target, 0D, rootTicks)) {
          ExcavationFidelity.cue(this, target, "rooted_launch", FxArgs.builder().integer("ticks", rootTicks).build(),
              FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
              });
        } else {
          ChronosRoot.root(target, rootTicks, getConfig().slownessAmplifier);
          ChronosAberrantTouch.rootFx(this, target);
        }
        cancel(handle);
      }
    }, getConfig().checkTicks, getConfig().checkTicks, null));
    return Outcome.INSTANT;
  }

  private static void cancel(AtomicReference<TaskHandle> handle) {
    TaskHandle task = handle.get();
    if (task != null) {
      task.cancel();
    }
  }

  @ConfigDescription("Mobs Earth Mover throws are rooted in place when they land.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Root length on landing at levels 1, 2 and 3, in ticks.", impact = "Higher values hold landed mobs longer.")
    int[] rootTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Slowness amplifier of the root.", impact = "Higher values hold the mob more firmly.")
    int slownessAmplifier = 6;
    @ConfigDoc(value = "Ticks between checks for the thrown mob touching the ground.", impact = "Lower values root closer to the landing at a small cost.")
    int checkTicks = 2;
    @ConfigDoc(value = "Most ticks to wait for a thrown mob to land before giving up.", impact = "Higher values still root mobs thrown off ledges.")
    int maxFallTicks = 60;
  }
}
