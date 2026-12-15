package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Shadowmeld's short, quietly refreshed invisibility. Where the veil is registered content it is the veil instead: a
 * true hide with armor and held items hidden, and the owner's own faded view.
 */
public final class StealthVeil {
  private static final int INVISIBILITY_REFRESH_TICKS = 40;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  private StealthVeil() {
  }

  /** Renews the invisibility when it runs low, leaving a longer effect alone. */
  public static boolean veil(PlayerRef player) {
    EffectInstance current = player.effect(StealthFx.hide());
    if (current != null && (current.durationTicks() == EffectInstance.INFINITE || current.durationTicks() > INVISIBILITY_REFRESH_TICKS + 5)) {
      concealEquipment(player, INVISIBILITY_REFRESH_TICKS);
      return false;
    }
    return apply(player, INVISIBILITY_REFRESH_TICKS, 0);
  }

  public static boolean apply(PlayerRef player, int ticks, int amplifier) {
    EffectInstance current = player.effect(StealthFx.hide());
    if (current != null && (current.durationTicks() == EffectInstance.INFINITE
        || current.durationTicks() > ticks && current.amplifier() >= amplifier)) {
      concealEquipment(player, ticks);
      return false;
    }
    boolean applied = player.addEffect(EffectInstance.of(StealthFx.hide(), ticks, amplifier)
        .withParticles(false).withIcon(false));
    if (applied || player.hasEffect(StealthFx.hide())) {
      concealEquipment(player, ticks);
    }
    return applied;
  }

  static void concealEquipment(PlayerRef player, int ticks) {
    if (AdaptApi.content().skill(SkillStealth.ID).orElse(null) instanceof SkillStealth stealth) {
      stealth.veiledEquipment().conceal(player, ticks);
    }
  }

  static void restoreEquipment(PlayerRef player) {
    if (AdaptApi.content().skill(SkillStealth.ID).orElse(null) instanceof SkillStealth stealth) {
      stealth.veiledEquipment().restoreIfVisible(player);
    }
  }

  /** End a timed concealment without cutting short a longer or stronger effect. */
  public static void endTimed(PlayerRef player, int ticks) {
    Id hide = StealthFx.hide();
    EffectInstance effect = player.effect(hide);
    if (effect != null && effect.amplifier() == 0 && effect.durationTicks() != EffectInstance.INFINITE
        && effect.durationTicks() <= ticks) {
      player.removeEffect(hide);
    }
    restoreEquipment(player);
  }

  /** Removes the veil, leaving longer or stronger invisibility from other sources alone. */
  public static void unveil(PlayerRef player) {
    EffectInstance veil = player.effect(AdaptIds.Effects.VEIL);
    if (veil != null && veil.durationTicks() != EffectInstance.INFINITE && veil.durationTicks() <= INVISIBILITY_REFRESH_TICKS + 5) {
      player.removeEffect(AdaptIds.Effects.VEIL);
    }
    EffectInstance current = player.effect(INVISIBILITY);
    if (current != null && current.amplifier() == 0 && current.durationTicks() != EffectInstance.INFINITE
        && current.durationTicks() <= INVISIBILITY_REFRESH_TICKS + 5) {
      player.removeEffect(INVISIBILITY);
    }
    restoreEquipment(player);
  }
}
