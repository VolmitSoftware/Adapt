package art.arcane.adapt.client.hold;

import art.arcane.adapt.client.AdaptClient;
import art.arcane.adapt.client.fx.CueRuntime;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.fidelity.hold.HoldMath;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Places a held creature at the holder's hand each frame and reports the release. A held local player is
 * kept at the hand by its own client, standing, since it rides nothing.
 */
public final class HoldClient {
    /** One hold this client can see. */
    public record View(int holderId, int targetId, Vec3 handOffset, float struggle) {
    }

    private static final Id CARRY = Id.adapt("unarmed/carry");
    private static final Map<Integer, View> BY_HOLDER = new ConcurrentHashMap<>();
    private static final Map<Integer, View> BY_TARGET = new ConcurrentHashMap<>();
    private static final long RELEASED_MILLIS = 3000L;
    private static final Map<Integer, Long> RELEASED_BY_LOCAL = new ConcurrentHashMap<>();
    /** Ticks a held local player waits for a holder it cannot see before it lets itself go. */
    private static final int HOLDER_MISSING_TICKS = 20;
    private static volatile Consumer<MotionFrame.ToServer> sender = (MotionFrame.ToServer frame) -> {
    };
    private static volatile boolean ticking;
    private static boolean jumpWasDown;
    private static boolean heldHere;
    private static int holderMissing;

    private HoldClient() {
    }

    /** Called once at client construction, on every loader. */
    public static void init() {
        startTicking();
    }

    /** Where release frames go; the motion channel installs it. */
    public static void sender(Consumer<MotionFrame.ToServer> value) {
        sender = Objects.requireNonNull(value, "value");
    }

    /** Applies a hold frame from the server. */
    public static void accept(MotionFrame.HoldState state) {
        startTicking();
        View previous = BY_HOLDER.remove(state.holderEntityId());
        if (previous != null) {
            BY_TARGET.remove(previous.targetId(), previous);
            if (isLocal(previous.holderId())) {
                RELEASED_BY_LOCAL.put(previous.targetId(), System.currentTimeMillis() + RELEASED_MILLIS);
            }
        }
        if (state.targetEntityId() < 0) {
            return;
        }
        View view = new View(state.holderEntityId(), state.targetEntityId(), state.handOffset(), state.struggle());
        BY_HOLDER.put(view.holderId(), view);
        BY_TARGET.put(view.targetId(), view);
    }

    public static Optional<View> holding(int holderId) {
        return Optional.ofNullable(BY_HOLDER.get(holderId));
    }

    public static Optional<View> heldBy(int targetId) {
        return Optional.ofNullable(BY_TARGET.get(targetId));
    }

    /** Whether the local player holds this creature, or let it go moments ago, so its death puff stays off the camera. */
    public static boolean heldByLocal(int targetId) {
        View view = BY_TARGET.get(targetId);
        if (view != null) {
            return isLocal(view.holderId());
        }
        Long until = RELEASED_BY_LOCAL.get(targetId);
        if (until == null) {
            return false;
        }
        if (System.currentTimeMillis() > until) {
            RELEASED_BY_LOCAL.remove(targetId, until);
            return false;
        }
        return true;
    }

    private static boolean isLocal(int entityId) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && player.getId() == entityId;
    }

    /** On a plugin server the server moves the creature and the client only braces the arms. */
    public static boolean bracesArms(int holderId) {
        return CueRuntime.attached(holderId, CARRY);
    }

    /** Whether this holder shows the vanilla item-use arm pose. */
    public static boolean raisesArm(int holderId) {
        return BY_HOLDER.containsKey(holderId);
    }

    /** Throws or drops what the local player holds, along the current look. */
    public static boolean release(MotionFrame.HoldAct.Kind kind) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || kind == MotionFrame.HoldAct.Kind.BREAK_FREE || !BY_HOLDER.containsKey(player.getId())) {
            return false;
        }
        net.minecraft.world.phys.Vec3 look = player.getLookAngle();
        sender.accept(new MotionFrame.HoldAct(kind, new Vec3(look.x, look.y, look.z)));
        return true;
    }

    /** Render position of the anchor a target rides: the holder's hand, with the target's struggle shake. */
    public static @Nullable Vec3 anchorPosition(int targetId, float partialTick) {
        View view = BY_TARGET.get(targetId);
        Minecraft minecraft = Minecraft.getInstance();
        if (view == null || minecraft.level == null) {
            return null;
        }
        Entity holder = minecraft.level.getEntity(view.holderId());
        if (holder == null) {
            return null;
        }
        Vec3 hand = HoldPoses.hand(holder, view.handOffset(), partialTick,
                holder == minecraft.player && minecraft.options.getCameraType().isFirstPerson());
        double phase = (holder.tickCount + partialTick) * 0.35D;
        return hand.add(HoldMath.shake(view.struggle(), phase));
    }

    /** Drops everything, when the client leaves a server. */
    public static void reset() {
        BY_HOLDER.clear();
        BY_TARGET.clear();
        RELEASED_BY_LOCAL.clear();
        jumpWasDown = false;
        heldHere = false;
        holderMissing = 0;
    }

    private static void startTicking() {
        if (ticking) {
            return;
        }
        AdaptClient client = AdaptClient.instance();
        if (client != null) {
            ticking = true;
            client.onTickStart(HoldClient::tick);
        }
    }

    private static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            if (!BY_HOLDER.isEmpty()) {
                reset();
            }
            return;
        }
        boolean down = minecraft.options.keyJump.isDown();
        boolean pressed = down && !jumpWasDown;
        jumpWasDown = down;
        boolean held = BY_TARGET.containsKey(player.getId());
        if (pressed && held) {
            sender.accept(new MotionFrame.HoldAct(MotionFrame.HoldAct.Kind.BREAK_FREE, Vec3.ZERO));
        }
        if (held) {
            Vec3 hand = anchorPosition(player.getId(), 1.0F);
            if (hand != null) {
                holderMissing = 0;
                Vec3 seat = HoldMath.seatPoint(hand, player.getBbHeight());
                player.setPos(seat.x(), seat.y(), seat.z());
                player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
                player.setNoGravity(true);
                heldHere = true;
            } else if (++holderMissing >= HOLDER_MISSING_TICKS) {
                View lost = BY_TARGET.remove(player.getId());
                if (lost != null) {
                    BY_HOLDER.remove(lost.holderId(), lost);
                }
                held = false;
            }
        }
        if (!held) {
            holderMissing = 0;
            if (heldHere) {
                player.setNoGravity(false);
                heldHere = false;
            }
        }
    }
}
