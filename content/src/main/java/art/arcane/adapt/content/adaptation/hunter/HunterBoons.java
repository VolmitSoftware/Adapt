package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Hunter's struck boons fired by abilities that stand in for a hit. */
public final class HunterBoons {
  static final long CADENCE_MILLIS = 2000L;
  private static final Id MOB_ATTACK = Id.minecraft("mob_attack");
  private static final Map<UUID, Long> LAST_FIRED = new ConcurrentHashMap<>();

  private HunterBoons() {
  }

  /**
   * Grants the struck boons as if the player was hit for {@code asDamage}, at most once every 2 s: Blood Frenzy when
   * held, else every original struck adaptation the player has learned, each under its own rules. Callers skip
   * farmed attackers.
   */
  public static void fireStruck(PlayerRef p, double asDamage) {
    long now = System.currentTimeMillis();
    Long last = LAST_FIRED.get(p.uuid());
    if (last != null && now - last < CADENCE_MILLIS) {
      return;
    }
    LAST_FIRED.values().removeIf((Long at) -> now - at >= CADENCE_MILLIS);
    LAST_FIRED.put(p.uuid(), now);

    if (AdaptApi.content().adaptation(BloodFrenzy.ID).orElse(null) instanceof BloodFrenzy frenzy && frenzy.isEnabled()
        && frenzy.getActiveLevel(p) > 0) {
      double after = Math.max(0D, p.health() - Math.max(0D, asDamage));
      frenzy.frenzy(p, p.maxHealth() <= 0D ? 1D : after / p.maxHealth(), BloodFrenzy.Cause.ABILITY, true);
      return;
    }

    EntityDamageEvent hit = new EntityDamageEvent(p, DamageCause.ENTITY_ATTACK, MOB_ATTACK, Math.max(0D, asDamage),
        FinalDamage.IDENTITY);
    for (Id id : HunterStruck.STRUCK) {
      Adaptation<?> adaptation = AdaptApi.content().adaptation(id).orElse(null);
      if (adaptation == null || !adaptation.isEnabled() || adaptation.getActiveLevel(p) <= 0) {
        continue;
      }
      switch (adaptation) {
        case HunterStrength strength -> strength.on(hit);
        case HunterSpeed speed -> speed.on(hit);
        case HunterRegen regen -> regen.on(hit);
        case HunterResistance resistance -> resistance.on(hit);
        case HunterInvis invis -> invis.on(hit);
        case HunterJumpBoost jump -> jump.on(hit);
        case HunterLuck luck -> luck.on(hit);
        default -> {
        }
      }
    }
  }
}
