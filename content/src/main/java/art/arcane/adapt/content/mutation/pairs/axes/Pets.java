package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The player's own tamed pets near a spot, read from a bounded box. */
final class Pets {
  private Pets() {
  }

  /** The player's living pets within {@code radius} of {@code center}, nearest first, at most 16. */
  static List<LivingRef> near(PlayerRef player, Loc center, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    double reach = radius * radius;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef pet && !pet.isDead() && player.uuid().equals(pet.tameOwner())
          && pet.location().distanceSquared(center) <= reach) {
        pets.add(pet);
      }
    }
    pets.sort(Comparator.comparingDouble((LivingRef pet) -> pet.location().distanceSquared(center)));
    return pets.size() > 16 ? List.copyOf(pets.subList(0, 16)) : pets;
  }
}
