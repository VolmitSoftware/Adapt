package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The look of a gate channel round its caster: a ring that closes in at the feet while a coil winds up the body, over
 * a floor tear where the caster rises from. A client that draws cues gets the hem and the tear as two cues; every
 * other viewer sees a ring of crying obsidian and a coil of ender eyes that follow the caster, and a caster without
 * cues sees only a few portal sparks at the spot they rose from, since the coil would circle their eyes.
 */
final class RiftCharge implements FxTimeline {
  static final double RING_START = 2.4D;
  static final double RING_END = 0.75D;
  static final double COIL_RADIUS = 0.8D;
  static final double COIL_HEIGHT = 2.0D;
  private static final int STEP_TICKS = 2;
  private static final int OPEN_TICKS = 6;
  private static final int CLOSE_TICKS = 4;
  private static final int SLABS = 10;
  private static final int EYES = 8;
  static final int CASTER_SPARK_TICKS = 8;
  private static final double GONE = 0.02D;
  private static final Id SLAB = Id.minecraft("crying_obsidian");
  private static final Id EYE = Id.minecraft("ender_eye");
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 CENTRED = new Vec3(0.5D, 0.5D, 0.5D);

  private final ContentComponent owner;
  private final PlayerRef caster;
  private final int ticks;
  private final @Nullable Loc start;
  private final List<DisplayRef> slabs = new ArrayList<>();
  private final List<DisplayRef> eyes = new ArrayList<>();
  private @Nullable DisplayRig rig;
  private FxTimeline timeline;
  private volatile boolean over;

  private RiftCharge(ContentComponent owner, PlayerRef caster, int ticks) {
    this.owner = owner;
    this.caster = caster;
    this.ticks = Math.max(OPEN_TICKS + CLOSE_TICKS, ticks);
    this.start = caster.location();
  }

  /** Starts the look on {@code caster} for {@code ticks} over {@code timeline}, which carries its sounds. */
  static RiftCharge start(ContentComponent owner, PlayerRef caster, int ticks, FxTimeline timeline) {
    RiftCharge charge = new RiftCharge(owner, caster, ticks);
    charge.timeline = timeline;
    Fx.cue(owner, caster, new FxCue(RiftCues.GATE_CHARGE, FxArgs.builder().integer("ticks", charge.ticks).build()),
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, caster, (FxEmitter unused) -> charge.build());
    if (charge.start != null) {
      Fx.cue(owner, caster, new FxCue(RiftCues.GATE_FLOOR, floorArgs(charge.ticks, charge.start)), FxPriority.TRANSITION,
          FxKind.FUNCTIONAL, caster, (FxEmitter unused) -> {
          });
    }
    return charge;
  }

  /** The floor tear's arguments: the channel length, the feet it opens under and the way the caster faced. */
  static FxArgs floorArgs(int ticks, Loc start) {
    return FxArgs.builder().integer("ticks", ticks).vector("start", new Vec3(start.x(), start.y(), start.z()))
        .number("yaw", start.yaw()).build();
  }

  /** For a caster whose client draws no cues: four portal sparks at the spot they rose from, every few ticks. */
  void casterSparks(FxEmitter fx, int tick) {
    Loc now = caster.location();
    if (start == null || now == null || tick % CASTER_SPARK_TICKS != 0 || !DisplayRig.fallbackViewer(caster)) {
      return;
    }
    fx.only(caster).particle(Particles.REVERSE_PORTAL, 4, start.x() - now.x(), start.y() - now.y() + 0.05D,
        start.z() - now.z(), 0.2D, 0.02D);
  }

  /** Moves the rig to the caster for tick {@code tick}; call it from the caster's own thread. */
  void follow(int tick) {
    DisplayRig shown = rig;
    Loc at = caster.location();
    if (shown == null || over || at == null || tick % STEP_TICKS != 0) {
      return;
    }
    Vec3 offset = new Vec3(at.x() - shown.anchor().x(), at.y() - shown.anchor().y(), at.z() - shown.anchor().z());
    int next = tick + STEP_TICKS;
    boolean closing = next >= ticks - CLOSE_TICKS;
    shown.later(1, () -> {
      shown.reveal();
      pose(shown, offset, next, closing ? GONE : Math.min(1D, (double) next / OPEN_TICKS), closing ? CLOSE_TICKS : STEP_TICKS);
    });
    if (closing) {
      over = true;
      shown.later(CLOSE_TICKS + 2, shown::close);
    }
  }

  private void build() {
    Loc feet = caster.location();
    DisplayRig shown = feet == null ? null : DisplayRig.open(owner, feet, 48D, ticks + 20, FxKind.FUNCTIONAL, caster,
        (PlayerRef viewer) -> DisplayRig.fallbackViewer(viewer) && !viewer.equals(caster));
    if (shown == null) {
      return;
    }
    ItemRef eye = AdaptApi.platform().host().items().create(EYE, 1);
    for (int slab = 0; slab < SLABS; slab++) {
      DisplayRef part = shown.block(SLAB, slab(slab, 0, GONE), LIT);
      if (part != null) {
        slabs.add(part);
      }
    }
    for (int index = 0; index < EYES; index++) {
      DisplayRef part = shown.item(eye, eye(index, 0, GONE), Billboard.CENTER, LIT);
      if (part != null) {
        eyes.add(part);
      }
    }
    shown.reveal();
    rig = shown;
  }

  private void pose(DisplayRig shown, Vec3 offset, int tick, double size, int easeTicks) {
    for (int slab = 0; slab < slabs.size(); slab++) {
      Transform at = slab(slab, tick, size);
      shown.pose(slabs.get(slab), at.withTranslation(at.translation().add(offset)), easeTicks);
    }
    for (int index = 0; index < eyes.size(); index++) {
      Transform at = eye(index, tick, size);
      shown.pose(eyes.get(index), at.withTranslation(at.translation().add(offset)), easeTicks);
    }
  }

  /** How far the channel has run at {@code tick}, 0 to 1. */
  double progress(int tick) {
    return Math.max(0D, Math.min(1D, (double) tick / ticks));
  }

  /** Ring slab {@code index} at {@code tick}: the ring closes in and turns as the channel runs. */
  private Transform slab(int index, int tick, double size) {
    double progress = progress(tick);
    double reach = RING_START - ((RING_START - RING_END) * progress);
    double angle = ((Math.PI * 2D * index) / SLABS) + (tick * 0.05D);
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    double arc = ((Math.PI * 2D * reach) / SLABS) * 0.78D;
    Vec3 scale = new Vec3(0.24D * size, 0.07D * Math.max(0.3D, size), arc * size);
    return DisplayRig.pinned(out.multiply(reach).add(0D, 0.06D, 0D), DisplayRig.basis(out, Vec3.UP, along), scale, CENTRED);
  }

  /** Coil eye {@code index} at {@code tick}: the eyes climb the body and wind round it. */
  private Transform eye(int index, int tick, double size) {
    double progress = progress(tick);
    double share = (double) index / EYES;
    double angle = (Math.PI * 2D * share * 1.5D) - (tick * 0.16D);
    double height = 0.25D + (COIL_HEIGHT * progress * share);
    double scale = 0.42D * size;
    return new Transform(new Vec3(Math.cos(angle) * COIL_RADIUS, height, Math.sin(angle) * COIL_RADIUS), Quat.IDENTITY,
        new Vec3(scale, scale, scale), Quat.IDENTITY);
  }

  private void end() {
    over = true;
    DisplayRig shown = rig;
    if (shown != null) {
      shown.close();
    }
  }

  @Override
  public FxTimeline duration(int ticks) {
    timeline.duration(ticks);
    return this;
  }

  @Override
  public FxTimeline priority(FxPriority priority) {
    timeline.priority(priority);
    return this;
  }

  @Override
  public FxTimeline cullRadius(double radius) {
    timeline.cullRadius(radius);
    return this;
  }

  @Override
  public FxTimeline frame(Frame frame) {
    timeline.frame(frame);
    return this;
  }

  @Override
  public FxTimeline onComplete(Runnable completion) {
    timeline.onComplete(completion);
    return this;
  }

  @Override
  public void start() {
    timeline.start();
  }

  /** Stops the channel's sounds and look at once, on every client. */
  @Override
  public void cancel() {
    timeline.cancel();
    if (over) {
      return;
    }
    end();
    Fx.cue(owner, caster, FxCue.of(RiftCues.GATE_CHARGE_END), FxPriority.TRANSITION, FxKind.FUNCTIONAL, caster,
        (FxEmitter unused) -> {
        });
  }
}
