package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Vec3;

/**
 * The server's check of a client kernel tick. The kernel is re-run from the server's own state; when the replay acts,
 * the client's velocity must fit the replay's speed with some slack. A kernel whose phase only the client knows may
 * not act on replay; it passes when it is off cooldown, under the tuning's {@code maxSpeed} and spends no more charges
 * than the server holds, and keeps the client's spend so listeners and the server's charge count see it. Only a tick the
 * replay acted on is {@code replayed}: it alone may drive a mount or relax the move check, and only as far as its
 * {@code reach}, the validated arrival plus the speed the check let through. A replayed displacement lands the body at
 * the replay's {@code arrival}, never at the client's claim, which must stay near it.
 */
public final class MotionValidation {
    static final double SLACK = 1.25D;
    static final double MARGIN = 0.35D;
    static final double MAX_SPEED = 2.0D;
    static final double MAX_DRIFT = 8.0D;

    private MotionValidation() {
    }

    /**
     * {@code state} is the server's state before the tick and {@code clientSpend} the charges the client's tick spent;
     * an accepted verdict carries the state after it.
     */
    public record Verdict(boolean accepted, MotionState state, MotionResult result, String reason, boolean replayed,
                          double reach, Vec3 arrival) {
        static Verdict replayed(MotionState state, MotionResult result, double reach, Vec3 arrival) {
            return new Verdict(true, state, result, "", true, reach, arrival);
        }

        static Verdict trusted(MotionState state, MotionResult result) {
            return new Verdict(true, state, result, "", false, 0.0D, null);
        }

        static Verdict reject(MotionState state, String reason) {
            return new Verdict(false, state, MotionResult.pass(state), reason, false, 0.0D, null);
        }
    }

    public static Verdict check(MotionAbility kernel, MotionBody body, MotionInput input, MotionState state,
                                MotionTuning tuning, Vec3 clientPosition, Vec3 clientVelocity, int clientSpend) {
        if (!clientPosition.isFinite() || !clientVelocity.isFinite()) {
            return Verdict.reject(state, "not finite");
        }
        MotionResult replay = kernel.step(body, input, state, tuning);
        Vec3 displacement = replay.acted() ? replay.displacement() : null;
        if (displacement != null && !displacement.isFinite()) {
            return Verdict.reject(state, "not finite");
        }
        Vec3 arrival = displacement == null ? body.position() : body.position().add(displacement);
        if (clientPosition.distance(arrival) > MAX_DRIFT) {
            return Verdict.reject(state, "drift");
        }
        double clientSpeed = clientVelocity.length();
        if (replay.acted()) {
            if (displacement != null) {
                replay = replay.departedFrom(body.position());
            }
            if (replay.chargeSpend() > replay.state().charges()) {
                return Verdict.reject(state, "charges");
            }
            Vec3 expected = replay.velocity() == null ? body.velocity() : replay.velocity();
            double speedLimit = expected.length() * SLACK + MARGIN;
            if (clientSpeed > speedLimit) {
                return Verdict.reject(state, "speed");
            }
            MotionState next = replay.state().withCharges(replay.state().charges() - replay.chargeSpend());
            double moveReach = 0.0D;
            if (displacement != null) {
                moveReach = displacement.length() + speedLimit;
            } else if (replay.velocity() != null) {
                moveReach = speedLimit;
            }
            return Verdict.replayed(next, replay, moveReach, displacement == null ? null : arrival);
        }
        MotionState aged = state.aged();
        if (aged.cooldownTicks() > 0) {
            return Verdict.reject(state, "cooldown");
        }
        if (clientSpeed > tuning.scalar("maxSpeed", MAX_SPEED)) {
            return Verdict.reject(state, "speed");
        }
        int spend = Math.max(0, clientSpend);
        if (spend > aged.charges()) {
            return Verdict.reject(state, "charges");
        }
        MotionResult acted = MotionResult.act(aged, clientVelocity).spending(spend);
        return Verdict.trusted(aged.withCharges(aged.charges() - spend), acted);
    }
}
