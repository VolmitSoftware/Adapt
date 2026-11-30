package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * An ability that works on a Disarm. A mutated player disarms through Unbroken Combo's finisher, so the item in the
 * mob's hand is noted before the finisher runs, and {@link #disarmed} is told once the finisher took it, with the item
 * on the ground when the mob dropped one.
 *
 * @param <C> the ability's config
 */
public abstract class DisarmAbility<C extends PairAbility.Config> extends PairAbility<C> {
  private static final double DROP_REACH = 2.5D;
  private final Map<UUID, Held> held = new ConcurrentHashMap<>();

  protected DisarmAbility(MutationSlot slot, Class<C> config, Id icon) {
    super(slot, config, icon);
  }

  @Handle(priority = EventPriority.HIGH)
  public void note(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim instanceof PlayerRef || !player.isSneaking() || getActiveLevel(player) <= 0
        || UnarmedKit.combo(player) == null) {
      return;
    }
    EquipmentSlot hand = UnarmedDisarm.heldSlot(victim);
    if (hand == null) {
      held.remove(player.uuid());
      return;
    }
    held.put(player.uuid(), new Held(e.dispatchId(), hand, victim.equipment(hand).copy()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void take(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    Held before = held.remove(player.uuid());
    UnbrokenCombo combo = UnarmedKit.combo(player);
    if (before == null || before.dispatchId() != e.dispatchId() || combo == null || !combo.finished(player, e)) {
      return;
    }
    ItemRef now = victim.equipment(before.hand());
    if (now != null && !now.type().isAir()) {
      return;
    }
    disarmed(player, victim, before.item(), dropped(victim.location(), before.item()));
  }

  /** The item entity of {@code item} lying nearest {@code at}, else null. */
  static @Nullable ItemEntityRef dropped(Loc at, ItemRef item) {
    ItemEntityRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), DROP_REACH, DROP_REACH, DROP_REACH),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      ItemEntityRef drop = (ItemEntityRef) entity;
      double distance = drop.location().distanceSquared(at);
      if (drop.isValid() && drop.item().isSimilar(item) && distance < bestDistance) {
        best = drop;
        bestDistance = distance;
      }
    }
    return best;
  }

  /**
   * The player's finisher knocked {@code item} from {@code victim}'s hand; {@code dropped} is it on the ground, null
   * when the mob was farmed and the item was only taken.
   */
  protected abstract void disarmed(PlayerRef player, LivingRef victim, ItemRef item, @Nullable ItemEntityRef dropped);

  private record Held(long dispatchId, EquipmentSlot hand, ItemRef item) {
  }
}
