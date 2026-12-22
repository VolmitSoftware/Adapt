package art.arcane.adapt.client.motion;

import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.fx.FxClient;
import art.arcane.adapt.client.gravity.GravityClient;
import art.arcane.adapt.client.input.BindingKeys;
import art.arcane.adapt.client.protocol.ServerInfo;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.content.motion.MotionKernels;
import art.arcane.adapt.mod.fidelity.motion.ClimbSlide;
import art.arcane.adapt.mod.fidelity.motion.MotionBits;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs granted kernels in the local player tick, applies the result and reports acts. The server answers a rejected
 * act with a correction and the player snaps back. Key edges no kernel used go to the server as key acts.
 */
public final class MotionClient {
    /** Where client frames of the motion channel go; the fidelity channel installs it. */
    @FunctionalInterface
    public interface Outbox {
        void send(MotionFrame.ToServer frame);
    }

    private static final Outbox DROP = (MotionFrame.ToServer frame) -> {
    };
    private static final Map<Id, Run> RUNS = new LinkedHashMap<>();
    private static final Set<Id> CONSUMED = new HashSet<>();
    private static final Map<Id, Boolean> SENT_FOLLOW = new ConcurrentHashMap<>();
    private static volatile Outbox outbox = DROP;
    private static int sequence;
    private static long ticks;

    private MotionClient() {
    }

    /** Called once at client construction, on every loader, after the client has started. */
    public static void init() {
        AdaptClient client = AdaptClient.instance();
        if (client == null) {
            throw new IllegalStateException("MotionClient.init() runs after ClientPlatform.start()");
        }
        client.onTickStart(MotionClient::tick);
        client.net().state().onDisconnected(() -> {
            RUNS.clear();
            SENT_FOLLOW.clear();
        });
        client.net().state().onConnected((ServerInfo server) -> SENT_FOLLOW.clear());
    }

    public static void install(Outbox sender) {
        outbox = Objects.requireNonNull(sender, "sender");
    }

    /** A motion frame from the server, on the client thread. */
    public static void receive(MotionFrame.ToClient frame) {
        if (frame instanceof MotionFrame.MotionState synced) {
            granted(synced);
        } else if (frame instanceof MotionFrame.MotionCorrect correct) {
            corrected(correct);
        } else if (frame instanceof MotionFrame.MotionSeed seed) {
            seeded(seed);
        } else if (frame instanceof MotionFrame.MotionImpulse impulse) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null && impulse.velocity().isFinite()) {
                LocalPlayerBody.push(player, impulse.velocity());
            }
        }
    }

    private static void granted(MotionFrame.MotionState frame) {
        if (!frame.granted()) {
            RUNS.remove(frame.ability());
            return;
        }
        MotionAbility kernel = DeclarationLog.snapshot().motions().get(frame.ability());
        if (kernel == null) {
            return;
        }
        Run run = RUNS.get(frame.ability());
        MotionState state = run == null ? MotionState.IDLE : run.state;
        MotionTuning tuning = new MotionTuning(frame.level(), frame.scalars());
        RUNS.put(frame.ability(), new Run(kernel, tuning,
            state.withCharges(frame.charges()).withCooldown(frame.cooldownTicks())));
    }

    private static void seeded(MotionFrame.MotionSeed frame) {
        Run run = RUNS.get(frame.ability());
        if (run == null || !frame.memory().isFinite()) {
            return;
        }
        MotionState state = run.state;
        run.state = frame.phase() == MotionFrame.MotionSeed.KEEP_PHASE
            ? new MotionState(state.charges(), state.cooldownTicks(), state.phase(), state.phaseTicks(), frame.memory())
            : state.enter(frame.phase(), frame.memory());
    }

    private static void corrected(MotionFrame.MotionCorrect frame) {
        Run run = RUNS.get(frame.ability());
        if (run != null) {
            run.state = new MotionState(frame.charges(), frame.cooldownTicks(), frame.phase(), 0, Vec3.ZERO);
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            LocalPlayerBody.snap(player, frame.position(), frame.velocity());
        }
    }

    /**
     * The speed multiplier the local player keeps while using an item: {@code vanilla} unless a granted, armed
     * {@link MotionKernels#USE_STRIDE} keeps more.
     */
    public static float useSpeed(float vanilla) {
        float kept = vanilla;
        for (Run run : RUNS.values()) {
            if (run.kernel == MotionKernels.USE_STRIDE) {
                kept = Math.max(kept, MotionKernels.strideMultiplier(vanilla, run.state, run.tuning));
            }
        }
        return kept;
    }

    /** Whether a granted, armed {@link MotionKernels#USE_STRIDE} keeps the sprint through an item use. */
    public static boolean keepsSprintOnUse() {
        for (Run run : RUNS.values()) {
            if (run.kernel == MotionKernels.USE_STRIDE && MotionKernels.strideKeepsSprint(run.state, run.tuning)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a granted, armed {@link MotionKernels#ATTACK_SPRINT} keeps the sprint and speed through a hit. */
    public static boolean keepsSprintOnAttack() {
        for (Run run : RUNS.values()) {
            if (run.kernel == MotionKernels.ATTACK_SPRINT && MotionKernels.attackSprintArmed(run.state)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The mount riding kernels run on: the vehicle the player steers, or one nobody steers (a ridden golem), whose moves
     * the server then applies from the accepted act.
     */
    private static Entity mount(LocalPlayer player) {
        Entity steered = player.getControlledVehicle();
        if (steered != null) {
            return steered;
        }
        Entity vehicle = player.getVehicle();
        return vehicle != null && vehicle.getControllingPassenger() == null ? vehicle : null;
    }

    private static void tick() {
        ticks++;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        CONSUMED.clear();
        ClimbSlide.clear();
        boolean sneakSwallowed = BindingKeys.released(VanillaAction.SNEAK) && GravityClient.sneakReleased();
        if (!RUNS.isEmpty()) {
            Entity steered = mount(player);
            LocalPlayerBody body = steered == null ? new LocalPlayerBody(player) : LocalPlayerBody.vehicle(steered);
            boolean riding = player.isPassenger();
            TickInput input = new TickInput(player, ticks, sneakSwallowed);
            for (Map.Entry<Id, Run> entry : RUNS.entrySet()) {
                Run run = entry.getValue();
                if (run.kernel.mounted() ? steered == null : riding) {
                    continue;
                }
                input.begin();
                MotionResult result = run.kernel.step(body, input, run.state, run.tuning);
                MotionState next = result.state();
                run.state = next.withCharges(Math.max(0, next.charges() - result.chargeSpend()));
                body.apply(result);
                if (result.acted()) {
                    if (result.cue() != null) {
                        FxClient.predicted(result.cue(), entry.getKey(), player.getId(), body.position());
                    }
                    List<Id> asked = input.asked();
                    CONSUMED.addAll(asked);
                    outbox.send(new MotionFrame.MotionAct(entry.getKey(), ++sequence, ticks, body.position(),
                        body.velocity(), MotionBits.pack(input, asked), result.chargeSpend()));
                }
            }
        }
        BindingKeys.edges((Id binding, Boolean press) -> {
            if (GravityClient.handles(binding)) {
                if (press) {
                    GravityClient.press(binding, BindingKeys.modifier(binding) == KeyModifier.SHIFT);
                }
            } else if (!CONSUMED.contains(binding)) {
                outbox.send(new MotionFrame.KeyAct(binding, press, BindingKeys.following(binding)));
            }
        });
        BindingKeys.follows((Id binding, Boolean following) -> {
            Boolean sent = SENT_FOLLOW.put(binding, following);
            if (sent == null ? !following : !sent.equals(following)) {
                outbox.send(new MotionFrame.KeyAct(binding, false, following));
            }
        });
    }

    private static final class Run {
        private final MotionAbility kernel;
        private final MotionTuning tuning;
        private MotionState state;

        private Run(MotionAbility kernel, MotionTuning tuning, MotionState state) {
            this.kernel = kernel;
            this.tuning = tuning;
            this.state = state;
        }
    }
}
