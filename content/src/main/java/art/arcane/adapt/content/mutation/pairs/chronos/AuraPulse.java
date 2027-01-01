package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** A passive ability that works through the player's time aura on a slow pulse. */
abstract class AuraPulse<C extends PairAbility.Config> extends PairAbility<C> {
  protected AuraPulse(MutationSlot slot, Class<C> config, Id icon, long pulseMillis) {
    super(slot, config, icon);
    setInterval(pulseMillis);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = learner.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  private void pulse(PlayerRef player) {
    if (!player.isOnline() || getActiveLevel(player) <= 0) {
      return;
    }
    double radius = AuraKit.auraRadius(player);
    if (radius > 0D) {
      pulse(player, radius);
    }
  }

  private final Map<UUID, Long> readyAt = playerState();

  /** Send one full pulse through a selected group. Its recovery never blocks the passive aura. */
  protected final void focus(PlayerInteractEvent event, int limit, long rest, Predicate<BlockRef> accepts) {
    PlayerRef player = event.player();
    BlockRef start = event.clickedBlock();
    if (event.isCancelled() || event.action() != InteractAction.RIGHT_CLICK_BLOCK || start == null
        || event.hand() != Hand.MAIN_HAND || !player.isSneaking() || AuraKit.auraRadius(player) <= 0D) {
      return;
    }
    long now = AdaptApi.clock().millis();
    if (readyAt.getOrDefault(player.uuid(), 0L) > now || !UseDebounce.mayUse(event)) {
      return;
    }
    List<BlockRef> group = AuraKit.connected(start, Math.min(64, limit), accepts);
    if (!group.isEmpty() && fire(player, null, start.location(), false, new Focus(group))) {
      readyAt.put(player.uuid(), now + rest);
      event.setCancelled(true);
    }
  }

  protected record Focus(List<BlockRef> group) {
  }

  /** One pulse of the aura around {@code player}, who holds the ability and an aura of {@code radius}. */
  protected abstract void pulse(PlayerRef player, double radius);
}
