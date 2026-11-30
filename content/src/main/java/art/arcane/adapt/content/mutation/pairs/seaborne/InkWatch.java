package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Tells when Ink Veil burst its cloud. The veil bursts when you take damage in water and blinds the monsters around
 * you a tick later; the watch looks for freshly blinded monsters in the cloud's reach one tick after such a hit.
 */
final class InkWatch {
  private static final double CLOUD_REACH = 8D;
  private static final Id BLINDNESS = Id.minecraft("blindness");

  private InkWatch() {
  }

  /**
   * After a hit on a player in water who has Ink Veil, calls {@code burst} on the player's thread with the monsters
   * the cloud blinded, when it blinded any.
   */
  static void watch(EntityDamageEvent e, BiConsumer<PlayerRef, List<LivingRef>> burst) {
    if (!(e.entity() instanceof PlayerRef player) || !player.isInWater() || SeaborneKit.level(player, SeaborneInkVeil.ID) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      List<LivingRef> blinded = new ArrayList<>();
      for (LivingRef nearby : SeaborneKit.around(player, player.location(), CLOUD_REACH)) {
        if (nearby.has(EntityTrait.MONSTER) && nearby.hasEffect(BLINDNESS)) {
          blinded.add(nearby);
        }
      }
      if (!blinded.isEmpty()) {
        burst.accept(player, blinded);
      }
    }, 2);
  }
}
