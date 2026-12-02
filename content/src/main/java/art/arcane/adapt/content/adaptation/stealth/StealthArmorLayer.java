package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.RegistryKind;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Ghost's Armor's layer: armor points that build up over time and all break on the next hit. Where static layers are
 * drawn, the plates show over the armor in step with the amount and shatter when it breaks.
 */
public final class StealthArmorLayer {
  private static final String SLOT_ARMOR = "armor";
  private static final Id BYPASSES_ARMOR = Id.minecraft("bypasses_armor");

  private StealthArmorLayer() {
  }

  public static double nextArmorAmount(double current, double maximum, double increment) {
    double safeMaximum = clampArmor(maximum);
    double safeCurrent = Math.min(clampArmor(current), safeMaximum);
    double safeIncrement = Double.isFinite(increment) ? Math.max(0D, increment) : 0D;
    return Math.min(safeMaximum, safeCurrent + safeIncrement);
  }

  public static boolean isConsumableCharge(double storedArmor) {
    return storedArmor > 0.1D;
  }

  public static double clampArmor(double value) {
    return Double.isFinite(value) ? Math.max(0D, Math.min(20D, value)) : 0D;
  }

  /** Adds {@code increment} armor up to {@code maximum}, applies it and returns the new amount. */
  public static double charge(Adaptation<?> owner, PlayerRef player, double current, double maximum, double increment) {
    double amount = nextArmorAmount(current, maximum, increment);
    if (amount > 0D) {
      AdaptAttributeService.get().apply(player, owner.getId().toString(), SLOT_ARMOR, Attributes.ARMOR, amount,
          AttributeOperation.ADD_VALUE);
      UnarmedFx.layer(player, layer(owner), plates(amount, maximum), null, 0, null);
    }
    return amount;
  }

  public static boolean bypassesArmor(EntityDamageEvent event) {
    return AdaptApi.platform().host().registries().isTagged(RegistryKind.DAMAGE_TYPE, BYPASSES_ARMOR, event.damageType());
  }

  public static void clear(Adaptation<?> owner, PlayerRef player) {
    AdaptAttributeService.get().remove(player, owner.getId().toString(), SLOT_ARMOR, Attributes.ARMOR);
    if (LayerPort.current().showing(player, layer(owner))) {
      LayerPort.current().hide(player, layer(owner));
      Fx.cue(owner, player, FxCue.of(StealthDeclarations.cue("ghost_shatter")), FxPriority.COMBAT, FxKind.AESTHETIC,
          player, (FxEmitter fx) -> {
          });
    }
  }

  /** Hides {@code owner}'s plates without the shatter, for when the ability goes away. */
  static void hide(Adaptation<?> owner, PlayerRef player) {
    if (LayerPort.current().showing(player, layer(owner))) {
      LayerPort.current().hide(player, layer(owner));
    }
  }

  /** Ghost's Armor's own plates, or a second set for an ability that builds another layer beside them. */
  static Id layer(Adaptation<?> owner) {
    if (owner instanceof StealthGhostArmor || owner instanceof UmbralForm) {
      return AdaptIds.Layers.STEALTH_GHOST_PLATES;
    }
    return LayerLook.declare(Id.adapt(AdaptIds.Layers.STEALTH_GHOST_PLATES.path() + "_"
        + owner.getId().path().replace('/', '_')), LayerLook.of(AdaptIds.Layers.STEALTH_GHOST_PLATES));
  }

  /** How many of ten plates show for {@code amount} of {@code maximum} armor. */
  public static int plates(double amount, double maximum) {
    if (!(maximum > 0D)) {
      return 0;
    }
    return (int) Math.max(0L, Math.min(10L, Math.round(10D * clampArmor(amount) / clampArmor(maximum))));
  }
}
