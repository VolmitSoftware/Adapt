package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Set;

/**
 * Sorts a thrown potion's effects by what each would do to each creature, for True Pour: harm lands only on foes,
 * help only on everyone else, and the undead swap instant health and instant damage as vanilla does.
 */
final class PourSorting {
  /** What an effect does to a creature. */
  enum Result {
    HURT, HELP, NONE
  }

  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Set<Id> UNDEAD_IMMUNE = Set.of(Id.minecraft("poison"), Id.minecraft("regeneration"));
  private static final double INSTANT_HEAL = 4D;
  private static final double INSTANT_HARM = 6D;

  private PourSorting() {
  }

  /** What {@code effect} would do to {@code entity}. */
  static Result effectOutcome(EffectInstance effect, LivingRef entity) {
    Id type = effect.type();
    boolean undead = entity.has(EntityTrait.UNDEAD);
    if (undead && UNDEAD_IMMUNE.contains(type)) {
      return Result.NONE;
    }
    if (INSTANT_HEALTH.equals(type)) {
      return undead ? Result.HURT : Result.HELP;
    }
    if (INSTANT_DAMAGE.equals(type)) {
      return undead ? Result.HELP : Result.HURT;
    }
    EffectCategory category = AdaptApi.platform().host().registries().effectCategory(type);
    return category == EffectCategory.HARMFUL ? Result.HURT : Result.HELP;
  }

  /** Whether the thrower may fight {@code living} at {@code at}: a hostile mob, or a player outside the thrower's side. */
  static boolean isFoe(Adaptation<?> owner, PlayerRef thrower, LivingRef living, Loc at) {
    if (living.uuid().equals(thrower.uuid())) {
      return false;
    }
    if (living instanceof PlayerRef other) {
      return owner.canPVP(thrower, at) && TargetRules.harmable(owner, thrower, other);
    }
    return (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY)) && owner.canPVE(thrower, living)
        && TargetRules.harmable(owner, thrower, living) && !owner.isProtectedFriendly(thrower, living);
  }

  /** Lands {@code effect} on {@code target} at full potency when it does what the sort says; true when it landed. */
  static boolean apply(Adaptation<?> owner, PlayerRef thrower, LivingRef target, EffectInstance effect, Loc at,
                       int durationDivisor) {
    Result result = effectOutcome(effect, target);
    boolean foe = isFoe(owner, thrower, target, at);
    if (result == Result.NONE || (result == Result.HURT) != foe || !target.isValid() || target.isDead()) {
      return false;
    }
    Id type = effect.type();
    int scale = 1 << effect.amplifier();
    AdaptApi.scheduler().runEntity(target, () -> {
      if (INSTANT_HEALTH.equals(type)) {
        hit(thrower, target, INSTANT_HEAL * scale, result);
      } else if (INSTANT_DAMAGE.equals(type)) {
        hit(thrower, target, INSTANT_HARM * scale, result);
      } else {
        int ticks = effect.isInfinite() ? effect.durationTicks() : Math.max(1, effect.durationTicks() / durationDivisor);
        target.addEffect(EffectInstance.of(type, ticks, effect.amplifier()));
      }
    });
    return true;
  }

  private static void hit(PlayerRef thrower, LivingRef target, double amount, Result result) {
    if (result == Result.HELP) {
      target.heal(amount);
    } else {
      target.damage(amount, MAGIC, thrower);
    }
  }
}
