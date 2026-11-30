package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Creatures the game cannot tame, such as hoglins, axolotls and turtles, bonded to a player through their entity data
 * by the abilities that let Wild Empathy reach them. A bonded creature follows its player; it is not a vanilla pet.
 */
final class BondedBeasts {
  private static final DataKey<UUID> OWNER = DataKey.adapt("taming_bonded_owner", DataCodecs.UUID_STRING);

  private BondedBeasts() {
  }

  /** The player the creature is bonded to, or null. */
  static @Nullable UUID owner(EntityRef entity) {
    return entity.data().get(OWNER);
  }

  static void bond(EntityRef entity, PlayerRef owner) {
    entity.data().set(OWNER, owner.uuid());
  }

  /** The player's living bonded creatures of {@code types} within {@code radius}. */
  static List<MobRef> near(PlayerRef owner, double radius, Set<Id> types) {
    List<MobRef> bonded = new ArrayList<>();
    for (EntityRef entity : owner.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof MobRef mob && types.contains(entity.type()) && mob.isValid() && !mob.isDead()
          && owner.uuid().equals(owner(entity))) {
        bonded.add(mob);
      }
    }
    return bonded;
  }

  /** Walks each bonded creature farther than {@code gap} toward its owner. */
  static void follow(PlayerRef owner, List<MobRef> bonded, double gap, double speed) {
    for (MobRef mob : bonded) {
      if (mob.target() == null && mob.location().sameWorld(owner.location())
          && mob.location().distanceSquared(owner.location()) > gap * gap) {
        mob.pathTo(owner.location(), speed);
      }
    }
  }
}
