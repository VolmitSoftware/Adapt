package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.AdaptApi;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class GolemRunes {
  private static final AtomicReference<Augments> AUGMENTS = new AtomicReference<>();
  private static final AtomicBoolean FAILURE_LOGGED = new AtomicBoolean();

  private GolemRunes() {
  }

  public static void register(Augments augments) {
    AUGMENTS.set(Objects.requireNonNull(augments));
    FAILURE_LOGGED.set(false);
  }

  public static boolean unregister(Augments augments) {
    return AUGMENTS.compareAndSet(augments, null);
  }

  public static GolemRuneEffects effects(GolemHandle handle) {
    Augments current = AUGMENTS.get();
    if (current == null) {
      return GolemRuneEffects.NONE;
    }
    try {
      return Objects.requireNonNull(current.effects(handle), "Runic Augments returned no rune effects");
    } catch (RuntimeException failure) {
      if (FAILURE_LOGGED.compareAndSet(false, true)) {
        AdaptApi.log().error("Rune effects failed for bound golem " + handle.id() + "; its runes are treated as inert.", failure);
      }
      return GolemRuneEffects.NONE;
    }
  }

  public static GolemRuneLayout layout(GolemBody body, UUID owner, boolean masterwork) {
    Augments current = AUGMENTS.get();
    return current == null ? GolemRuneLayout.NONE : current.layout(body, owner, masterwork);
  }

  /** The aspects whose runes do nothing in a {@code body} golem; empty while Runic Augments is not running. */
  public static Set<GolemRuneType> blocked(GolemBody body) {
    Augments current = AUGMENTS.get();
    return current == null ? Set.of() : current.blocked(body);
  }

  public static List<String> describe(GolemRune rune, GolemMastery.Perks perks) {
    Augments current = AUGMENTS.get();
    if (current == null) {
      return List.of();
    }
    try {
      return Objects.requireNonNull(current.describe(rune, perks), "Runic Augments returned no rune description");
    } catch (RuntimeException failure) {
      if (FAILURE_LOGGED.compareAndSet(false, true)) {
        AdaptApi.log().error("Rune description failed for " + rune + "; its effects are omitted from the tooltip.", failure);
      }
      return List.of();
    }
  }

  public static List<String> describeSlotted(List<GolemRune> runes, GolemRuneLayout layout, int index, GolemMastery.Perks perks) {
    Augments current = AUGMENTS.get();
    if (current == null) {
      return List.of();
    }
    try {
      return Objects.requireNonNull(current.describeSlotted(runes, layout, index, perks), "Runic Augments returned no rune stack description");
    } catch (RuntimeException failure) {
      if (FAILURE_LOGGED.compareAndSet(false, true)) {
        AdaptApi.log().error("Rune stack description failed for slot " + index + "; its effects are omitted from the tooltip.", failure);
      }
      return List.of();
    }
  }

  public static int channels(GolemHandle handle) {
    return effects(handle).channels(handle.state().channels());
  }

  public interface Augments {
    GolemRuneLayout layout(GolemBody body, UUID owner, boolean masterwork);

    Set<GolemRuneType> blocked(GolemBody body);

    GolemRuneEffects effects(GolemHandle handle);

    List<String> describe(GolemRune rune, GolemMastery.Perks perks);

    List<String> describeSlotted(List<GolemRune> runes, GolemRuneLayout layout, int index, GolemMastery.Perks perks);
  }
}
