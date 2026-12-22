package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.Nullable;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** A few frozen poses on the way back. Sample by distance so a pause never creates a stack of shadows. */
public final class RewindShadows {
  /** Ticks a swinging shade holds its finished cut before it goes. */
  static final int SWING_LINGER = 24;
  /** Ticks a glass shade takes to thin out once it ends, and its width when thinned. */
  static final int THIN = 8;
  static final double THIN_WIDTH = 0.04;
  /** Ticks a mark's glass shade takes to fill in. */
  static final int RISE = 6;
  /** How far from the middle line of a shade the actor's eye must be for their own copy to rise, and to stay. */
  static final double SHOW_OWN = 2.5;
  static final double HIDE_OWN = 2.0;
  /** Ticks the actor's own path or mark shade takes to thin out once they come up to it. */
  private static final int GIVE_WAY = 2;
  private static final Id GLASS = Id.minecraft("black_stained_glass");
  private static final Vec3 CENTER = new Vec3(0.5, 0.5, 0.5);

  private RewindShadows() {
  }

  static List<ChronosRewindTrail.Sample> select(List<ChronosRewindTrail.Sample> history) {
    List<ChronosRewindTrail.Sample> spaced = new ArrayList<>();
    for (int i = history.size() - 1; i >= 0; i--) {
      var step = history.get(i);
      if (spaced.isEmpty() || step.position().distance(spaced.get(spaced.size() - 1).position()) >= 0.95) {
        spaced.add(step);
      }
    }
    // The player occupies the last position.
    int count = Math.min(spaced.size() - 1, RewindShade.LIMIT);
    List<ChronosRewindTrail.Sample> result = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      result.add(spaced.get(i * (spaced.size() - 1) / count));
    }
    return result;
  }

  static void play(ContentComponent owner, PlayerRef actor, List<ChronosRewindTrail.Sample> history) {
    var steps = select(history);
    if (steps.isEmpty() || !steps.get(0).world().equals(actor.world().key().toString())) {
      return;
    }
    FxArgs.Builder args = FxArgs.builder().integer("steps", steps.size());
    for (int i = 0; i < steps.size(); i++) {
      var step = steps.get(i);
      args.vector("feet" + i, step.position()).vector("pose" + i, new Vec3(step.yaw(), step.pitch(), stride(i)));
    }
    ChronosCues.play(owner, actor, ChronosCues.REWIND_TRACE, args.build(), actor, ignored -> {
      Loc anchor = actor.location();
      if (DisplayRig.fallbackViewer(actor)) {
        for (int i = 0; i < steps.size(); i++) {
          var step = steps.get(i);
          ownShade(owner, actor, anchor.withPosition(step.position()),
              RewindShade.pose(step.yaw(), step.pitch(), stride(i)), i * RewindShade.GAP);
        }
      }
      Predicate<PlayerRef> audience = viewer -> !viewer.uuid().equals(actor.uuid()) && DisplayRig.fallbackViewer(viewer);
      if (!DisplayRig.anyViewer(anchor, 48, audience)) {
        return;
      }
      for (int i = 0; i < steps.size(); i++) {
        var step = steps.get(i);
        int delay = i * RewindShade.GAP;
        DisplayRig rig = DisplayRig.open(owner, anchor, 48, delay + RewindShade.LIFE + 3, FxKind.AESTHETIC, actor, audience);
        if (rig != null) {
          double swing = stride(i);
          rig.later(delay + 1, () -> {
            Vec3 offset = step.position().subtract(anchor.position());
            List<Transform> body = RewindShade.pose(step.yaw(), step.pitch(), swing);
            List<DisplayRef> parts = stand(rig, offset, body, 1);
            rig.reveal();
            rig.later(RewindShade.LIFE - RewindShade.FADE, () -> narrow(rig, parts, offset, body, THIN_WIDTH, RewindShade.FADE));
          });
        }
      }
    });
  }

  /**
   * The actor's own copy of a path shade, for a client without cues: raised only where it stands clear of their
   * camera, and thinned away at once if they walk up to it.
   */
  private static void ownShade(ContentComponent owner, PlayerRef actor, Loc at, List<Transform> body, int delay) {
    if (eyeAway(actor, at) < SHOW_OWN || centred(actor.eyeLocation(), at.position(), body)) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, at, 48, delay + RewindShade.LIFE + 3, FxKind.AESTHETIC, actor,
        viewer -> viewer.uuid().equals(actor.uuid()));
    if (rig == null) {
      return;
    }
    rig.later(delay + 1, () -> {
      if (eyeAway(actor, at) < SHOW_OWN || centred(actor.eyeLocation(), at.position(), body)) {
        rig.close();
        return;
      }
      List<DisplayRef> parts = stand(rig, Vec3.ZERO, body, 1);
      rig.reveal();
      rig.later(RewindShade.LIFE - RewindShade.FADE, () -> narrow(rig, parts, Vec3.ZERO, body, THIN_WIDTH, RewindShade.FADE));
      giveWay(rig, parts, body, actor, at, true);
    });
  }

  /**
   * Thins the actor's own shade away once their eye comes within {@link #HIDE_OWN} of it, or, for a path shade
   * ({@code crosshair}), once any part of it enters the middle third of their screen.
   */
  private static void giveWay(DisplayRig rig, List<DisplayRef> parts, List<Transform> body, PlayerRef actor, Loc at,
                              boolean crosshair) {
    rig.later(1, () -> {
      if (eyeAway(actor, at) >= HIDE_OWN && !(crosshair && centred(actor.eyeLocation(), at.position(), body))) {
        giveWay(rig, parts, body, actor, at, crosshair);
        return;
      }
      narrow(rig, parts, Vec3.ZERO, body, THIN_WIDTH, GIVE_WAY);
      rig.later(GIVE_WAY + 1, rig::close);
    });
  }

  /**
   * Whether any part of a shade standing at {@code feet} lies inside the middle third of the screen of a camera at
   * {@code eye}, taking the vanilla 70 degree view on a 16:9 window.
   */
  static boolean centred(@Nullable Loc eye, Vec3 feet, List<Transform> body) {
    if (eye == null) {
      return false;
    }
    Vec3 forward = Vec3.fromRotation(eye.yaw(), eye.pitch());
    Vec3 right = Vec3.fromRotation(eye.yaw() + 90F, 0F);
    Vec3 up = right.cross(forward).normalize();
    for (Transform part : body) {
      Vec3 offset = feet.add(part.translation()).subtract(eye.position());
      double depth = offset.dot(forward);
      if (depth <= 0) {
        continue;
      }
      double tall = depth * Math.tan(Math.toRadians(35));
      if (Math.abs(offset.dot(up)) < tall / 3 && Math.abs(offset.dot(right)) < tall * 16 / 9 / 3) {
        return true;
      }
    }
    return false;
  }

  /** {@link #away} from {@code actor}'s eye to a shade at {@code at}; unbounded when they are elsewhere. */
  private static double eyeAway(PlayerRef actor, Loc at) {
    Loc eye = actor.eyeLocation();
    return eye == null || !eye.sameWorld(at) ? Double.MAX_VALUE : away(eye.position(), at.position());
  }

  /** Glass parts of a shade {@code width} times as wide and deep as {@code body}, {@code offset} from the rig's anchor. */
  private static List<DisplayRef> stand(DisplayRig rig, Vec3 offset, List<Transform> body, double width) {
    List<DisplayRef> parts = new ArrayList<>(body.size());
    for (Transform part : body) {
      parts.add(rig.block(GLASS, bodyPart(offset, part, width), null));
    }
    return parts;
  }

  /** Eases every part of a shade to {@code width} over {@code ticks}, so it thins out or fills in where it stands. */
  private static void narrow(DisplayRig rig, List<DisplayRef> parts, Vec3 offset, List<Transform> body, double width,
                             int ticks) {
    for (int i = 0; i < parts.size(); i++) {
      rig.pose(parts.get(i), bodyPart(offset, body.get(i), width), ticks);
    }
  }

  static Transform bodyPart(Vec3 offset, Transform part, double width) {
    Vec3 size = part.scale();
    return DisplayRig.pinned(offset.add(part.translation()), part.leftRotation(),
        new Vec3(size.x() * width, size.y(), size.z() * width), CENTER);
  }

  /**
   * The marked moment: a standing shade of {@code actor} at {@code at} for every viewer, cue clients through the
   * {@code rewind_mark} attachment and the rest through glass displays, until {@link Mark#end} or {@code ticks} pass.
   * The actor's own glass copy waits until they have stepped away from it, so it never stands inside their camera.
   */
  static Mark mark(ContentComponent owner, PlayerRef actor, Loc at, int ticks) {
    List<Transform> body = RewindShade.pose(at.yaw(), at.pitch(), 0);
    FxArgs args = FxArgs.builder().vector("feet", at.position()).vector("pose", new Vec3(at.yaw(), at.pitch(), 0)).build();
    FxAttach cue = Fx.attachForClients(owner, actor, new FxCue(ChronosCues.REWIND_MARK, args), FxKind.AESTHETIC, actor);
    Mark mark = new Mark(owner, actor, at, body, cue);
    mark.open(ticks);
    return mark;
  }

  /** How far {@code eye} is from the middle line of a shade standing at {@code feet}, from its soles to its crown. */
  static double away(Vec3 eye, Vec3 feet) {
    double y = Math.max(feet.y(), Math.min(feet.y() + 1.8, eye.y()));
    return eye.distance(new Vec3(feet.x(), y, feet.z()));
  }

  /** A shade of glass parts on its own rig. */
  private record Stand(DisplayRig rig, List<DisplayRef> parts) {
    /** Raised thin and filled in over {@link #RISE} ticks. */
    static @Nullable Stand raise(ContentComponent owner, Loc at, List<Transform> body, int life, PlayerRef cause,
                                 Predicate<PlayerRef> audience) {
      DisplayRig rig = DisplayRig.open(owner, at, 48, life, FxKind.AESTHETIC, cause, audience);
      if (rig == null) {
        return null;
      }
      List<DisplayRef> parts = stand(rig, Vec3.ZERO, body, THIN_WIDTH);
      rig.reveal();
      rig.later(1, () -> narrow(rig, parts, Vec3.ZERO, body, 1, RISE));
      return new Stand(rig, parts);
    }

    void lower(List<Transform> body) {
      narrow(rig, parts, Vec3.ZERO, body, THIN_WIDTH, THIN);
      rig.later(THIN + 1, rig::close);
    }
  }

  /** A live mark's shade. Everything after {@link #open} runs on the mark's region. */
  static final class Mark {
    private static final int WATCH = 4;

    private final ContentComponent owner;
    private final PlayerRef actor;
    private final Loc at;
    private final List<Transform> body;
    private final FxAttach cue;
    private @Nullable Stand others;
    private @Nullable Stand own;
    private volatile boolean ended;

    private Mark(ContentComponent owner, PlayerRef actor, Loc at, List<Transform> body, FxAttach cue) {
      this.owner = owner;
      this.actor = actor;
      this.at = at;
      this.body = body;
      this.cue = cue;
    }

    private void open(int ticks) {
      Predicate<PlayerRef> onlookers = viewer -> !viewer.uuid().equals(actor.uuid()) && DisplayRig.fallbackViewer(viewer);
      others = Stand.raise(owner, at, body, ticks + THIN + 4, actor, onlookers);
      for (PlayerRef viewer : at.world().players()) {
        Loc stands = viewer.location();
        if (stands != null && stands.distanceSquared(at) <= 32 * 32 && onlookers.test(viewer)) {
          Fx.sound(owner, viewer, at, Sounds.ITEM_LODESTONE_COMPASS_LOCK, 0.5F, 1.6F, FxKind.AESTHETIC);
        }
      }
      if (!AdaptApi.scheduler().runAt(at, () -> watch(ticks), WATCH)) {
        end();
      }
    }

    private void watch(int remaining) {
      if (ended) {
        return;
      }
      if (remaining <= 0 || !actor.isOnline()) {
        end();
        return;
      }
      if (others != null) {
        others.rig().reveal();
      }
      if (own != null && own.rig().closed()) {
        own = null;
      }
      if (own == null && DisplayRig.fallbackViewer(actor) && eyeAway(actor, at) >= SHOW_OWN && remaining > THIN + RISE) {
        own = Stand.raise(owner, at, body, remaining + THIN + 4, actor, viewer -> viewer.uuid().equals(actor.uuid()));
        if (own != null) {
          giveWay(own.rig(), own.parts(), body, actor, at, false);
        }
      }
      if (!AdaptApi.scheduler().runAt(at, () -> watch(remaining - WATCH), WATCH)) {
        end();
      }
    }

    /** The shade thins out where it stands; safe to call from any thread and more than once. */
    void end() {
      if (ended) {
        return;
      }
      ended = true;
      cue.end();
      AdaptApi.scheduler().runAt(at, () -> {
        if (others != null) {
          others.lower(body);
          others = null;
        }
        if (own != null) {
          own.lower(body);
          own = null;
        }
      });
    }
  }

  /** One overhand swing. The captured tool follows the wrist even if the owner changes hotbar slots. */
  static void swing(ContentComponent owner, PlayerRef player, Loc from, ItemRef tool, int impact) {
    swing(owner, player, from, tool, impact, Cut.OVERHAND);
  }

  enum Cut { OVERHAND, BACKHAND }

  /** Echo Strike steps in beside the victim and cuts across from the side of the original blow. */
  public static void backhand(ContentComponent owner, PlayerRef player, Loc victim, float yaw, ItemRef tool, int impact) {
    Vec3 toward = Vec3.fromRotation(yaw, 0);
    Loc from = victim.withPosition(victim.position().subtract(toward.multiply(1.05))).withRotation(yaw, 0);
    swing(owner, player, from, tool, impact, Cut.BACKHAND);
  }

  private static void swing(ContentComponent owner, PlayerRef player, Loc from, ItemRef tool, int impact, Cut style) {
    DisplayRig rig = DisplayRig.open(owner, from, 32, impact + SWING_LINGER + 5, FxKind.AESTHETIC, player, viewer -> true);
    if (rig == null) {
      return;
    }
    RigTimeline timeline = RigTimeline.on(rig, 1).length(impact + SWING_LINGER);
    for (int index = 0; index < 7; index++) {
      int part = index;
      RigTimeline.Pose pose = tick -> swingPose(from.yaw(), from.pitch(), tick, impact, part, style);
      timeline.motion(index == 6 ? rig.item(tool, pose.at(0), null, null)
          : rig.block(GLASS, pose.at(0), null), pose);
    }
    timeline.start();
  }

  /** Full width through the cut and most of the linger, thinning out over the last {@link #THIN} ticks. */
  static double swingWidth(int tick, int impact) {
    int left = impact + SWING_LINGER - tick;
    if (left >= THIN) {
      return 1;
    }
    return THIN_WIDTH + (1 - THIN_WIDTH) * Math.max(0, left) / (double) THIN;
  }

  static Transform swingPose(float yaw, float pitch, int tick, int impact, int part, Cut style) {
    double width = swingWidth(tick, impact);
    double phase = Math.min(1, (double) tick / impact);
    double cut = phase * phase;
    Quat facing = Quat.axisAngle(0, 1, 0, (float) -Math.toRadians(yaw));
    boolean side = style == Cut.BACKHAND;
    Vec3 lean = DisplayRig.rotate(facing, side ? new Vec3(0.73 - 0.28 * cut, 0, -0.16 + 0.28 * phase)
        : new Vec3(-0.95, 0, 0.35 + 0.6 * cut));
    if (part == 2 || part == 6) {
      Quat reach = side ? DisplayRig.multiply(facing, Quat.axisAngle(0, 1, 0, (float) (1.19 - 1.82 * cut))) : facing;
      double angle = side ? -1.32 + 0.17 * phase : -2.65 + 1.83 * cut;
      Quat arm = DisplayRig.multiply(reach, Quat.axisAngle(1, 0, 0, (float) angle));
      Vec3 shoulder = lean.add(DisplayRig.rotate(facing, new Vec3(-0.37, 1.46, 0)));
      if (part == 6) {
        Vec3 hand = shoulder.add(DisplayRig.rotate(arm, new Vec3(0, -0.67, 0.22)));
        Quat grip = DisplayRig.multiply(arm, Quat.axisAngle(0, 1, 0, (float) (Math.PI / 2)));
        double size = 0.81 * width;
        return new Transform(hand, grip, new Vec3(size, size, size), Quat.IDENTITY);
      }
      return DisplayRig.pinned(shoulder, arm, new Vec3(0.235 * width, 0.73, 0.235 * width), new Vec3(0.5, 0.95, 0.5));
    }
    return bodyPart(lean, RewindShade.pose(yaw, pitch, 0.42 - 0.32 * phase).get(part), width);
  }

  private static double stride(int i) {
    return 0.56 * Math.cos(i * 2.65);
  }
}
