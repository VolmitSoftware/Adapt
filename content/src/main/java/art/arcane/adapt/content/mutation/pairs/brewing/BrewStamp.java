package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.adapt.AdaptBrewCompleteEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps {@link Brews} stamps: a finished brew is stamped with the stand owner, a lingering cloud with its potion's
 * brewer, and a drink of your own brew is remembered. The stamp is a {@link art.arcane.adapt.api.item.BrewMarks brew
 * mark}, so a stamped potion still matches the stand's custom recipes.
 */
public final class BrewStamp {
  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    if (e.isCancelled()) {
      return;
    }
    UUID owner = BlockOwners.owner(e.block()).orElse(null);
    if (owner == null) {
      return;
    }
    List<ItemRef> results = e.results();
    for (int slot = 0; slot < results.size(); slot++) {
      ItemRef potion = results.get(slot);
      if (Brews.stamp(potion, owner)) {
        results.set(slot, potion);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(AdaptBrewCompleteEvent e) {
    if (e.brewerId() == null) {
      return;
    }
    Optional<BrewingStandRef> stand = e.block().brewingStand();
    if (stand.isEmpty()) {
      return;
    }
    for (int slot = 0; slot < BrewingStandRef.BOTTLE_SLOTS; slot++) {
      ItemRef potion = stand.get().bottle(slot);
      if (Brews.stamp(potion, e.brewerId())) {
        stand.get().setBottle(slot, potion);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(LingeringPotionSplashEvent e) {
    UUID brewer = Brews.brewer(e.item());
    if (!e.isCancelled() && brewer != null) {
      Brews.stampCloud(e.cloud(), brewer);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    if (!e.isCancelled() && Brews.brewedBy(e.item(), e.player())) {
      Brews.drank(e.player(), Brews.effects(e.item()));
    }
  }
}
