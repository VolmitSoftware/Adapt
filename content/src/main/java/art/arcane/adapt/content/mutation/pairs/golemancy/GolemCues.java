package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Cue arguments the Golemancy pair abilities share. */
final class GolemCues {
  private GolemCues() {
  }

  /** A thread of {@code particle} from the cue's anchor {@code from} to {@code to}. */
  static FxCue tether(Loc from, Loc to, Id particle) {
    Vec3 path = to.position().subtract(from.position());
    return new FxCue(GolemancyDeclarations.CUE_TETHER, FxArgs.builder()
        .number("dx", path.x())
        .number("dy", path.y())
        .number("dz", path.z())
        .id("particle", particle)
        .build());
  }
}
