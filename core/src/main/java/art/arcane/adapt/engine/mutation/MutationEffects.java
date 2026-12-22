package art.arcane.adapt.engine.mutation;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.ProgressMagic;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.engine.mutation.engine.MutationAdaptation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Each parent contributes its own motion to a merge. Activations stay private to the user. */
public final class MutationEffects {
  private MutationEffects() {}

  public static void merge(Skill<?> lead, Skill<?> partner, PlayerRef player) {
    Rgb from = lead.getColor();
    Rgb to = accent(from, partner.getColor());
    ParticleSpec first = Particles.dustTransition(from, to, 0.95F);
    ParticleSpec second = Particles.dustTransition(to, from, 0.95F);
    var leading = ProgressMagic.LEVEL_UP.flights(lead.getId(), 1).getFirst();
    var answering = ProgressMagic.LEVEL_UP.flights(partner.getId(), 1).getFirst();
    FxTimeline.follow(lead, player, FxKind.AESTHETIC, player).duration(32).priority(FxPriority.TRANSITION)
        .frame((fx, tick, progress) -> {
          Vec3 a = mergePoint(leading, progress, true);
          Vec3 b = mergePoint(answering, progress, false);
          fx.particle(first, 1, a.x(), a.y(), a.z(), 0, 0).particle(second, 1, b.x(), b.y(), b.z(), 0, 0);
          if (tick == 31) {
            fx.particle(Particles.END_ROD, 3, 0, 2.3D, 0, 0.045D, 0.02D);
          }
        }).start();
  }

  /** The lead draws its gesture first. The partner answers from the far side and both lift to the same point. */
  static Vec3 mergePoint(ProgressMagic.Flight gesture, double progress, boolean lead) {
    double phase = Ease.LINEAR.apply(lead ? progress / 0.71 : (progress - 0.14) / 0.68);
    Vec3 knot = gesture.point(gesture.start() + (gesture.end() - gesture.start()) * phase);
    double side = lead ? -1 : 1;
    double join = Ease.SMOOTH.apply((progress - (lead ? 0.59 : 0.73)) / (lead ? 0.41 : 0.27));
    Vec3 strand = new Vec3(side * (0.82 - knot.x() * 0.48), 0.14 + 0.73 * knot.y(),
        side * (0.29 + knot.z() * 0.65));
    return strand.multiply(1 - join).add(0, 2.3 * join, 0);
  }

  /**
   * Private, even for stealth and remote work. Never marks a hidden target or an undiscovered block. Drawn beside the
   * main hand, never at the eye, and over at most four ticks.
   */
  public static void activate(Adaptation<?> source, PlayerRef player, Rgb lead, Rgb partner, MutationCue cue) {
    ParticleSpec colour = Particles.dustTransition(lead, accent(lead, partner), 0.48F);
    MutationGesture gesture = source instanceof MutationAdaptation mutation
        ? MutationGesture.of(mutation.getSlot()) : null;
    if (gesture != null) {
      FxTimeline.follow(source, player, FxKind.AESTHETIC, player).duration(gesture.endTick() + 1)
          .priority(FxPriority.AMBIENT).frame((fx, tick, progress) -> {
            Vec3 mark = gesture.mark(tick);
            if (mark == null) {
              return;
            }
            Vec3 point = hand(player, mark.x() * 0.01D, mark.y() * 0.01D);
            fx.only(player).particle(colour, 1, point.x(), point.y(), point.z(), 0, 0);
          }).start();
      return;
    }

    // Upgrades and external skills without an authored gesture use the cue's slope.
    FxEmitter fx = Fx.now(source, player.location(), FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player);
    double lift = switch (cue) {
      case FIGHT -> -0.09D;
      case WORK -> 0.035D;
      case BOON -> 0.12D;
      default -> 0D;
    };
    for (int i = -1; i <= 1; i++) {
      Vec3 point = hand(player, 0.09D * i, i * lift);
      fx.particle(colour, 1, point.x(), point.y(), point.z(), 0, 0);
    }
  }

  /** Offset from the feet: the main hand's point, moved {@code outward} toward that hand and {@code up}. */
  private static Vec3 hand(PlayerRef player, double outward, double up) {
    return FxAnchors.handOffset(player, Hand.MAIN_HAND).add(FxAnchors.side(player, Hand.MAIN_HAND).multiply(outward))
        .add(0D, up, 0D);
  }

  // Some parent skills share a chat colour. Keep their strands distinct with a shade or tint of that colour.
  private static Rgb accent(Rgb lead, Rgb partner) {
    if (!lead.equals(partner)) {
      return partner;
    }
    int mix = lead.red() + lead.green() + lead.blue() > 382 ? 0 : 255;
    return new Rgb((mix + lead.red()) / 2, (mix + lead.green()) / 2, (mix + lead.blue()) / 2);
  }
}
