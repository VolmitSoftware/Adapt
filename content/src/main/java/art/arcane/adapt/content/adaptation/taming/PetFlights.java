package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Watches a launched pet until it lands. Only pets handed to {@link #track} are watched, one flight per pet, and they
 * take no fall damage while it lasts.
 */
public final class PetFlights {
  private static final int MIN_AIR_TICKS = 2;
  private static final Map<UUID, Flight> FLIGHTS = new ConcurrentHashMap<>();
  private static final AtomicBoolean SUBSCRIBED = new AtomicBoolean();

  private PetFlights() {
  }

  /**
   * Watches {@code pet}, launched by {@code owner}, until it is on the ground again or {@code maxTicks} pass, then
   * calls {@code landed} once on the pet's thread. A newer flight of the same pet replaces this one without calling
   * it; a pet that dies or stops being the owner's ends the flight silently.
   */
  public static void track(LivingRef pet, PlayerRef owner, int maxTicks, Consumer<LivingRef> landed) {
    if (SUBSCRIBED.compareAndSet(false, true)) {
      AdaptApi.events().subscribe(new FallGuard());
    }
    Flight flight = new Flight(owner.uuid(), Math.max(1, maxTicks), landed);
    FLIGHTS.put(pet.uuid(), flight);
    pet.setFallDistance(0F);
    if (!AdaptApi.scheduler().runEntity(pet, () -> step(pet, flight, 1), 1L)) {
      FLIGHTS.remove(pet.uuid(), flight);
    }
  }

  private static void step(LivingRef pet, Flight flight, int elapsed) {
    if (FLIGHTS.get(pet.uuid()) != flight) {
      return;
    }
    if (!pet.isValid() || pet.isDead() || !TamePets.isOwnedPet(pet, flight.ownerId())) {
      FLIGHTS.remove(pet.uuid(), flight);
      return;
    }
    pet.setFallDistance(0F);
    if ((elapsed >= MIN_AIR_TICKS && pet.isOnGround()) || elapsed >= flight.maxTicks()) {
      FLIGHTS.remove(pet.uuid(), flight);
      flight.landed().accept(pet);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(pet, () -> step(pet, flight, elapsed + 1), 1L)) {
      FLIGHTS.remove(pet.uuid(), flight);
    }
  }

  private record Flight(UUID ownerId, int maxTicks, Consumer<LivingRef> landed) {
  }

  static final class FallGuard {
    @Handle(priority = EventPriority.LOW)
    public void on(EntityDamageEvent e) {
      if (e.cause() == DamageCause.FALL && FLIGHTS.containsKey(e.entity().uuid())) {
        e.setCancelled(true);
      }
    }
  }
}
