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
 * than the server holds, and keeps the client's spend so listeners and the server's charge count see it.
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
    public record Verdict(boolean accepted, MotionState state, MotionResult result, String reason) {
        static Verdict accept(MotionState state, MotionResult result) {
            return new Verdict(true, state, result, "");
        }

        static Verdict reject(MotionState state, String reason) {
            return new Verdict(false, state, MotionResult.pass(state), reason);
        }
    }

    public static Verdict check(MotionAbility kernel, MotionBody body, MotionInput input, MotionState state,
                                MotionTuning tuning, Vec3 clientPosition, Vec3 clientVelocity, int clientSpend) {
        if (!clientPosition.isFinite() || !clientVelocity.isFinite()) {
            return Verdict.reject(state, "not finite");
        }
        MotionResult replay = kernel.step(body, input, state, tuning);
        Vec3 displacement = replay.acted() ? replay.displacement() : null;
        double reach = MAX_DRIFT + (displacement == null || !displacement.isFinite() ? 0.0D : displacement.length());
        if (clientPosition.distance(body.position()) > reach) {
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
            if (clientSpeed > expected.length() * SLACK + MARGIN) {
                return Verdict.reject(state, "speed");
            }
            MotionState next = replay.state().withCharges(replay.state().charges() - replay.chargeSpend());
            return Verdict.accept(next, replay);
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
        return Verdict.accept(aged.withCharges(aged.charges() - spend), acted);
    }
}
