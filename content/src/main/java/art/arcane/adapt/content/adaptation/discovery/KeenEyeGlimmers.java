package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.player.PlayerSection;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** The chests and spawners Keen Eye already counted for a player, oldest first, kept in the player's save. */
public final class KeenEyeGlimmers {
  private static volatile PlayerSection<KeenEyeGlimmers> section;

  private List<String> seen = new ArrayList<>();
  private transient LinkedHashSet<String> index;

  /** Declares the section {@code adapt:keen_eye}; the built-in addon calls this as it registers. */
  public static void declare(ContentRegistrar registrar) {
    section = registrar.playerSection("keen_eye", KeenEyeGlimmers.class, KeenEyeGlimmers::new);
  }

  /** The section, or null before the built-in addon registered. */
  static PlayerSection<KeenEyeGlimmers> section() {
    return section;
  }

  /** Records {@code key}; false when it was already counted. Past {@code cap} the oldest keys are forgotten. */
  public synchronized boolean remember(String key, int cap) {
    if (seen == null) {
      seen = new ArrayList<>();
    }
    if (index == null) {
      index = new LinkedHashSet<>(seen);
    }
    if (!index.add(key)) {
      return false;
    }
    seen.add(key);
    int limit = Math.max(1, cap);
    if (seen.size() > limit) {
      List<String> forgotten = seen.subList(0, seen.size() - limit);
      forgotten.forEach(index::remove);
      forgotten.clear();
    }
    return true;
  }

  public synchronized int size() {
    return seen == null ? 0 : seen.size();
  }
}
