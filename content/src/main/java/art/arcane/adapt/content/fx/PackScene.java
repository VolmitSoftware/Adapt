package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * An effect drawn with the resource pack's models for the players who loaded it: a few item displays round a
 * {@link DisplayRig}'s anchor, each one whole shell, ring, hoop or card. The client eases every move, so a part
 * costs one update per change: it grows out of the centre, turns about its own axis while it holds, and fades out
 * through the model's weaker copies. Players without the pack never see it; give them a block rig.
 */
public final class PackScene {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final double GONE = 0.02D;

  private final DisplayRig rig;
  private final List<Part> parts = new ArrayList<>();
  private int stepTicks = 10;
  private double grown;
  private boolean started;
  private boolean ending;

  private PackScene(DisplayRig rig, double startSize) {
    this.rig = rig;
    this.grown = startSize;
  }

  /**
   * A scene at {@code anchor} for pack viewers within {@code reach}, removed after {@code lifetimeTicks} at the
   * latest, its parts starting at {@code startSize} of their size; null when the effect is off or cannot be shown.
   */
  public static @Nullable PackScene open(ContentComponent owner, Loc anchor, double reach, int lifetimeTicks, FxKind kind,
                                         @Nullable PlayerRef cause, double startSize) {
    return open(owner, anchor, reach, lifetimeTicks, kind, cause, startSize, DisplayRig::fallbackViewer);
  }

  /** As {@link #open(ContentComponent, Loc, double, int, FxKind, PlayerRef, double)}, for the pack holders among {@code audience}. */
  public static @Nullable PackScene open(ContentComponent owner, Loc anchor, double reach, int lifetimeTicks, FxKind kind,
                                         @Nullable PlayerRef cause, double startSize, Predicate<PlayerRef> audience) {
    DisplayRig rig = DisplayRig.open(owner, anchor, reach, lifetimeTicks, kind, cause,
        (PlayerRef viewer) -> PackLook.loaded(viewer) && audience.test(viewer));
    return rig == null ? null : new PackScene(rig, Math.max(GONE, startSize));
  }

  /** Whether a player the pack rig is for stands within {@code reach} of {@code at}. */
  public static boolean viewerNear(@Nullable Loc at, double reach) {
    return DisplayRig.anyViewer(at, reach, PackLook::viewer);
  }

  /** As {@link #viewerNear(Loc, double)}, for the pack holders among {@code audience}. */
  public static boolean viewerNear(@Nullable Loc at, double reach, Predicate<PlayerRef> audience) {
    return DisplayRig.anyViewer(at, reach, (PlayerRef viewer) -> PackLook.loaded(viewer) && audience.test(viewer));
  }

  /** Whether a player the block rig is for stands within {@code reach} of {@code at}. */
  public static boolean plainViewerNear(@Nullable Loc at, double reach) {
    return DisplayRig.anyViewer(at, reach, PackLook::plainViewer);
  }

  /**
   * A part of {@code look} tinted {@code tint} (null for the texture's own colours) centred {@code centre} from the
   * anchor and {@code size} blocks large per axis, leaning by {@code tilt} and turning {@code radiansPerStep} about
   * its own upright axis; returns its index, or -1 when it could not be made.
   */
  public int part(PackLook look, @Nullable Rgb tint, Vec3 centre, Vec3 size, Quat tilt, double radiansPerStep) {
    return part(look, tint, centre, size, tilt, radiansPerStep, Billboard.FIXED);
  }

  /** As {@link #part(PackLook, Rgb, Vec3, Vec3, Quat, double)}, facing the viewer as {@code billboard} says. */
  public int part(PackLook look, @Nullable Rgb tint, Vec3 centre, Vec3 size, Quat tilt, double radiansPerStep,
                  Billboard billboard) {
    ItemRef item = look.item(tint, 0);
    if (item == null) {
      return -1;
    }
    Part part = new Part(look, tint, centre, size, tilt, radiansPerStep);
    ItemDisplayRef display = rig.item(item, pose(part), billboard, LIT);
    if (display == null) {
      return -1;
    }
    part.display = display;
    parts.add(part);
    return parts.size() - 1;
  }

  /** Shows the scene, grows it to full size over {@code growTicks}, then turns its parts every {@code stepTicks}. */
  public void start(int growTicks, int stepTicks) {
    this.stepTicks = Math.max(1, stepTicks);
    started = true;
    rig.reveal();
    rig.later(2, () -> {
      if (ending) {
        return;
      }
      grown = 1D;
      poseAll(growTicks);
      rig.later(Math.max(1, growTicks), this::step);
    });
  }

  /** Shows the scene as it stands, without growing or turning it. */
  public void show() {
    rig.reveal();
  }

  /** Moves part {@code index} to {@code centre} at {@code size}, eased over {@code ticks}. */
  public void move(int index, Vec3 centre, Vec3 size, int ticks) {
    if (index < 0 || index >= parts.size() || ending) {
      return;
    }
    Part part = parts.get(index);
    part.centre = centre;
    part.size = size;
    rig.pose(part.display, pose(part), ticks);
  }

  /** Shows part {@code index} at {@code fade}: 0 full, up to {@link PackLook#FADES} weakest. */
  public void fade(int index, int fade) {
    if (index < 0 || index >= parts.size() || rig.closed()) {
      return;
    }
    Part part = parts.get(index);
    ItemRef item = part.look.item(part.tint, fade);
    if (item != null && part.display.isValid()) {
      part.display.setItem(item);
    }
  }

  /**
   * Ends the scene over {@code ticks}: every part goes to {@code endSize} of its size while it fades through its
   * weaker copies, then the scene is removed.
   */
  public void end(int ticks, double endSize) {
    if (ending || rig.closed()) {
      return;
    }
    ending = true;
    int span = Math.max(3, ticks);
    grown = Math.max(GONE, endSize);
    poseAll(span);
    for (int step = 1; step <= PackLook.FADES; step++) {
      int fade = step;
      rig.later(Math.max(1, (int) Math.round(span * (0.45D + (0.2D * step)))), () -> {
        for (int index = 0; index < parts.size(); index++) {
          fade(index, fade);
        }
      });
    }
    rig.later(span + 1, rig::close);
  }

  DisplayRig rig() {
    return rig;
  }

  public void later(int delayTicks, Runnable task) {
    rig.later(delayTicks, task);
  }

  public void close() {
    rig.close();
  }

  public boolean closed() {
    return rig.closed();
  }

  public int parts() {
    return parts.size();
  }

  private void step() {
    if (ending || rig.closed()) {
      return;
    }
    rig.reveal();
    boolean turning = false;
    for (Part part : parts) {
      if (part.rate != 0D) {
        part.turn = (part.turn + part.rate) % (Math.PI * 2D);
        rig.pose(part.display, pose(part), stepTicks);
        turning = true;
      }
    }
    if (turning || started) {
      rig.later(stepTicks, this::step);
    }
  }

  private void poseAll(int ticks) {
    for (Part part : parts) {
      rig.pose(part.display, pose(part), ticks);
    }
  }

  private Transform pose(Part part) {
    Quat spin = Quat.axisAngle(0F, 1F, 0F, (float) part.turn);
    return new Transform(part.centre.multiply(grown), DisplayRig.multiply(part.tilt, spin), part.size.multiply(grown),
        Quat.IDENTITY);
  }

  private static final class Part {
    private final PackLook look;
    private final @Nullable Rgb tint;
    private final Quat tilt;
    private final double rate;
    private Vec3 centre;
    private Vec3 size;
    private double turn;
    private ItemDisplayRef display;

    private Part(PackLook look, @Nullable Rgb tint, Vec3 centre, Vec3 size, Quat tilt, double rate) {
      this.look = look;
      this.tint = tint;
      this.centre = centre;
      this.size = size;
      this.tilt = tilt;
      this.rate = rate;
    }
  }
}
