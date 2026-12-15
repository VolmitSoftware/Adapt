package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.platform.item.ItemRef;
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
      Predicate<PlayerRef> audience = viewer -> !viewer.uuid().equals(actor.uuid()) && DisplayRig.fallbackViewer(viewer);
      if (!DisplayRig.anyViewer(anchor, 48, audience)) {
        return;
      }
      for (int i = 0; i < steps.size(); i++) {
        var step = steps.get(i);
        int delay = i * RewindShade.GAP;
        DisplayRig rig = DisplayRig.open(owner, anchor, 48, delay + RewindShade.LIFE + 1, FxKind.AESTHETIC, actor, audience);
        if (rig != null) {
          double swing = stride(i);
          rig.later(delay + 1, () -> {
            Vec3 offset = step.position().subtract(anchor.position());
            for (Transform part : RewindShade.pose(step.yaw(), step.pitch(), swing)) {
              rig.block(Id.minecraft("black_stained_glass"), DisplayRig.pinned(offset.add(part.translation()),
                  part.leftRotation(), part.scale(), new Vec3(0.5, 0.5, 0.5)), null);
            }
            rig.reveal();
          });
        }
      }
    });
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
    DisplayRig rig = DisplayRig.open(owner, from, 32, impact + 8, FxKind.AESTHETIC, player, viewer -> true);
    if (rig == null) {
      return;
    }
    RigTimeline timeline = RigTimeline.on(rig, 1).length(impact + 3);
    for (int index = 0; index < 7; index++) {
      int part = index;
      RigTimeline.Pose pose = tick -> swingPose(from.yaw(), from.pitch(), tick, impact, part, style);
      timeline.motion(index == 6 ? rig.item(tool, pose.at(0), null, null)
          : rig.block(Id.minecraft("black_stained_glass"), pose.at(0), null), pose);
    }
    timeline.start();
  }

  static Transform swingPose(float yaw, float pitch, int tick, int impact, int part, Cut style) {
    double phase = Math.min(1, (double) tick / impact);
    double cut = phase * phase;
    Quat facing = Quat.axisAngle(0, 1, 0, (float) -Math.toRadians(yaw));
    boolean side = style == Cut.BACKHAND;
    Vec3 lean = DisplayRig.rotate(facing, side ? new Vec3(0.73 - 0.28 * cut, 0, -0.16 + 0.28 * phase)
        : new Vec3(-0.52, 0, -0.32 + 0.6 * cut));
    if (part == 2 || part == 6) {
      Quat reach = side ? DisplayRig.multiply(facing, Quat.axisAngle(0, 1, 0, (float) (1.19 - 1.82 * cut))) : facing;
      double angle = side ? -1.32 + 0.17 * phase : -2.65 + 1.83 * cut;
      Quat arm = DisplayRig.multiply(reach, Quat.axisAngle(1, 0, 0, (float) angle));
      Vec3 shoulder = lean.add(DisplayRig.rotate(facing, new Vec3(-0.37, 1.46, 0)));
      if (part == 6) {
        Vec3 hand = shoulder.add(DisplayRig.rotate(arm, new Vec3(0, -0.67, 0.22)));
        Quat grip = DisplayRig.multiply(arm, Quat.axisAngle(0, 1, 0, (float) (Math.PI / 2)));
        return new Transform(hand, grip, new Vec3(0.81, 0.81, 0.81), Quat.IDENTITY);
      }
      return DisplayRig.pinned(shoulder, arm, new Vec3(0.235, 0.73, 0.235), new Vec3(0.5, 0.95, 0.5));
    }
    Transform body = RewindShade.pose(yaw, pitch, 0.42 - 0.32 * phase).get(part);
    return DisplayRig.pinned(lean.add(body.translation()), body.leftRotation(), body.scale(), new Vec3(0.5, 0.5, 0.5));
  }

  private static double stride(int i) {
    return 0.56 * Math.cos(i * 2.65);
  }
}
