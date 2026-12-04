package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosRecallHistory;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos abilities that ride on a recall. Holding a Chronos ability mutates the Chronos line, so the recall is Second
 * Chance's rewind, which has no hook of its own: it is read around the sneak swap and the killing blow that cast it,
 * as the death save charge going from ready before them to spent after them.
 *
 * @param <C> the ability's config
 */
public abstract class RecallKit<C extends PairAbility.Config> extends PairAbility<C> {
  private Subscription triggerHook = Subscription.NONE;
  public static final Id CLOCK = Id.minecraft("clock");
  private static final long LANDING_TICKS = 2L;
  private final Map<UUID, Ready> ready = new ConcurrentHashMap<>();

  protected RecallKit(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(SecondChance.ID);
  }

  /** Where the player stood when the recall began, the mark it takes them to, and when each was. */
  public record Recall(Loc departure, Loc mark, long castAt, long markAt) {
    /** True when {@code at} falls between the mark and the cast. */
    public boolean rewound(long at) {
      return at >= markAt && at <= castAt;
    }
  }

  private record Ready(Loc departure, ChronosRecallHistory.Snapshot mark) {
  }

  /** The recall began; {@link Recall#departure} is where the player stood. */
  protected void cast(PlayerRef player, Recall recall) {
  }

  /** The recall landed the player at {@link Recall#mark}. */
  protected void arrived(PlayerRef player, Recall recall) {
  }

  /** Forgets what the ability keeps for a player who left. */
  protected void forget(UUID player) {
  }

  @Override
  protected void onRuntimeActivated() {
    Subscription before = ChronosRewind.PRESSES.before(this, this::watch);
    Subscription after = ChronosRewind.PRESSES.after(this, this::settle);
    triggerHook = () -> {
      before.cancel();
      after.cancel();
    };
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.LOWEST)
  public void recallWatch(PlayerSwapHandItemsEvent e) {
    watch(e.player());
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void recallSeen(PlayerSwapHandItemsEvent e) {
    settle(e.player());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void recallWatch(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      watch(player);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void recallSeen(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef player) {
      settle(player);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void recallForget(PlayerQuitEvent e) {
    ready.remove(e.player().uuid());
    forget(e.player().uuid());
  }

  /** The player holds a plain clock in either hand. */
  public static boolean holdsClock(PlayerRef player) {
    return isClock(player.inventory().mainHand()) || isClock(player.inventory().offHand());
  }

  /**
   * A clock click another ability already took. Every clock ability returns on this, denies the use when it fires
   * and leaves it open when it does not, so one click fires one of them.
   */
  public static boolean clickTaken(PlayerInteractEvent e) {
    return e.isUseDenied() || e.useItem() == UseResult.DENY;
  }

  private static boolean isClock(ItemRef item) {
    return item != null && CLOCK.equals(item.type());
  }

  private void watch(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || !ChronosHourglassGuard.DEATH_SAVE.isReady(player, System.currentTimeMillis())) {
      return;
    }
    SecondChance rewind = owned(SecondChance.ID, SecondChance.class);
    int level = rewind == null ? 0 : rewind.getActiveLevel(player);
    ChronosRecallHistory.Snapshot mark = level <= 0 ? null : rewind.history.find(player, rewind.getRewindMillis(level));
    if (mark != null) {
      ready.put(player.uuid(), new Ready(player.location(), mark));
    }
  }

  private void settle(PlayerRef player) {
    Ready before = ready.remove(player.uuid());
    long now = System.currentTimeMillis();
    if (before == null || ChronosHourglassGuard.DEATH_SAVE.isReady(player, now)) {
      return;
    }
    Recall begun = new Recall(before.departure(), ChronosRecallHistory.toLocation(before.mark(), player.world()), now,
        Math.min(now, before.mark().timestamp()));
    cast(player, begun);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && !player.isDead()) {
        arrived(player, begun);
      }
    }, LANDING_TICKS);
  }
}
