package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** A player's own tamed mobs near them, nearest first. */
final class Pets {
  private Pets() {
  }

  static List<MobRef> near(PlayerRef player, double radius, int limit) {
    UUID owner = player.uuid();
    List<MobRef> pets = new ArrayList<>();
    for (EntityRef entity : player.world().nearbyEntities(player.location().position(), radius, radius, radius)) {
      if (entity instanceof MobRef mob && owner.equals(mob.tameOwner()) && mob.isValid() && !mob.isDead()) {
        pets.add(mob);
      }
    }
    pets.sort(Comparator.comparingDouble((MobRef mob) -> mob.location().distanceSquared(player.location())));
    return pets.size() > limit ? pets.subList(0, limit) : pets;
  }

  /** Sends up to {@code limit} of the player's nearest pets at {@code target}; how many went. */
  static int send(PlayerRef player, LivingRef target, int limit, double radius) {
    int sent = 0;
    for (MobRef pet : near(player, radius, limit)) {
      pet.setTarget(target);
      sent++;
    }
    return sent;
  }
}
