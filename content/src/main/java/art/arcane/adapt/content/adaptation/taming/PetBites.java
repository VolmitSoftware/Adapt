package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bite bonuses marked on pets: the pet's next melee bites deal extra damage. A pet holds one mark at a time, so marks
 * from two abilities never stack.
 */
public final class PetBites {
  private static final Map<UUID, Mark> MARKS = new ConcurrentHashMap<>();
  private static final AtomicBoolean SUBSCRIBED = new AtomicBoolean();

  private PetBites() {
  }

  /**
   * Marks {@code pet} so its bites on {@code target}, or on anything when null, deal {@code bonus} more damage until
   * {@code untilMillis}; a player bitten takes {@code playerShare} of the bonus. With {@code firstBiteOnly} the first
   * such bite spends the mark. A new mark replaces the pet's earlier one.
   */
  public static void markBonus(LivingRef pet, @Nullable UUID target, double bonus, double playerShare, long untilMillis,
                               boolean firstBiteOnly) {
    if (SUBSCRIBED.compareAndSet(false, true)) {
      AdaptApi.events().subscribe(new BiteHandler());
    }
    if (bonus <= 0D || untilMillis <= System.currentTimeMillis()) {
      MARKS.remove(pet.uuid());
      return;
    }
    MARKS.put(pet.uuid(), new Mark(target, bonus, Math.max(0D, playerShare), untilMillis, firstBiteOnly));
  }

  private record Mark(@Nullable UUID target, double bonus, double playerShare, long until, boolean firstBiteOnly) {
  }

  static final class BiteHandler {
    @Handle(priority = EventPriority.HIGH)
    public void on(EntityDamageByEntityEvent e) {
      Mark mark = MARKS.get(e.damager().uuid());
      if (mark == null) {
        return;
      }
      if (mark.until() <= System.currentTimeMillis()) {
        MARKS.remove(e.damager().uuid(), mark);
        return;
      }
      if ((e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
          || !(e.entity() instanceof LivingRef victim) || victim.isDead()
          || (mark.target() != null && !mark.target().equals(victim.uuid()))) {
        return;
      }
      UUID ownerId = e.damager().tameOwner();
      if (ownerId != null && (ownerId.equals(victim.uuid()) || TamePets.isOwnedPet(victim, ownerId))) {
        return;
      }
      if (mark.firstBiteOnly() && !MARKS.remove(e.damager().uuid(), mark)) {
        return;
      }
      double bonus = victim instanceof PlayerRef ? mark.bonus() * mark.playerShare() : mark.bonus();
      if (bonus > 0D) {
        e.setDamage(e.damage() + bonus);
      }
    }
  }
}
