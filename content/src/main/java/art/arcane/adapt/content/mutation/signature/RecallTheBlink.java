package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.adaptation.chronos.ChronosSoundFX;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Rift, first ability: shortly after a pearl, chorus fruit or blink, the clock gesture takes you
 * back to where you left, with at least the health you had there. Never into a place you may not enter.
 */
public final class RecallTheBlink extends Signature<RecallTheBlink.Config> {
  private Subscription triggerHook = Subscription.NONE;
  private final Map<UUID, Departure> departures = new ConcurrentHashMap<>();
  private final Map<UUID, Snap> snapping = new ConcurrentHashMap<>();
  private final ChronosServerSnap snap = new ChronosServerSnap(this::snapped);

  public RecallTheBlink(MutationSlot slot) {
    super(slot);
    setLocalizationKey(PairMessages.signatureKey(slot));
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("ender_pearl"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(windowMillis(level), 0), 1);
  }

  @Override
  public long cooldownMillis(int level) {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.from() != null && RiftTeleports.byRift(e) && level > 0) {
      Loc from = RiftTeleports.departure(e);
      departures.put(player.uuid(), new Departure(from, player.health(), System.currentTimeMillis()));
      ChronosFidelity.accent(this, from, ChronosCues.RECALL_BLINK, FxArgs.builder()
          .number("ticks", windowMillis(level) / 50D).build(), player);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    triggerHook = ChronosRewind.PRESSES.takeover(this, this::triggered);
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (SignatureKit.clockSwap(e) && departures.containsKey(player.uuid())
        && getActiveLevel(player) > 0) {
      SignatureKit.settle(e, fire(player, null, player.location(), false));
    }
  }

  private boolean triggered(PlayerRef player) {
    return departures.containsKey(player.uuid()) && getActiveLevel(player) > 0
        && SignatureKit.taken(player, fire(player, null, player.location(), false));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    departures.remove(e.player().uuid());
    snapping.remove(e.player().uuid());
    snap.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    departures.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Departure departure = departures.get(player.uuid());
    if (departure == null || System.currentTimeMillis() - departure.at() > windowMillis(use.level())) {
      departures.remove(player.uuid());
      return Outcome.MISSED;
    }
    Loc back = departure.from();
    if (!back.sameWorld(player.location()) || !canInteract(player, back) || !checkRegion(player, back)) {
      ChronosSoundFX.playClockReject(this, player);
      SignatureKit.refuse(player);
      return Outcome.MISSED;
    }
    departures.remove(player.uuid(), departure);
    Loc left = player.location();
    if (snap.snap(player, back)) {
      snapping.put(player.uuid(), new Snap(departure, left, back));
      return Outcome.INSTANT;
    }
    CompletableFuture<Boolean> teleport;
    try {
      teleport = player.teleport(back, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("RecallTheBlink failed", error);
      return Outcome.MISSED;
    }
    teleport.whenComplete((Boolean landed, Throwable failure) -> AdaptApi.scheduler().runEntity(player, () -> {
      if (failure != null || !Boolean.TRUE.equals(landed) || !player.isOnline() || player.isDead()) {
        return;
      }
      player.setHealth(Math.min(player.maxHealth(), Math.max(player.health(), departure.health())));
      ChronosRewind.departFx(this, player, left, back);
      ChronosRewind.arriveFx(this, player);
      ChronosSoundFX.playRewindFinish(this, player);
    }));
    return Outcome.INSTANT;
  }

  long windowMillis(int level) {
    return (long) (PairAbility.scaled(level, getMaxLevel(), getConfig().windowSecondsAtFirstLevel,
        getConfig().windowSecondsAtTopLevel) * 1000D);
  }

  /** The predicted snap reached the departure point: restore health and play the arrival. */
  private void snapped(PlayerRef player, MotionResult result) {
    Snap trip = snapping.remove(player.uuid());
    if (trip == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || player.isDead()) {
        return;
      }
      player.teleport(player.location(), TeleportCause.PLUGIN);
      player.setHealth(Math.min(player.maxHealth(), Math.max(player.health(), trip.departure().health())));
      ChronosRewind.departFx(this, player, trip.left(), trip.back());
      ChronosRewind.arriveFx(this, player);
      ChronosSoundFX.playRewindFinish(this, player);
    });
  }

  private record Snap(Departure departure, Loc left, Loc back) {
  }

  private record Departure(Loc from, double health, long at) {
  }

  @ConfigDescription("Shortly after a rift teleport, the clock gesture takes you back to where you left.")
  public static class Config extends Signature.Config {
    @ConfigDoc(value = "Seconds after a rift teleport you can still go back, at level 1.", impact = "Higher values give more time to decide.")
    double windowSecondsAtFirstLevel = 3;
    @ConfigDoc(value = "Seconds after a rift teleport you can still go back, at the top level.", impact = "Higher values give more time to decide.")
    double windowSecondsAtTopLevel = 5;
    @ConfigDoc(value = "Cooldown after a recall, in milliseconds.", impact = "Higher values make recalls rarer.")
    long cooldownMillis = 30_000L;
  }
}
