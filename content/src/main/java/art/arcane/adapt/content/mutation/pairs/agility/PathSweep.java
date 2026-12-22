package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Follows a moving player for a few ticks and hands each creature its body passes through to a callback once, the
 * collision pass of dashes and slides. Each tick looks only at entities within {@code radius} of the player.
 */
final class PathSweep {
  private final PlayerRef player;
  private final double radius;
  private final int maxContacts;
  private final BooleanSupplier moving;
  private final Predicate<LivingRef> contact;
  private final boolean players;
  private final Set<UUID> touched = new HashSet<>();
  private int ticksLeft;
  private int contacts;

  private PathSweep(PlayerRef player, int ticks, double radius, int maxContacts, BooleanSupplier moving,
                    Predicate<LivingRef> contact, boolean players) {
    this.player = player;
    this.players = players;
    this.ticksLeft = ticks;
    this.radius = radius;
    this.maxContacts = maxContacts;
    this.moving = moving;
    this.contact = contact;
  }

  /**
   * Checks now and on each of the next {@code ticks} ticks while {@code moving} holds, until {@code maxContacts}
   * creatures were counted. {@code contact} returns whether a creature counted.
   */
  static void follow(PlayerRef player, int ticks, double radius, int maxContacts, BooleanSupplier moving,
                     Predicate<LivingRef> contact) {
    new PathSweep(player, ticks, radius, maxContacts, moving, contact, false).step();
  }

  /** {@link #follow} that also hands other players its body passes through to the callback. */
  static void followAll(PlayerRef player, int ticks, double radius, int maxContacts, BooleanSupplier moving,
                        Predicate<LivingRef> contact) {
    new PathSweep(player, ticks, radius, maxContacts, moving, contact, true).step();
  }

  private void step() {
    if (!player.isOnline() || player.isDead() || !moving.getAsBoolean()) {
      return;
    }
    for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
      if (contacts >= maxContacts) {
        return;
      }
      if (nearby instanceof LivingRef living && (players ? !player.uuid().equals(living.uuid()) : !(nearby instanceof PlayerRef)) && !living.isDead()
          && !player.uuid().equals(living.tameOwner()) && touched.add(living.uuid()) && contact.test(living)) {
        contacts++;
      }
    }
    if (contacts < maxContacts && ticksLeft-- > 0) {
      AdaptApi.scheduler().runEntity(player, this::step, 1L);
    }
  }
}
