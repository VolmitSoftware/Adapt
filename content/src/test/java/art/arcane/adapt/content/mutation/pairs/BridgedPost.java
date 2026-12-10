package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.Cancellable;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;

import java.util.function.Supplier;

/**
 * Posts one native event the way the Bukkit bridge does: a fresh copy for each priority, all sharing one dispatch id,
 * with the cancelled flag and damage carried from priority to priority through the native state. A click carries its
 * block and item use instead, as Bukkit keeps both on the native event and reports it cancelled when the block use is
 * denied.
 */
public final class BridgedPost {
  private BridgedPost() {
  }

  /** Posts a copy from {@code make} at every priority and returns the MONITOR copy. */
  public static <E extends AdaptEvent> E post(AdaptEventBus bus, Supplier<E> make) {
    E first = make.get();
    long id = first.dispatchId();
    boolean[] cancelled = {first instanceof Cancellable c && c.isCancelled()};
    double[] damage = {first instanceof EntityDamageEvent d ? d.damage() : 0D};
    UseResult[] uses = first instanceof PlayerInteractEvent click
        ? new UseResult[] {click.useBlock(), click.useItem()}
        : null;
    E copy = first;
    for (EventPriority priority : EventPriority.values()) {
      if (copy == null) {
        copy = make.get();
        copy.setDispatchId(id);
      }
      copy.setDispatchCancelled(() -> cancelled[0]);
      if (copy instanceof PlayerInteractEvent click) {
        click.setUseBlock(uses[0]);
        click.setUseItem(uses[1]);
      } else if (copy instanceof Cancellable c) {
        c.setCancelled(cancelled[0]);
      }
      if (copy instanceof EntityDamageEvent d) {
        d.setDamage(damage[0]);
      }
      bus.post(copy, priority);
      if (copy instanceof PlayerInteractEvent click) {
        uses[0] = click.useBlock();
        uses[1] = click.useItem();
        cancelled[0] = click.isCancelled();
      } else if (copy instanceof Cancellable c) {
        cancelled[0] = c.isCancelled();
      }
      if (copy instanceof EntityDamageEvent d) {
        damage[0] = d.damage();
      }
      if (priority == EventPriority.MONITOR) {
        return copy;
      }
      copy = null;
    }
    throw new IllegalStateException("no MONITOR priority");
  }
}
