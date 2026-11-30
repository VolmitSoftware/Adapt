package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * One mark per player on one mob, holding a value until the player's next melee hit on that mob spends it or it runs
 * out. One instance per ability.
 */
final class Marks {
  private final Map<UUID, Mark> marks = new ConcurrentHashMap<>();

  private record Mark(UUID target, double value, long until) {
  }

  void mark(PlayerRef owner, EntityRef target, double value, long millis) {
    marks.put(owner.uuid(), new Mark(target.uuid(), value, System.currentTimeMillis() + millis));
  }

  /** The value on the mob the player marked, while it lasts, without spending it; NaN otherwise. */
  double peek(PlayerRef owner, EntityRef target) {
    Mark mark = marks.get(owner.uuid());
    return mark == null || !mark.target().equals(target.uuid()) || mark.until() < System.currentTimeMillis()
        ? Double.NaN : mark.value();
  }

  /**
   * Spends the mark when {@code e} is the marking player's own melee hit on the marked mob with a held item
   * {@code weapon} accepts; the mark's value, or NaN when {@code e} is not that hit.
   */
  double spend(EntityDamageByEntityEvent e, Predicate<ItemRef> weapon) {
    PlayerRef owner = meleeAttacker(e);
    if (owner == null || !weapon.test(owner.inventory().mainHand())) {
      return Double.NaN;
    }
    double value = peek(owner, e.entity());
    if (!Double.isNaN(value)) {
      marks.remove(owner.uuid());
    }
    return value;
  }

  void forget(UUID owner) {
    marks.remove(owner);
  }

  /** The player whose own melee swing {@code e} is, or null for ability damage, projectiles and anything else. */
  static @Nullable PlayerRef meleeAttacker(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef owner) || AbilityDamage.dealing()
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)) {
      return null;
    }
    return owner;
  }
}
