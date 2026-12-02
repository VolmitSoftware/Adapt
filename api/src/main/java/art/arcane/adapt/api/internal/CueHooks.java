package art.arcane.adapt.api.internal;

import art.arcane.adapt.api.client.CueHook;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/** The registered {@link CueHook}s. The client runs them on every cue the server sends. */
@ApiStatus.Internal
public final class CueHooks {
  private static final List<CueHook> HOOKS = new CopyOnWriteArrayList<>();

  private CueHooks() {
  }

  public static CueHook.Registration register(CueHook hook) {
    Objects.requireNonNull(hook, "hook");
    HOOKS.add(hook);
    return () -> HOOKS.remove(hook);
  }

  /** The cue to draw after every hook ran, or null when one dropped it. A hook that throws is skipped. */
  public static @Nullable FxCue apply(FxCue cue, @Nullable Id skill, int entityId) {
    FxCue current = cue;
    for (CueHook hook : HOOKS) {
      try {
        current = hook.received(current, skill, entityId);
      } catch (RuntimeException failure) {
        continue;
      }
      if (current == null) {
        return null;
      }
    }
    return current;
  }
}
