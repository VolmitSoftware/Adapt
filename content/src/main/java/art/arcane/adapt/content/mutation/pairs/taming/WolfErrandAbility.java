package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** Idle wolves search on a timer. Asking a sitting wolf to stand gives that particular wolf the first search. */
public abstract class WolfErrandAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private static final Id WOLF = Id.minecraft("wolf");
  private static final int RISE_TICKS = 10;
  final WolfErrands errands = new WolfErrands(this);

  WolfErrandAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Override
  protected final boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    errands.clear();
    super.unregister();
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> fire(player, null, player.location(), false));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public final void releaseWolf(PlayerInteractEntityEvent event) {
    PlayerRef owner = event.player();
    if (event.isCancelled() || event.hand() != Hand.MAIN_HAND || !owner.inventory().mainHand().isEmpty()
        || !(event.clicked() instanceof MobRef wolf) || !WOLF.equals(wolf.type()) || !owner.uuid().equals(wolf.tameOwner())
        || !AdaptApi.platform().host().animals().isSitting(wolf) || getActiveLevel(owner) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(owner, () -> sendOnceUp(owner, wolf, RISE_TICKS), 1L);
  }

  /** Vanilla drops the sitting pose when the wolf's goals next run. A wolf that stays down got no order. */
  private void sendOnceUp(PlayerRef owner, MobRef wolf, int ticksLeft) {
    if (!owner.isOnline() || !wolf.isValid() || wolf.isDead() || !owner.uuid().equals(wolf.tameOwner())) {
      return;
    }
    if (!AdaptApi.platform().host().animals().isSitting(wolf)) {
      fire(owner, null, wolf.location(), false, wolf);
    } else if (ticksLeft > 0) {
      AdaptApi.scheduler().runEntity(owner, () -> sendOnceUp(owner, wolf, ticksLeft - 1), 1L);
    }
  }

  final @Nullable MobRef availableWolf(PlayerRef owner, double radius, Loc near, Predicate<MobRef> eligible) {
    MobRef chosen = context(MobRef.class);
    return errands.idleWolf(owner, radius, near, (MobRef wolf) ->
        (chosen == null || chosen.uuid().equals(wolf.uuid())) && eligible.test(wolf));
  }

  @Handle(priority = EventPriority.MONITOR)
  public final void on(ChunkEntitiesEvent e) {
    errands.on(e);
  }

  @Handle
  public final void on(PlayerQuitEvent e) {
    errands.abort(e.player().uuid());
  }
}
