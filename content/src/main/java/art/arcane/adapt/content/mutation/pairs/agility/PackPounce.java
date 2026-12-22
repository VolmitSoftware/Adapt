package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Both commands share a single first bite per pet. Changing orders replaces the old target and bonus. */
final class PackPounce {
  private static final Id SPEED = Id.minecraft("speed");
  private static final int WINDOW = 60;
  private static final Map<UUID, Order> BITES = new ConcurrentHashMap<>();

  private record Order(PairAbility<?> source, PlayerRef owner, UUID target, double bonus, long expires) {
  }

  private PackPounce() {
  }

  static void clear(PairAbility<?> source) {
    BITES.values().removeIf((Order order) -> order.source() == source);
  }

  private static boolean eligible(PairAbility<?> source, PlayerRef owner, MobRef mob) {
    return owner.isOnline() && !owner.isDead() && mob.isValid() && !mob.isDead()
        && owner.location().sameWorld(mob.location()) && !TargetRules.claimed(mob)
        && source.getActiveDamageLevel(owner, mob) > 0 && TargetRules.harmable(source, owner, mob)
        && !Mutations.farmed(owner, mob);
  }

  static boolean send(PairAbility<?> source, PlayerRef owner, MobRef target, double radius, double bonus) {
    if (!eligible(source, owner, target)) {
      return false;
    }
    boolean launched = false;
    for (LivingRef pet : TamePets.combatPets(owner, radius)) {
      if (!(pet instanceof MobRef wolf) || pet.isDead() || !pet.isValid() || !AdaptApi.scheduler().owns(pet)
          || pet.location().position().subtract(owner.location().position()).lengthSquared() > radius * radius) {
        continue;
      }
      Loc from = pet.location().add(0D, pet.height() * 0.6D, 0D);
      Loc toward = target.location().add(0D, target.height() * 0.5D, 0D);
      Vec3 line = toward.position().subtract(from.position());
      if (line.lengthSquared() < 0.01D || pet.world().rayTraceBlockHit(from.position(), line.normalize(),
          line.length(), false) != null) {
        continue;
      }
      wolf.setTarget(target);
      if (wolf.target() == null || !target.uuid().equals(wolf.target().uuid())) {
        continue;
      }
      pet.addEffect(EffectInstance.of(SPEED, WINDOW, 1).withParticles(false));
      TamePets.leap(pet, toward.add(0D, Math.min(3D, line.length() * 0.22D), 0D),
          Math.max(0.55D, Math.min(2.25D, line.length() * 0.17D)));
      Order order = new Order(source, owner, target.uuid(), bonus, AgilityMoves.now() + WINDOW);
      UUID id = pet.uuid();
      BITES.put(id, order);
      AdaptApi.scheduler().runEntity(owner, () -> BITES.remove(id, order), WINDOW,
          () -> BITES.remove(id, order));
      launched = true;
    }
    return launched;
  }

  static void bite(PairAbility<?> source, EntityDamageByEntityEvent hit) {
    if (BITES.isEmpty() || hit.isCancelled() || hit.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(hit.damager() instanceof MobRef pet) || !(hit.entity() instanceof MobRef target)) {
      return;
    }
    Order order = BITES.get(pet.uuid());
    if (order == null || order.source() != source || !order.target().equals(target.uuid())
        || !BITES.remove(pet.uuid(), order) || order.expires() < AgilityMoves.now()
        || !AdaptApi.scheduler().owns(order.owner()) || !TamePets.isOwnedPet(pet, order.owner().uuid())
        || !eligible(source, order.owner(), target) || hit.damage() <= 0D) {
      return;
    }
    hit.setDamage(hit.damage() * (1D + order.bonus()));
    Vec3 push = target.location().position().subtract(pet.location().position()).withY(0D);
    if (push.lengthSquared() > 0.01D && !TargetRules.isBoss(target)) {
      target.setVelocity(push.normalize().multiply(0.52D).withY(0.23D));
    }
  }
}
