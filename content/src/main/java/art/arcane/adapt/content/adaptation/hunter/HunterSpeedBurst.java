package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.VelocityBurst;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import java.util.Map;
import java.util.UUID;

/** The velocity burst Hunter's Speed grants when struck, registered once per owning adaptation. */
public final class HunterSpeedBurst {
  private final Adaptation<?> owner;
  private final Map<UUID, Long> burstUntil;
  private final VelocityBurst.Client bursts;

  public HunterSpeedBurst(Adaptation<?> owner, Map<UUID, Long> burstUntil) {
    this.owner = owner;
    this.burstUntil = burstUntil;
    this.bursts = VelocityBurst.register(owner, new BurstFeedback());
  }

  public boolean grant(PlayerRef p, int amplifier, int durationTicks, boolean overlap, VelocityBurst.Profile profile) {
    if (!overlap && predictedBurstPending(p)) {
      return false;
    }
    if (HunterFidelity.arm(p, HunterFidelity.KERNEL_SPEED_BURST, Math.max(1, amplifier), Map.of(
        "base", profile.baseHorizontalSpeed(),
        "max", profile.maxHorizontalSpeed(),
        "accel", profile.accelerationPerTick(),
        "brake", profile.brakePerTick(),
        "stop", profile.stopThreshold(),
        "duration", (double) durationTicks))) {
      FxAttach lines = Fx.attach(owner, p, new FxCue(HunterFidelity.CUE_SPEED_BURST_RUN, runArgs(p, durationTicks)), FxKind.AESTHETIC, p);
      if (lines.active()) {
        AdaptApi.scheduler().runEntity(p, lines::end, Math.max(1, durationTicks));
      }
      if (HudStatus.capable(p.uuid())) {
        long now = System.currentTimeMillis();
        HudStatus.duration(p.uuid(), owner, now, durationTicks * 50L);
      }
      return true;
    }
    VelocityBurst.StartResult result = bursts.start(p,
        VelocityBurst.Request.of(amplifier, durationTicks, profile).overlapping(overlap));
    UUID id = p.uuid();
    if (result.accepted() && HudStatus.capable(id)) {
      long now = System.currentTimeMillis();
      Long until = burstUntil.get(id);
      long base = result == VelocityBurst.StartResult.EXTENDED && until != null && until > now ? until : now;
      long endsAt = base + (durationTicks * 50L);
      burstUntil.put(id, endsAt);
      HudStatus.duration(id, owner, now, endsAt - now);
    }
    return result.accepted();
  }

  /** Where the push-off happened, latched at the grant: the ground and its block under the feet, and the heading. */
  static FxArgs runArgs(PlayerRef p, int durationTicks) {
    FxArgs.Builder args = FxArgs.builder().integer("ticks", Math.max(1, durationTicks));
    Loc floor = GearRigs.floor(p.location());
    if (floor != null) {
      args.vector("ground", floor.position());
    }
    Id block = GearRigs.ground(p.location(), null);
    if (block != null) {
      args.id("block", block);
    }
    Vec3 heading = new Vec3(p.velocity().x(), 0D, p.velocity().z());
    if (heading.lengthSquared() < 1.0E-6D) {
      Vec3 look = p.location().direction();
      heading = new Vec3(look.x(), 0D, look.z());
    }
    return args.vector("direction", heading).build();
  }

  /** The player's client is bursting or holds a charge for the next burst. */
  private static boolean predictedBurstPending(PlayerRef p) {
    if (!HunterFidelity.predicts(p)) {
      return false;
    }
    MotionState state = MotionLedger.port().state(p, HunterFidelity.KERNEL_SPEED_BURST);
    return state.phase() == HunterKernels.BURSTING || state.charges() > 0;
  }

  public void stop(PlayerRef p) {
    bursts.stop(p);
  }

  public void unregister() {
    bursts.unregister();
  }

  private final class BurstFeedback implements VelocityBurst.Feedback {
    @Override
    public void onStarted(PlayerRef ref) {
      HunterSpeed.startedFx(owner, ref);
    }

    @Override
    public void onTrail(PlayerRef ref, Vec3 horizontal, int updateIndex) {
      if ((updateIndex % 3) == 0) {
        HunterSpeed.trailFx(owner, ref, horizontal);
      }
    }

    @Override
    public void onBraked(PlayerRef ref) {
      HunterSpeed.brakedFx(owner, ref);
    }

    @Override
    public void onEnded(PlayerRef ref) {
      burstUntil.remove(ref.uuid());
      HudStatus.clear(ref.uuid(), owner, HudGlyph.DURATION);
    }
  }
}
