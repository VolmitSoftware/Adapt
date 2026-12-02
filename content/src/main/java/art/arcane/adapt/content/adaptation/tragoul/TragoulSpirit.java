package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * The spirit form a defied killing blow leaves behind: the hit is cancelled, the player stays at 1 HP, turns invisible
 * and resistant for the spirit's duration, and mobs hunting them lose their target.
 */
public final class TragoulSpirit {
  public static final Id INVISIBILITY = Id.minecraft("invisibility");
  public static final Id RESISTANCE = Id.minecraft("resistance");

  private TragoulSpirit() {
  }

  public static void enter(Adaptation<?> owner, PlayerRef p, EntityDamageEvent e, int spiritTicks,
                           int resistanceAmplifier, double clearRadius) {
    e.setCancelled(true);
    p.setHealth(1.0);
    if (TragoulCues.registered()) {
      enterRegistered(p, spiritTicks, resistanceAmplifier);
    } else {
      p.addEffect(EffectInstance.of(INVISIBILITY, spiritTicks, 0).withAmbient(true).withParticles(false));
      p.addEffect(EffectInstance.of(RESISTANCE, spiritTicks, resistanceAmplifier).withAmbient(true).withParticles(false));
    }

    for (EntityRef entity : p.nearbyEntities(clearRadius, clearRadius, clearRadius)) {
      if (!(entity instanceof MobRef mob) || !isTargeting(mob, p)) {
        continue;
      }

      AdaptApi.scheduler().runEntity(mob, () -> {
        if (mob.isValid() && isTargeting(mob, p)) {
          mob.setTarget(null);
        }
      });
    }

    TragoulLastRites.spiritEnterFx(owner, p, clearRadius);
    AdaptApi.scheduler().runEntity(p, () -> TragoulLastRites.spiritExitFx(owner, p), spiritTicks);
  }

  /**
   * Spirit form as its own effect: the player stays visible as a translucent grey spirit with a soul-flame outline,
   * and mobs cannot acquire them while it lasts.
   */
  private static void enterRegistered(PlayerRef p, int spiritTicks, int resistanceAmplifier) {
    p.addEffect(EffectInstance.of(TragOulDeclarations.SPIRIT.id(), spiritTicks, 0).withAmbient(true).withParticles(false));
    p.addEffect(EffectInstance.of(RESISTANCE, spiritTicks, resistanceAmplifier).withAmbient(true).withParticles(false)
        .withIcon(false));
    TragoulCues.layer(p, LayerSpec.of(TragOulDeclarations.LAYER_SPIRIT).forTicks(spiritTicks));
  }

  /** Whether a player is in registered spirit form, which no mob may acquire. */
  public static boolean isSpirit(LivingRef entity) {
    return entity instanceof PlayerRef && TragoulCues.registered() && entity.hasEffect(TragOulDeclarations.SPIRIT.id());
  }

  /** Cancels a mob acquiring a player in spirit form. */
  public static void keepHidden(EntityTargetEvent e) {
    if (e.target() != null && isSpirit(e.target())) {
      e.setCancelled(true);
    }
  }

  private static boolean isTargeting(MobRef mob, PlayerRef player) {
    EntityRef target = mob.target();
    return target != null && target.uuid().equals(player.uuid());
  }
}
