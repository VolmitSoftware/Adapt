package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * The Mastery of Grapple, Disarm, Shockwave Clap and Pressure Point: a grabbed player is weakened while held, a grabbed
 * mob is disarmed, and a throw lands with Grapple's masterwork shockwave.
 */
public final class Wrestler {
  public static final Id ID = Id.adapt("unarmed/wrestler");
  public static final List<Id> MEMBERS = List.of(UnarmedGrapple.ID, UnarmedDisarm.ID, UnarmedShockwaveClap.ID,
      UnarmedPressurePoint.ID);

  private Wrestler() {
  }

  /** {@code p} grabbed {@code victim} for up to {@code heldMillis} through {@code owner}'s grab. */
  static void grabbed(Adaptation<?> owner, PlayerRef p, LivingRef victim, long heldMillis) {
    if (!owner.mastery(p, ID)) {
      return;
    }
    if (victim instanceof PlayerRef) {
      if (AdaptApi.content().adaptation(UnarmedGrapple.ID).orElse(null) instanceof UnarmedGrapple grapple) {
        victim.addEffect(EffectInstance.of(UnarmedPressure.WEAKNESS, (int) Math.max(1L, heldMillis / 50L),
            grapple.wrestlerWeaknessAmplifier()).withParticles(false));
      }
    } else if (AdaptApi.content().adaptation(UnarmedDisarm.ID).orElse(null) instanceof UnarmedDisarm disarm) {
      disarm.disarmGrabbed(p, victim);
    }
  }
}
