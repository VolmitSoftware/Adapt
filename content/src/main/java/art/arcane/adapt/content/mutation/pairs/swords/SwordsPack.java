package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** The pack tier of the Swords pair effects: one baked look for pack viewers who draw no cues. */
final class SwordsPack {
  static final double REACH = 48D;

  private SwordsPack() {
  }

  /** One {@code look} {@code size} blocks across at {@code at}, held {@code ticks} and faded out; null when no one sees it. */
  static @Nullable PackScene card(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look,
                                  @Nullable Rgb tint, double size, int ticks) {
    return card(owner, at, cause, look, tint, size, ticks, DisplayRig::fallbackViewer);
  }

  /** As {@link #card(ContentComponent, Loc, PlayerRef, PackLook, Rgb, double, int)}, for {@code player} alone. */
  static @Nullable PackScene own(ContentComponent owner, Loc at, PlayerRef player, PackLook look, @Nullable Rgb tint,
                                 double size, int ticks) {
    return card(owner, at, player, look, tint, size, ticks,
        (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()) && DisplayRig.fallbackViewer(viewer));
  }

  private static @Nullable PackScene card(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look,
                                          @Nullable Rgb tint, double size, int ticks, Predicate<PlayerRef> audience) {
    if (!PackScene.viewerNear(at, REACH)) {
      return null;
    }
    PackScene scene = PackScene.open(owner, at, REACH, ticks + 12, FxKind.AESTHETIC, cause, 1D, audience);
    if (scene == null) {
      return null;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), Quat.IDENTITY, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
    return scene;
  }

  /** The point {@code height} above the feet and {@code side} blocks toward the main hand. */
  static Loc mainHand(PlayerRef player, double height, double side) {
    Vec3 out = FxAnchors.side(player, Hand.MAIN_HAND);
    return player.location().add(out.x() * side, height, out.z() * side);
  }
}
