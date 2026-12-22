package art.arcane.adapt.api.ability;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * Damage an ability deals in a player's name, such as a shockwave or a thrown block. The server reports it as that
 * player's attack, so protection, kill credit and combat XP treat it as theirs, but no adaptation reads it as a melee
 * hit: melee upgrades, on-hit procs and attack contexts skip it. Call on the target's thread.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class AbilityDamage {
  private AbilityDamage() {
  }

  /**
   * Deals {@code amount} damage to {@code target}, attributed to {@code source}, for a strike that lands once per
   * trigger. It lands in full even inside the hurt cooldown of a hit the target just took, and leaves that cooldown as
   * it was, so the next hit is weighed against the hit before the strike. Armor, effects, enchantments and a raised
   * shield still apply. Needs a running core.
   */
  public static void deal(LivingRef target, double amount, EntityRef source) {
    Engine.bridge().combat().dealAbilityDamage(Objects.requireNonNull(target, "target"), amount,
        Objects.requireNonNull(source, "source"));
  }

  /**
   * {@link #deal} as the vanilla damage type {@code damageType}, such as {@code minecraft:magic} or
   * {@code minecraft:in_fire}, credited to {@code source}. It goes through the damage event like {@code deal}, so
   * protection, PvP and the armor rules of that type apply. A type the server does not know lands as plain damage from
   * {@code source}. Needs a running core.
   */
  public static void dealAs(LivingRef target, double amount, Id damageType, PlayerRef source) {
    Engine.bridge().combat().dealAbilityDamageAs(Objects.requireNonNull(target, "target"), amount,
        Objects.requireNonNull(damageType, "damageType"), Objects.requireNonNull(source, "source"));
  }

  /**
   * Deals {@code amount} damage to {@code target}, attributed to {@code source}, for a strike that repeats on one
   * target, such as a bleed, a burn or several clods. It takes the hurt cooldown like any other hit: inside it, only
   * what it has above the hit that opened the cooldown lands. Needs a running core.
   */
  public static void repeat(LivingRef target, double amount, EntityRef source) {
    Engine.bridge().combat().repeatAbilityDamage(Objects.requireNonNull(target, "target"), amount,
        Objects.requireNonNull(source, "source"));
  }

  /**
   * Turns a melee hit into an ability's fixed strike of {@code amount}: the hit's damage is replaced, the victim's
   * armor and protection still apply, and from here on no adaptation reads the hit as a melee hit, so nothing adds to
   * or multiplies it. Call it from a {@code LOWEST} handler so every later priority sees the hit as fixed.
   */
  public static void fix(EntityDamageByEntityEvent hit, double amount) {
    Objects.requireNonNull(hit, "hit");
    hit.setDamage(amount);
    hit.setIgnoreReductions(false);
    Engine.bridge().combat().fixHit(hit.dispatchId());
  }

  /**
   * True once an ability fixed {@code hit}, for a damage handler outside the attack contexts that must not add to or
   * scale it.
   */
  public static boolean fixed(EntityDamageByEntityEvent hit) {
    return Engine.bridge().combat().hitFixed(Objects.requireNonNull(hit, "hit").dispatchId());
  }

  /** True on the thread that is dealing ability damage right now, for a damage handler that must skip it. */
  public static boolean dealing() {
    return Engine.bridge().combat().dealingAbilityDamage();
  }
}
