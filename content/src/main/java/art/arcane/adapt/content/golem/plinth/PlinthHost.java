package art.arcane.adapt.content.golem.plinth;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Optional;
import java.util.function.Consumer;

public interface PlinthHost {
  int level(PlayerRef player, String adaptationId);

  boolean canStore(PlayerRef player, String adaptationId, Loc at);

  boolean canInfuse(PlayerRef player, String adaptationId, Loc at);

  Optional<PlinthCharge> chargeLevels(PlayerRef player, String adaptationId, int levels);

  FxEmitter fx(Loc at, FxPriority priority, FxKind kind, PlayerRef cause);

  FxTimeline timeline(Loc at, FxKind kind, PlayerRef cause);

  /** Cue {@code cue} at {@code at}; viewers without it get {@code fallback}. */
  default void cue(Loc at, FxCue cue, FxPriority priority, FxKind kind, PlayerRef cause, Consumer<FxEmitter> fallback) {
    fallback.accept(fx(at, priority, kind, cause));
  }

  /** Plays {@code sound} for {@code viewer} alone. */
  default void sound(PlayerRef viewer, Id sound, float volume, float pitch) {
  }

  void infused(PlayerRef player, Infusion infusion, Loc at);
}
