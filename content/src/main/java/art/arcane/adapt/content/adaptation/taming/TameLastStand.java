package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.IntToLongFunction;

/** Keeps an owned pet alive at 1 HP on a lethal hit, shields it briefly and teleports it to its owner. */
public final class TameLastStand {
  private final Adaptation<?> owner;
  private final Cooldowns saveCd;
  private final BiConsumer<PlayerRef, EntityRef> onSaved;
  private final Map<UUID, Long> protectedPets = new ConcurrentHashMap<>();
  private final Map<UUID, Spent> spent = new ConcurrentHashMap<>();

  private record Spent(UUID owner, long until) {
  }

  /**
   * {@code onSaved} runs on the owner's thread for every save, before the pet is teleported, with the entity that dealt
   * the lethal hit or null when no entity did.
   */
  public TameLastStand(Adaptation<?> owner, Cooldowns saveCd, BiConsumer<PlayerRef, EntityRef> onSaved) {
    this.owner = owner;
    this.saveCd = saveCd;
    this.onSaved = onSaved;
  }

  /** Cancels damage to a pet still inside its protected window. */
  public void guard(EntityDamageEvent e) {
    UUID entityId = e.entity().uuid();
    Long until = protectedPets.get(entityId);
    if (until == null) {
      return;
    }

    if (until < System.currentTimeMillis()) {
      protectedPets.remove(entityId);
      return;
    }

    e.setCancelled(true);
  }

  /**
   * Saves the pet when {@code e} would kill an owned pet whose online owner has the owning adaptation, and returns the
   * saved pet, or null when nothing was saved.
   */
  public LivingRef save(EntityDamageEvent e, IntToLongFunction cooldownMillis, int invulnTicks) {
    if (!(e.entity() instanceof LivingRef living) || !living.has(EntityTrait.TAMEABLE)
        || !AdaptApi.platform().host().animals().isTamed(living)) {
      return null;
    }
    UUID petOwner = living.tameOwner();
    PlayerRef player = petOwner == null ? null : AdaptApi.platform().host().player(petOwner);
    if (player == null) {
      return null;
    }

    double finalDamage = e.finalDamage();
    if (living.health() - finalDamage > 0.0) {
      return null;
    }

    int level = owner.getActiveLevel(player);
    if (level <= 0 || !owner.preference(player, TamingPreferences.PETS).accepts(living.type())) {
      return null;
    }

    UUID petId = living.uuid();
    long saveCooldownMillis = cooldownMillis.applyAsLong(level);
    if (!saveCd.isReady(petId, saveCooldownMillis)) {
      return null;
    }

    saveCd.mark(petId);
    spent.put(petId, new Spent(player.uuid(), System.currentTimeMillis() + saveCooldownMillis));
    PetFx.breathSpent(living, player, (int) Math.min(Integer.MAX_VALUE, saveCooldownMillis / 50L));
    e.setDamage(0);
    e.setCancelled(true);
    living.setHealth(1.0);
    living.setFireTicks(0);

    long now = System.currentTimeMillis();
    protectedPets.values().removeIf(until -> until < now);
    protectedPets.put(petId, now + (invulnTicks * 50L));

    TamingLastBreath.saveFx(owner, player, living);

    UUID ownerId = player.uuid();
    EntityRef attacker = e instanceof EntityDamageByEntityEvent byEntity ? byEntity.damager() : null;
    AdaptApi.scheduler().runEntity(player, () -> recallPet(player, ownerId, living, attacker));
    return living;
  }

  private void recallPet(PlayerRef player, UUID ownerId, LivingRef pet, EntityRef attacker) {
    if (!player.isOnline()) {
      return;
    }

    Loc safe = findSafeLocation(player);
    if (safe == null) {
      safe = player.location();
    }

    onSaved.accept(player, attacker);
    beginRecallTeleport(ownerId, pet, safe);
  }

  private void beginRecallTeleport(UUID ownerId, LivingRef pet, Loc destination) {
    CompletableFuture<Boolean> teleport;
    try {
      teleport = pet.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException error) {
      AdaptApi.log().error("Last Breath could not start pet teleport for owner " + ownerId + ".", null);
      AdaptApi.log().error("TameLastStand failed", error);
      return;
    }
    if (teleport == null) {
      return;
    }
    teleport.whenComplete((success, failure) ->
        completeRecallTeleport(ownerId, pet, destination, success, failure));
  }

  private void completeRecallTeleport(UUID ownerId, LivingRef pet, Loc destination,
                                      Boolean success, Throwable failure) {
    if (failure != null) {
      AdaptApi.log().error("Last Breath pet teleport failed for owner " + ownerId + ".", null);
      AdaptApi.log().error("TameLastStand failed", failure);
    }
    if (!TameRecall.successfulRecallTeleport(success, failure)) {
      return;
    }
    if (!AdaptApi.scheduler().runEntity(pet, () -> showRecallArrivalOwned(ownerId, pet, destination))) {
      AdaptApi.log().warn("Last Breath completed pet teleport but could not schedule arrival effects for owner "
          + ownerId + ".");
    }
  }

  private void showRecallArrivalOwned(UUID ownerId, LivingRef pet, Loc destination) {
    if (!pet.isValid() || pet.isDead()) {
      return;
    }

    TamingLastBreath.arrivalFx(owner, AdaptApi.platform().host().player(ownerId), destination);
  }

  private static Loc findSafeLocation(PlayerRef p) {
    Loc base = p.location();
    int[][] offsets = {
        {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
        {1, 1}, {1, -1}, {-1, 1}, {-1, -1}
    };

    for (int y = 0; y <= 2; y++) {
      for (int[] offset : offsets) {
        Loc candidate = base.add(offset[0], y, offset[1]);
        if (isSafeSpot(candidate)) {
          return candidate;
        }
      }
    }

    return null;
  }

  private static boolean isSafeSpot(Loc location) {
    WorldRef world = location.world();
    BlockRef feet = world.blockAt(location);
    BlockRef head = world.blockAt(location.add(0, 1, 0));
    BlockRef below = world.blockAt(location.add(0, -1, 0));
    return feet.isPassable() && head.isPassable() && below.isSolid();
  }

  /** Shows the spent marker again over the owner's pets still recharging, after a join or a dimension change. */
  public void reshow(PlayerRef player) {
    long now = System.currentTimeMillis();
    spent.values().removeIf((Spent entry) -> entry.until() <= now);
    for (Map.Entry<UUID, Spent> entry : spent.entrySet()) {
      if (!entry.getValue().owner().equals(player.uuid())) {
        continue;
      }
      EntityRef pet = AdaptApi.platform().host().entity(entry.getKey());
      int ticks = (int) Math.min(Integer.MAX_VALUE, (entry.getValue().until() - now) / 50L);
      if (pet != null && pet.isValid() && ticks > 0) {
        AdaptApi.scheduler().runEntity(pet, () -> PetFx.breathSpent(pet, player, ticks));
      }
    }
  }
}
