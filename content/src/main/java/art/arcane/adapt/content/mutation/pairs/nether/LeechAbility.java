package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A Nether ability that runs at the moment Blaze Leech would feed the player: when fire hurts them or they strike a
 * burning target. Mutating Nether hands Blaze Leech over to Brimstone, so the ability rolls that moment itself, with
 * its own chance and its own shortest gap.
 */
abstract class LeechAbility<C extends LeechAbility.Config> extends PairAbility<C> {
  private final Map<UUID, Long> lastLeech = new ConcurrentHashMap<>();

  protected LeechAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onLeech(EntityDamageEvent e) {
    PlayerRef player = null;
    if (e.entity() instanceof PlayerRef hurt && NetherBlazeLeech.isFireDamage(e)) {
      player = hurt;
    } else if (e instanceof EntityDamageByEntityEvent byEntity && byEntity.damager() instanceof PlayerRef attacker
        && e.entity() instanceof LivingRef target && NetherKit.burning(target) && canDamageTarget(attacker, target)) {
      player = attacker;
    }
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Long last = lastLeech.get(player.uuid());
    if ((last != null && now - last < getConfig().leechGapMillis)
        || ThreadLocalRandom.current().nextDouble() >= getConfig().leechChance) {
      return;
    }
    lastLeech.put(player.uuid(), now);
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onLeechQuit(PlayerQuitEvent e) {
    lastLeech.remove(e.player().uuid());
  }

  /** What every Blaze Leech moment ability shares: the chance and the gap of its own leech roll. */
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance a fire hit on you, or your hit on a burning target, counts as a Blaze Leech feed.", impact = "Higher values run the ability more often.")
    double leechChance = 0.35D;
    @ConfigDoc(value = "Shortest time between two Blaze Leech feeds, in milliseconds.", impact = "Lower values run the ability more often.")
    long leechGapMillis = 1400L;
  }
}
