package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * What the abilities Herbalism leads with Kinetics share: the momentum weapons they read and the food above Iron
 * Stomach's floor they spend.
 */
final class HerbalismMomentum {
  private HerbalismMomentum() {
  }

  static boolean mace(ItemRef item) {
    return ItemKinds.isMace(item);
  }

  /** A spear, or on versions without spears the trident Lancer counts as its lance. */
  static boolean spear(ItemRef item) {
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    return lancer != null ? lancer.isLance(item) : ItemKinds.isSpear(item);
  }

  static boolean holds(PlayerRef player) {
    ItemRef hand = player.inventory().mainHand();
    return mace(hand) || spear(hand);
  }

  /** Food and saturation the player has above Iron Stomach's floor. */
  static double spareFood(PlayerRef player) {
    return Math.max(0D, player.foodLevel() + player.saturation() - HerbalismHungerShield.MIN_FOOD);
  }

  /** The creature that dealt {@code hit}, the shooter for a projectile; null for a player or no creature. */
  static @Nullable LivingRef mobSource(EntityDamageEvent hit) {
    if (!(hit instanceof EntityDamageByEntityEvent byEntity)) {
      return null;
    }
    EntityRef source = byEntity.causingEntity() != null ? byEntity.causingEntity() : byEntity.damager();
    return source instanceof LivingRef living && !(source instanceof PlayerRef) ? living : null;
  }

  /** {@code vector} laid flat and scaled to length 1; zero when it has no horizontal part. */
  static Vec3 flat(Vec3 vector) {
    Vec3 flat = new Vec3(vector.x(), 0D, vector.z());
    return flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
  }
}
