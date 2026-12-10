package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRestoration;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.adaptation.chronos.ChronosTime;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Golemancy, first ability: the clock gesture near your golems runs every one of them within reach
 * at triple speed for a while, paid with time stored in a Time in a Bottle.
 */
public final class Overclock extends Signature<Overclock.Config> {
  private Subscription triggerHook = Subscription.NONE;
  private final Map<UUID, Clocked> clocked = new ConcurrentHashMap<>();
  private final GolemWorkSpeed.Source speed = new GolemWorkSpeed.Source() {
    @Override
    public String id() {
      return getId().toString();
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      Clocked run = clocked.get(handle.owner());
      if (run == null || !run.golems().contains(handle.id())) {
        return 1D;
      }
      if (System.currentTimeMillis() >= run.until()) {
        clocked.remove(handle.owner(), run);
        return 1D;
      }
      return 1D / Math.max(1D, getConfig().speedMultiplier);
    }
  };

  public Overclock(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("repeater"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    GolemWorkSpeed.register(speed);
    triggerHook = ChronosRewind.PRESSES.takeover(this, this::triggered);
  }

  @Override
  public void unregister() {
    GolemWorkSpeed.unregister(speed);
    triggerHook.cancel();
    clocked.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().speedMultiplier, 0) + "x", 1);
    statLore(v, Format.duration(durationMillis(level), 0), 2);
    statLore(v, Format.f(getConfig().bottleSeconds, 0) + "s", 3);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (SignatureKit.clockSwap(e) && getActiveLevel(player) > 0) {
      SignatureKit.settle(e, fire(player, null, player.location(), false));
    }
  }

  private boolean triggered(PlayerRef player) {
    return getActiveLevel(player) > 0 && SignatureKit.taken(player, fire(player, null, player.location(), false));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    clocked.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Set<UUID> golems = golemsNear(player, player.location(), getConfig().golemRadius);
    if (golems.isEmpty() || !ChronosRestoration.spendCharge(player.inventory(), getConfig().bottleSeconds)) {
      HudStatus.show(player, golems.isEmpty()
          ? Text.key(PairMessages.signatureKey(getSlot()) + ".no_golems").resolve(player)
          : Text.key(PairMessages.signatureKey(getSlot()) + ".no_time")
              .with("seconds", Format.f(getConfig().bottleSeconds, 0)).resolve(player));
      ChronosSoundFX.playClockReject(this, player);
      SignatureKit.refuse(player);
      return Outcome.MISSED;
    }
    long millis = durationMillis(use.level());
    clocked.put(player.uuid(), new Clocked(System.currentTimeMillis() + millis, Set.copyOf(golems)));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(ChronosCues.OVERCLOCK), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx.particle(Particles.ELECTRIC_SPARK, 16, 0.5D, 0.6D, 0.5D, 0.1D, 0D));
    hasten(player, golems, (int) (millis / 50L));
    return Outcome.lasting(player, (int) (millis / 50L));
  }

  /** Where entity ticks scale, each clocked golem really runs at the overclocked pace, walk and swing included. */
  private void hasten(PlayerRef owner, Set<UUID> golems, int ticks) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty() || !ChronosTime.real()) {
      return;
    }
    double factor = Math.max(1D, getConfig().speedMultiplier);
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (golem != null && golems.contains(handle.id())
          && AdaptApi.scheduler().runEntity(golem, () -> ChronosFidelity.hasten(golem, factor, ticks))) {
        ring(owner, golem, ticks);
      }
    }
  }

  /** The clock ring over a clocked golem, held for as long as it runs fast. */
  private void ring(PlayerRef owner, MobRef golem, int ticks) {
    FxAttach ring = Fx.attach(this, golem, FxCue.of(ChronosCues.OVERCLOCK_GOLEM), FxKind.AESTHETIC, owner);
    if (!ring.active()) {
      ChronosFidelity.accent(this, golem, ChronosCues.OVERCLOCK, FxArgs.EMPTY, owner);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(golem, ring::end, Math.max(1L, ticks), ring::end)) {
      ring.end();
    }
  }

  private static Set<UUID> golemsNear(PlayerRef owner, Loc center, double radius) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    Set<UUID> near = new HashSet<>();
    if (registry.isEmpty()) {
      return near;
    }
    double limit = radius * radius;
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (handle.isRetired() || handle.isDormant() || golem == null || !golem.isValid()) {
        continue;
      }
      Loc at = golem.location();
      if (at.sameWorld(center) && at.distanceSquared(center) <= limit) {
        near.add(handle.id());
      }
    }
    return near;
  }

  long durationMillis(int level) {
    return (long) (PairAbility.scaled(level, getMaxLevel(), getConfig().secondsAtFirstLevel,
        getConfig().secondsAtTopLevel) * 1000D);
  }

  private record Clocked(long until, Set<UUID> golems) {
  }

  @ConfigDescription("Your golems nearby work at triple speed for a while, paid with stored bottle time.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "How many times faster overclocked golems work.", impact = "Higher values make golems act sooner.")
    double speedMultiplier = 3;
    @ConfigDoc(value = "How long golems stay overclocked at level 1, in seconds.", impact = "Higher values keep golems fast longer.")
    double secondsAtFirstLevel = 10;
    @ConfigDoc(value = "How long golems stay overclocked at the top level, in seconds.", impact = "Higher values keep golems fast longer.")
    double secondsAtTopLevel = 20;
    @ConfigDoc(value = "How far from you a golem may be to be overclocked, in blocks.", impact = "Higher values reach golems farther away.")
    double golemRadius = 16;
    @ConfigDoc(value = "Stored chrono bottle seconds one overclock costs.", impact = "Higher values drain bottles faster.")
    double bottleSeconds = 60;
    @ConfigDoc(value = "Cooldown after an overclock, in milliseconds.", impact = "Higher values make overclocks rarer.")
    long cooldownMillis = 180_000L;
  }
}
