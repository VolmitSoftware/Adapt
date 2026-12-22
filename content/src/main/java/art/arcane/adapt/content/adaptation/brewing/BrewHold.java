package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Raises, restores or shortens a player's own running brewed effect, moving the end tick {@link Brews#runningBrews}
 * counts it to along with it. Effects the player did not drink from their own brew are never touched.
 */
public final class BrewHold {
  private BrewHold() {
  }

  /** Replaces the player's own running brew of {@code type} with {@code amplifier} for {@code ticks}; false when there is none. */
  public static boolean retime(PlayerRef player, Id type, int amplifier, int ticks) {
    if (ticks <= 0 || Brews.ownBrew(player, type) == null) {
      return false;
    }
    EffectInstance running = player.effect(type);
    EffectInstance replaced = EffectInstance.of(type, ticks, Math.max(0, amplifier));
    if (running != null) {
      replaced = replaced.withAmbient(running.ambient()).withParticles(running.particles()).withIcon(running.icon());
    }
    player.removeEffect(type);
    player.addEffect(replaced);
    return Brews.holdBrew(player, type, ticks);
  }

  /** Gives the player's own running brew of {@code type} again at its brewed level and full brewed length. */
  public static boolean refill(PlayerRef player, Id type) {
    EffectInstance brewed = Brews.ownBrew(player, type);
    return brewed != null && retime(player, type, brewed.amplifier(), brewed.durationTicks());
  }
}
