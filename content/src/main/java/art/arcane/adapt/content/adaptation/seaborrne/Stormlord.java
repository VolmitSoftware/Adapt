package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** The Mastery of Storm Strike, Trident Mastery and Tidecaller: a surge soaks creatures, and lightning strikes them soaked. */
public final class Stormlord {
  public static final Id ID = Id.adapt("seaborne/stormlord");
  public static final List<Id> MEMBERS = List.of(SeaborneStormStrike.ID, SeaborneTridentMastery.ID, SeaborneTidecaller.ID);

  private Stormlord() {
  }

  /** Soaks the creatures around {@code player} after a Tidecaller surge. */
  static void surge(Adaptation<?> tidecaller, PlayerRef player) {
    if (!tidecaller.mastery(player, ID) || !(tidecaller.getSkill() instanceof SkillSeaborne seaborne)) {
      return;
    }
    double radius = seaborne.stormlordSoakRadius();
    long until = System.currentTimeMillis() + seaborne.stormlordSoakMillis();
    Vec3 center = player.location().position();
    for (EntityRef entity : player.world().nearbyEntities(center, radius, radius, radius)) {
      if (entity instanceof LivingRef creature && !(creature instanceof PlayerRef)
          && creature.location().position().distanceSquared(center) <= radius * radius) {
        SeaborneWet.soak(creature.uuid(), until);
      }
    }
  }

  /** Whether {@code attacker}'s Storm Strike works on {@code target} because a surge soaked it. */
  static boolean soaked(Adaptation<?> stormStrike, PlayerRef attacker, LivingRef target) {
    return SeaborneWet.soaked(target.uuid()) && stormStrike.mastery(attacker, ID);
  }
}
