package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.adaptation.excavation.ExcavationEarthMover;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Earth Mover's launches seen from outside. Its wave answers a sneak right-click with a shovel and heaves each mob it
 * reaches with a direct hit in the player's name, then a push. A hit by the waving player on a mob near the wave,
 * shortly after the click, is a launch. One instance per ability holds the open waves.
 */
final class Launches {
  private static final long WINDOW_MILLIS = 1500L;
  private static final double REACH = 12D;

  private final Map<UUID, Wave> waves = new ConcurrentHashMap<>();

  private record Wave(Loc origin, long at) {
  }

  /** Whether {@code e} is a click that sets off Earth Mover for someone who has it. */
  static boolean clicked(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if ((action != InteractAction.RIGHT_CLICK_BLOCK && action != InteractAction.RIGHT_CLICK_AIR)
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return false;
    }
    PlayerRef player = e.player();
    return player.isSneaking() && sets(player) && BindingRoute.vanilla(player, ExcavationDeclarations.EARTH_MOVER);
  }

  /** Whether Earth Mover's binding, pressed now, sends a wave for {@code player}. */
  static boolean sets(PlayerRef player) {
    return ItemKinds.isShovel(player.inventory().mainHand())
        && Digging.level(ExcavationEarthMover.ID, ExcavationEarthMover.class, player) > 0;
  }

  /** Opens a wave for the clicking player when {@code e} sets off Earth Mover. */
  void watch(PlayerInteractEvent e) {
    if (clicked(e)) {
      open(e.player());
    }
  }

  /** Opens a wave on each press of Earth Mover's binding by a player {@code owner} may act for. */
  Subscription follow(Adaptation<?> owner) {
    return ExcavationEarthMover.PRESSES.before(owner, (PlayerRef player) -> {
      if (sets(player)) {
        open(player);
      }
    });
  }

  private void open(PlayerRef player) {
    waves.put(player.uuid(), new Wave(player.location(), System.currentTimeMillis()));
  }

  /** The player whose wave launches the mob {@code e} hurts, or null when the hit is something else. */
  @Nullable PlayerRef launcher(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (!(damager instanceof PlayerRef player) || AbilityDamage.dealing() || !(e.entity() instanceof LivingRef target)
        || !Digging.hostile(target)) {
      return null;
    }
    Wave wave = waves.get(player.uuid());
    if (wave == null || System.currentTimeMillis() - wave.at() > WINDOW_MILLIS
        || !wave.origin().sameWorld(target.location()) || wave.origin().distance(target.location()) > REACH) {
      return null;
    }
    return player;
  }

  /** Where the open wave of {@code player} started, or null. */
  @Nullable Loc origin(PlayerRef player) {
    Wave wave = waves.get(player.uuid());
    return wave == null ? null : wave.origin();
  }

  void forget(UUID player) {
    waves.remove(player);
  }
}
