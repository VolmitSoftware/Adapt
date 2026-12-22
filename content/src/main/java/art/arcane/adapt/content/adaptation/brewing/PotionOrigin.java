package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Whether a running effect came from a potion, read from {@link PotionRecord}, so beacon, conduit and adaptation
 * effects are skipped. {@link #mark} adds an effect a potion gave by a path that posts no potion event.
 */
public final class PotionOrigin {
  private PotionOrigin() {
  }

  /** Records {@code player}'s running {@code effect} as one a potion gave; no-op when it is not running. */
  public static void mark(PlayerRef player, Id effect) {
    EffectInstance running = player.effect(effect);
    if (running != null) {
      PotionRecord.record(player, List.of(running), 1D);
    }
  }

  /** True when {@code player} runs {@code effect} and it came from a drunk, splashed or breathed potion. */
  public static boolean fromPotion(PlayerRef player, Id effect) {
    return player.effect(effect) != null && PotionRecord.given(player, effect) != null;
  }
}
