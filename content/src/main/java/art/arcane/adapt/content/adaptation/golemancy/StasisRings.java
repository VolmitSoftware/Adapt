package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.content.golem.GolemRings;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The ground ring under a statue that closes in while the plates gather; the edge ring from the slam is
 * {@link GolemRings#edge}. A modded client draws it from its cue as a rune mesh; a client with the resource pack sees
 * the pack's ring model on an item display, and so does a modded one while the cue is not attached; a plain client sees
 * neither.
 */
final class StasisRings {
  static final int ABORT_TICKS = 8;
  private static final double REACH = 48D;
  private static final double FLOOR = 0.03D;
  private static final double TURN_PER_TICK = 0.05D;
  private static final double GONE = 0.001D;
  private static final double WIDEN = 0.6D;
  private static final Brightness LIT = new Brightness(15, 15);

  private final ContentComponent owner;
  private final Loc anchor;
  private final @Nullable PlayerRef cause;
  private final PackBeats beats;
  private final FxAttach cue;
  private final @Nullable RigTimeline timeline;
  private final @Nullable ItemDisplayRef ring;

  private StasisRings(ContentComponent owner, Loc anchor, @Nullable PlayerRef cause, PackBeats beats, FxAttach cue,
                      @Nullable RigTimeline timeline, @Nullable ItemDisplayRef ring) {
    this.owner = owner;
    this.anchor = anchor;
    this.cause = cause;
    this.beats = beats;
    this.cue = cue;
    this.timeline = timeline;
    this.ring = ring;
  }

  /** The ground ring for a statue closing round {@code golem}; a channelled one waits at the commit until {@code committed}. */
  static StasisRings ground(ContentComponent owner, MobRef golem, Loc anchor, @Nullable PlayerRef cause, PackBeats beats,
                            int lifetime, BooleanSupplier committed) {
    FxAttach cue = Fx.attach(owner, golem, new FxCue(GolemancyDeclarations.CUE_PACK_CHANNEL, FxArgs.builder()
        .integer("grow", beats.grow()).integer("gathered", beats.gathered()).integer("fading", beats.fading())
        .integer("slam", beats.slam()).build()), FxKind.AESTHETIC, cause);
    Predicate<PlayerRef> audience = GearRigs.audience(cue.active());
    Predicate<PlayerRef> packed = (PlayerRef viewer) -> audience.test(viewer) && PackLook.loaded(viewer);
    if (!DisplayRig.anyViewer(anchor, REACH, packed)) {
      return new StasisRings(owner, anchor, cause, beats, cue, null, null);
    }
    DisplayRig rig = DisplayRig.open(owner, anchor, REACH, lifetime, FxKind.AESTHETIC, cause, packed);
    ItemRef look = PackLook.RUNE_RING.item(GolemRings.ANIMUS, 0);
    ItemDisplayRef ring = rig == null || look == null ? null : rig.item(look, flat(GONE, 0D), Billboard.FIXED, LIT);
    if (rig == null || ring == null) {
      if (rig != null) {
        rig.close();
      }
      return new StasisRings(owner, anchor, cause, beats, cue, null, null);
    }
    RigTimeline timeline = RigTimeline.on(rig).length(beats.slam());
    timeline.motion(ring, (int tick) -> flat(tick >= beats.slam() ? GONE : beats.ring(tick), turn(tick)));
    if (beats.channelled()) {
      timeline.hold(beats.commit(), committed);
    }
    timeline.at(beats.fading() + 1, () -> fade(ring, PackLook.RUNE_RING, 1))
        .at(beats.fading() + 2, () -> fade(ring, PackLook.RUNE_RING, 2));
    return new StasisRings(owner, anchor, cause, beats, cue, timeline, ring);
  }

  void start() {
    if (timeline != null) {
      timeline.start();
    }
  }

  /** The gather broke at {@code tick}: the ring widens and fades. */
  void abort(int tick) {
    double radius = beats.ring(Math.max(0, tick));
    boolean cued = cue.active();
    cue.end();
    // With no cue attached, modded clients watched the display close, and it widens for them below.
    if (cued || ring == null) {
      Fx.cue(owner, anchor, new FxCue(GolemancyDeclarations.CUE_PACK_CHANNEL, FxArgs.builder().flag("abort", true)
              .number("radius", radius).integer("turn", tick).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
          (FxEmitter ignored) -> {
          });
    }
    if (timeline == null || ring == null || !timeline.running()) {
      return;
    }
    RigTimeline widen = RigTimeline.on(timeline.rig()).length(ABORT_TICKS);
    widen.motion(ring, (int at) -> flat(radius + (WIDEN * Ease.OUT_QUAD.apply(at / (double) ABORT_TICKS)), turn(tick + at)));
    widen.at(3, () -> fade(ring, PackLook.RUNE_RING, 1)).at(6, () -> fade(ring, PackLook.RUNE_RING, 2));
    timeline.cancelInto(widen);
  }

  /** The slam: the ground ring has faded into the footprint, so its cue ends there. */
  void sealed() {
    cue.end();
  }

  /** Stops both rings at once. */
  void cancel() {
    cue.end();
    if (timeline != null) {
      timeline.cancel();
    }
  }

  private static double turn(int tick) {
    return -tick * TURN_PER_TICK;
  }

  private static Transform flat(double radius, double turn) {
    double size = Math.max(GONE, radius);
    return new Transform(new Vec3(0D, FLOOR, 0D), Quat.axisAngle(0F, 1F, 0F, (float) turn), new Vec3(size, 1D, size),
        Quat.IDENTITY);
  }

  private static void fade(ItemDisplayRef part, PackLook look, int fade) {
    ItemRef item = look.item(GolemRings.ANIMUS, fade);
    if (item != null && part.isValid()) {
      part.setItem(item);
    }
  }
}
