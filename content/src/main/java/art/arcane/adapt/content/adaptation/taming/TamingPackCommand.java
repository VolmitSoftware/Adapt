package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/** Keyed listeners for the moment the Beastmaster's Whistle or Alpha's Command sends a pack at a target. */
public final class TamingPackCommand {
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> LISTENERS = new ConcurrentHashMap<>();

  private TamingPackCommand() {
  }

  /** Hears every successful send with the owner and the target; a second call with the same key replaces the first. */
  public static void onCommand(Id key, BiConsumer<PlayerRef, LivingRef> listener) {
    LISTENERS.put(key, listener);
  }

  static void fire(PlayerRef owner, LivingRef target) {
    for (BiConsumer<PlayerRef, LivingRef> listener : LISTENERS.values()) {
      listener.accept(owner, target);
    }
  }
}
