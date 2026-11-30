package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.adaptation.tragoul.TragoulLastRites;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spots a killing blow that Last Rites or Deathless turned aside: both spend the same death-save slot, so a lethal hit
 * that ends cancelled after the slot's deadline moved forward was a save. Each ability keeps its own instance and calls
 * {@link #before} from a LOWEST handler and {@link #saved} from a MONITOR handler that also sees cancelled hits.
 */
final class RitesSaves {
  private static final double HUNTER_RADIUS = 16D;
  private static final int MAX_HUNTERS = 16;

  private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();

  /** Remembers the slot deadline and the mobs hunting the player when the hit could kill them. */
  void before(EntityDamageEvent e, PlayerRef player) {
    if (e.finalDamage() < player.health()) {
      pending.remove(player.uuid());
      return;
    }
    long deadline = player.data().getOrDefault(TragoulLastRites.DEATH_SAVE.deadlineKey(), 0L);
    pending.put(player.uuid(), new Pending(e, deadline, player.location(), hunters(player)));
  }

  /** The save this hit turned out to be, or null when it was no save. */
  @Nullable Save saved(EntityDamageEvent e, PlayerRef player) {
    Pending before = pending.remove(player.uuid());
    if (before == null || before.event().dispatchId() != e.dispatchId() || !e.isCancelled() || player.isDead()) {
      return null;
    }
    long deadline = player.data().getOrDefault(TragoulLastRites.DEATH_SAVE.deadlineKey(), 0L);
    return deadline > before.deadline() ? new Save(before.at(), before.hunters()) : null;
  }

  private static List<MobRef> hunters(PlayerRef player) {
    List<MobRef> hunters = new ArrayList<>();
    for (EntityRef entity : player.nearbyEntities(HUNTER_RADIUS, HUNTER_RADIUS, HUNTER_RADIUS)) {
      if (entity instanceof MobRef mob && mob.isValid() && !mob.isDead()) {
        LivingRef target = mob.target();
        if (target != null && target.uuid().equals(player.uuid())) {
          hunters.add(mob);
          if (hunters.size() >= MAX_HUNTERS) {
            break;
          }
        }
      }
    }
    return hunters;
  }

  /** Where the player stood when the blow landed and the mobs that were hunting them. */
  record Save(Loc at, List<MobRef> hunters) {
  }

  private record Pending(EntityDamageEvent event, long deadline, Loc at, List<MobRef> hunters) {
  }
}
