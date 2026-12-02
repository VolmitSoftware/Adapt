package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * What the sword kill abilities share: Executioner's Edge kills remembered from the finishing hit, the player's
 * golems, and items handed to the inventory.
 */
final class FallenKills {
  private static final long FINISH_MEMORY_MILLIS = 1_500L;

  private final Map<UUID, Finish> finishes = new ConcurrentHashMap<>();

  /**
   * Remembers a sword hit by a player on a target Executioner's Edge takes as finishing; call it from the hit at LOW
   * priority, before the damage lands.
   */
  void noteHit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || !SwordsKit.isSword(player.inventory().mainHand()) || !SwordsKit.finishing(player, target)) {
      return;
    }
    long now = System.currentTimeMillis();
    finishes.values().removeIf((Finish finish) -> finish.until() < now);
    finishes.put(target.uuid(), new Finish(player.uuid(), now + FINISH_MEMORY_MILLIS));
  }

  /** The sword killer of {@code e} when the killing blow was an Executioner's Edge finishing hit, else null. */
  @Nullable PlayerRef executioner(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    Finish finish = finishes.remove(e.entity().uuid());
    return killer == null || finish == null || finish.until() < System.currentTimeMillis()
        || !finish.player().equals(killer.uuid()) ? null : killer;
  }

  /** The player's nearest living golem within {@code radius} of {@code center}, or null. */
  static @Nullable LivingRef nearestGolem(PlayerRef player, Loc center, double radius) {
    double reach = radius * radius;
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    int seen = 0;
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (++seen > 64) {
        break;
      }
      if (entity instanceof LivingRef golem && !golem.isDead() && ownsGolem(player, golem)) {
        double distance = golem.location().distanceSquared(center);
        if (distance <= reach && distance < bestDistance) {
          best = golem;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  /** Whether {@code golem} is bound to the player, or a golem they built or own. */
  static boolean ownsGolem(PlayerRef player, LivingRef golem) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isPresent()) {
      return player.uuid().equals(bound.get().owner()) && !bound.get().isDormant();
    }
    return golem.has(EntityTrait.GOLEM) && (player.uuid().equals(golem.tameOwner())
        || (golem instanceof MobRef mob && mob.isPlayerCreated()));
  }

  /** Puts {@code item} in the player's inventory, dropping what does not fit at their feet. */
  static void give(PlayerRef player, ItemRef item) {
    for (ItemRef left : player.inventory().addItem(item)) {
      player.world().dropItem(player.location().position(), left);
    }
  }

  /** As {@link #give(PlayerRef, ItemRef)}, with the item shown flying to the player from {@code from}. */
  static void give(PlayerRef player, ItemRef item, Loc from) {
    FidelityKit.fly(item, from, player);
    give(player, item);
  }

  private record Finish(UUID player, long until) {
  }
}
