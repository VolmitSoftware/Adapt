package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** The resource pack tier of the Discovery and Golemancy cues: one tinted pack part held at a point, then faded. */
final class GolemFx {
  private static final double REACH = 32D;
  private static final int FADE_TICKS = 6;

  private GolemFx() {
  }

  /** One {@code look} part {@code size} blocks across at {@code at}, shown for {@code holdTicks} and faded. */
  static void part(ContentComponent owner, @Nullable PlayerRef cause, Loc at, PackLook look, Rgb tint, double size,
                   int holdTicks) {
    PackScene scene = PackScene.open(owner, at, REACH, holdTicks + FADE_TICKS + 4, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), Quat.IDENTITY, 0D);
    scene.show();
    scene.later(holdTicks, () -> scene.end(FADE_TICKS, 1D));
  }
}
