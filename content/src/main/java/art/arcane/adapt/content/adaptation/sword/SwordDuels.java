package art.arcane.adapt.content.adaptation.sword;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.Nullable;

/** Duel checks shared by the sword adaptations that reward one-on-one fights and finishing blows. */
public final class SwordDuels {
  private SwordDuels() {
  }

  /** Monsters and other non-spectating players within {@code radius} of the player, counted up to 2. */
  public static int countEngaged(PlayerRef p, double radius) {
    int count = 0;
    for (EntityRef entity : p.nearbyEntities(radius, radius, radius)) {
      if (entity.uuid().equals(p.uuid())) {
        continue;
      }

      if (entity.has(EntityTrait.MONSTER) || participatingPlayer(entity)) {
        count++;
        if (count > 1) {
          return count;
        }
      }
    }
    return count;
  }

  /**
   * The duel count of {@code p} against {@code opponent}, counted up to 2: the opponent when it is a monster or a
   * player, other players within {@code radius}, and only those monsters within it that target {@code p}.
   */
  public static int countTargeting(PlayerRef p, double radius, @Nullable EntityRef opponent) {
    int count = opponent != null && (opponent.has(EntityTrait.MONSTER) || participatingPlayer(opponent)) ? 1 : 0;
    for (EntityRef entity : p.nearbyEntities(radius, radius, radius)) {
      if (entity.uuid().equals(p.uuid()) || (opponent != null && entity.uuid().equals(opponent.uuid()))) {
        continue;
      }
      boolean engaged = participatingPlayer(entity)
          || (entity.has(EntityTrait.MONSTER) && entity instanceof MobRef mob && mob.target() != null
          && mob.target().uuid().equals(p.uuid()));
      if (engaged && ++count > 1) {
        return count;
      }
    }
    return count;
  }

  /** Whether {@code entity} is a player who can fight, so not a spectator. */
  public static boolean participatingPlayer(EntityRef entity) {
    return entity instanceof PlayerRef player && player.gameMode() != GameMode.SPECTATOR;
  }

  /** The target's maximum health, or its current health when it has no maximum health attribute. */
  public static double maxHealth(LivingRef entity) {
    return entity.hasAttribute(Attributes.MAX_HEALTH) ? entity.attributeValue(Attributes.MAX_HEALTH) : entity.health();
  }
}
