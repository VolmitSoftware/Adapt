package art.arcane.adapt.content.golem;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The animus ring that runs out over the ground from a statue as it shuts or bursts, and from a golem or node as it
 * takes a change. A modded client draws it from its cue as a rune mesh; a client with the resource pack sees the pack's
 * ring model on an item display.
 */
public final class GolemRings {
  public static final Rgb ANIMUS = Rgb.of(0x7FE8D8);
  static final int EDGE_TICKS = 8;
  private static final double REACH = 48D;
  private static final double FLOOR = 0.03D;
  private static final double EDGE_FROM = 0.5D;
  private static final double EDGE_TO = 1.3D;
  private static final Brightness LIT = new Brightness(15, 15);

  private GolemRings() {
  }

  /** The edge ring running out over the ground from {@code at}. */
  public static void edge(ContentComponent owner, Loc at, @Nullable PlayerRef cause) {
    Fx.cue(owner, at, FxCue.of(GolemancyDeclarations.CUE_STASIS), FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter ignored) -> {
        });
    if (!DisplayRig.anyViewer(at, REACH, PackLook::viewer)) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, at.withRotation(0F, 0F), REACH, EDGE_TICKS + 6, FxKind.AESTHETIC, cause,
        PackLook::viewer);
    ItemRef look = PackLook.EDGE_RING.item(ANIMUS, 0);
    ItemDisplayRef edge = rig == null || look == null ? null : rig.item(look, flat(EDGE_FROM), Billboard.FIXED, LIT);
    if (rig == null || edge == null) {
      if (rig != null) {
        rig.close();
      }
      return;
    }
    RigTimeline timeline = RigTimeline.on(rig);
    timeline.track(edge).scale(EDGE_TICKS, new Vec3(EDGE_TO, 1D, EDGE_TO), Ease.OUT_QUAD);
    timeline.at(3, () -> fade(edge, 1)).at(6, () -> fade(edge, 2)).start();
  }

  private static Transform flat(double radius) {
    return new Transform(new Vec3(0D, FLOOR, 0D), Quat.IDENTITY, new Vec3(radius, 1D, radius), Quat.IDENTITY);
  }

  private static void fade(ItemDisplayRef part, int fade) {
    ItemRef item = PackLook.EDGE_RING.item(ANIMUS, fade);
    if (item != null && part.isValid()) {
      part.setItem(item);
    }
  }
}
