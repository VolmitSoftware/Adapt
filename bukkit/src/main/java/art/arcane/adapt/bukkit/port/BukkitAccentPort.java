package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import org.bukkit.EntityEffect;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;

/** The accents every vanilla client already animates from a packet: arm swings and the iron golem's swing of both arms. */
final class BukkitAccentPort implements AccentPort {
  @Override
  public boolean available() {
    return true;
  }

  @Override
  @SuppressWarnings("removal")
  public boolean play(EntityRef entity, Accent accent) {
    Entity handle = entity == null || accent == null ? null : BukkitRefs.entity(entity);
    if (!(handle instanceof LivingEntity living) || !living.isValid()) {
      return false;
    }
    switch (accent) {
      case SWING -> living.swingMainHand();
      case SWING_OFFHAND -> living.swingOffHand();
      case ARMS_RAISED -> {
        if (!(living instanceof IronGolem)) {
          return false;
        }
        living.playEffect(EntityEffect.IRON_GOLEN_ATTACK);
      }
      default -> {
        return false;
      }
    }
    return true;
  }
}
