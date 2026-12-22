package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.SecondChance;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.UUID;

/** Mutation effects receive the exact mark chosen by Second Chance and its confirmed landing. */
public abstract class RecallKit<C extends PairAbility.Config> extends PairAbility<C> {
  private Subscription triggerHook = Subscription.NONE;
  public static final Id CLOCK = Id.minecraft("clock");
  protected RecallKit(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
    requires(SecondChance.ID);
  }

  /**
   * Where the player stood when the recall began, the mark it takes them to, and when each was; {@code deathSave} is
   * true when a killing blow spent the rewind rather than the player.
   */
  public record Recall(Loc departure, Loc mark, long castAt, long markAt, boolean deathSave) {
    /** True when {@code at} falls between the mark and the cast. */
    public boolean rewound(long at) {
      return at >= markAt && at <= castAt;
    }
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
    SecondChance rewind = owned(SecondChance.ID, SecondChance.class);
    if (rewind != null) {
      triggerHook = rewind.observe((player, path, landed) -> {
        if (getActiveLevel(player) > 0) {
          Recall recall = new Recall(path.departure(), path.mark(), path.castAt(), path.markAt(), path.deathSave());
          if (landed) {
            arrived(player, recall);
          } else {
            cast(player, recall);
          }
        }
      });
    }
  }

  @Override
  public void unregister() {
    triggerHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void recallForget(PlayerQuitEvent e) {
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

}
