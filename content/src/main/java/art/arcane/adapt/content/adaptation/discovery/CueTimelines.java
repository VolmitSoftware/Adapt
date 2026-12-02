package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/** A cue that stands in for a server timeline: attached where clients play it, else the timeline runs as before. */
public final class CueTimelines {
  private CueTimelines() {
  }

  public static void follow(ContentComponent owner, EntityRef entity, Id cue, FxArgs args, FxKind kind,
                            @Nullable PlayerRef cause, int ticks, Runnable timeline) {
    FxAttach attach = Fx.attach(owner, entity, new FxCue(cue, args), kind, cause);
    if (attach == null || !attach.active()) {
      timeline.run();
      return;
    }
    AdaptApi.scheduler().runEntity(entity, attach::end, Math.max(1, ticks), attach::end);
  }

  public static void follow(ContentComponent owner, EntityRef entity, Id cue, FxKind kind, @Nullable PlayerRef cause,
                            int ticks, Runnable timeline) {
    follow(owner, entity, cue, FxArgs.EMPTY, kind, cause, ticks, timeline);
  }
}
