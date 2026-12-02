package art.arcane.adapt.engine.fx;

import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.UUID;

/** Private displays as client-drawn marks for viewers who draw them; every other viewer gets the wrapped port. */
final class MarkedDisplays implements ViewerDisplayPort {
  static final Rgb UNTINTED = new Rgb(255, 255, 255);
  private static final float LINE_PIXELS_PER_BLOCK = 32.0F;

  private final ViewerDisplayPort delegate;
  private final MarkFrames marks;

  MarkedDisplays(ViewerDisplayPort delegate, MarkFrames marks) {
    this.delegate = delegate;
    this.marks = marks;
  }

  ViewerDisplayPort delegate() {
    return delegate;
  }

  @Override
  public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                           Rgb glowColor, int durationTicks) {
    if (marks.renders(viewer)
        && marks.ghost(channel, key, viewer, location, block, ghostStyle(glowColor), Math.max(1, durationTicks))) {
      return true;
    }
    return delegate.showBlock(channel, key, viewer, location, block, glowColor, durationTicks);
  }

  @Override
  public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                          Rgb glowColor, double thickness, int durationTicks) {
    if (marks.renders(viewer)) {
      double safe = Double.isFinite(thickness) ? Math.max(0.015D, Math.min(0.5D, thickness)) : 0.05D;
      MarkStyle style = new MarkStyle(tint(glowColor), 1.0F, Math.max(1.0F, (float) safe * LINE_PIXELS_PER_BLOCK),
          false, glowColor != null);
      if (marks.line(channel, key, viewer, start, end, style, Math.max(1, durationTicks))) {
        return true;
      }
    }
    return delegate.showLine(channel, key, viewer, start, end, block, glowColor, thickness, durationTicks);
  }

  @Override
  public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                            Rgb glowColor, boolean inside, int durationTicks) {
    if (marks.renders(viewer)) {
      MarkStyle style = new MarkStyle(tint(glowColor), 0.25F, 2.0F, true, glowColor != null);
      if (marks.box(channel, key, viewer, minimum, size, style, Math.max(1, durationTicks))) {
        return true;
      }
    }
    return delegate.showCuboid(channel, key, viewer, minimum, size, block, glowColor, inside, durationTicks);
  }

  @Override
  public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                                     Rgb glowColor) {
    if (marks.renders(viewer) && marks.ghost(channel, key, viewer, location, block, ghostStyle(glowColor), 0)) {
      return true;
    }
    return delegate.showPersistentBlock(channel, key, viewer, location, block, glowColor);
  }

  @Override
  public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
    return marks.isShowing(channel, key, viewerId, location) || delegate.isShowing(channel, key, viewerId, location);
  }

  @Override
  public void clearViewer(String channel, UUID viewerId) {
    marks.clearViewer(channel, viewerId);
    delegate.clearViewer(channel, viewerId);
  }

  @Override
  public void clearViewerKey(String channel, String key, UUID viewerId) {
    marks.clearViewerKey(channel, key, viewerId);
    delegate.clearViewerKey(channel, key, viewerId);
  }

  @Override
  public void clearChannel(String channel) {
    marks.clearChannel(channel);
    delegate.clearChannel(channel);
  }

  private static MarkStyle ghostStyle(Rgb glowColor) {
    return new MarkStyle(tint(glowColor), 1.0F, 2.0F, false, glowColor != null);
  }

  private static Rgb tint(Rgb glowColor) {
    return glowColor == null ? UNTINTED : glowColor;
  }
}
