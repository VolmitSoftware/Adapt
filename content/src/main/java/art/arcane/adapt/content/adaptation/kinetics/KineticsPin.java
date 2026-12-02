package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/** Heavy slowness from a spear hit, applied on the target's thread while the owning adaptation is registered. */
public final class KineticsPin {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  private final SimpleAdaptation<?> owner;

  public KineticsPin(SimpleAdaptation<?> owner) {
    this.owner = owner;
  }

  public void pin(PlayerRef p, LivingRef target, int durationTicks, int tier) {
    AdaptApi.scheduler().runEntity(target, () -> {
      if (owner.isRuntimeRegistered() && target.isValid()) {
        if (Declarations.registered()) {
          target.addEffect(EffectInstance.of(AdaptIds.Effects.PINNED, durationTicks, tier).withAmbient(true));
          AdaptAttributeService.get().applyTimed(target, owner.getId().toString(), "pinned",
              Attributes.MOVEMENT_SPEED, Math.max(-1.0D, -0.15D * (tier + 1)), AttributeOperation.ADD_MULTIPLIED_TOTAL,
              durationTicks);
          LayerPort.current().show(target, LayerSpec.of(KineticsMotionIds.LAYER_PIN).forTicks(durationTicks));
        } else {
          target.addEffect(EffectInstance.of(SLOWNESS, durationTicks, tier).withAmbient(true));
        }
        KineticsImpalePin.pinFx(owner, p, target.location().add(0D, target.height() * 0.5D, 0D));
      }
    });
  }
}
