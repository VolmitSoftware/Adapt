package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** A tinted line drawn from one creature back to another, as a life or siphon stream, on clients that play cues. */
final class DrawnLines {
  private DrawnLines() {
  }

  static void draw(ContentComponent owner, EntityRef from, EntityRef to, Rgb tint, @Nullable PlayerRef cause,
                   Consumer<FxEmitter> fallback) {
    Loc start = from.location().add(0D, from.height() * 0.6D, 0D);
    Loc end = to.location().add(0D, to.height() * 0.6D, 0D);
    FxArgs args = FxArgs.builder()
        .color("tint", tint)
        .number("dx", end.x() - start.x())
        .number("dy", end.y() - start.y())
        .number("dz", end.z() - start.z())
        .build();
    Fx.cue(owner, start, new FxCue(DiscoveryDeclarations.CUE_DRAWN_LINE, args), FxPriority.COMBAT, FxKind.AESTHETIC, cause, fallback);
  }
}
