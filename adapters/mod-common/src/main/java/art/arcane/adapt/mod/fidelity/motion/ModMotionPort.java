package art.arcane.adapt.mod.fidelity.motion;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.DeclarationLog;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.fidelity.world.PhaseTable;
import art.arcane.adapt.mod.platform.ModRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Server side of movement kernels: grants, state sync, validation of client acts. */
public final class ModMotionPort implements MotionPort {
    private static final double CUE_RANGE = 64.0D;
    private final Map<UUID, Map<Id, Grant>> grants = new ConcurrentHashMap<>();
    private final Map<Id, List<MotionListener>> listeners = new ConcurrentHashMap<>();

    public ModMotionPort() {
        FidelityChannels.receive(MotionFrame.MotionAct.class, this::act);
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
        Objects.requireNonNull(kernel, "kernel");
        Objects.requireNonNull(tuning, "tuning");
        Map<Id, Grant> owned = grants.computeIfAbsent(player.uuid(), (UUID added) -> new ConcurrentHashMap<>());
        Grant grant = owned.get(kernel);
        if (grant == null) {
            grant = new Grant(tuning, MotionState.IDLE, player.ticksLived());
            owned.put(kernel, grant);
        } else {
            grant.tuning = tuning;
            grant.sequence = Integer.MIN_VALUE;
        }
        sync(player.uuid(), kernel, grant, player.ticksLived());
    }

    @Override
    public void revoke(PlayerRef player, Id kernel) {
        Map<Id, Grant> owned = grants.get(player.uuid());
        if (owned == null || owned.remove(kernel) == null) {
            return;
        }
        if (owned.isEmpty()) {
            grants.remove(player.uuid(), owned);
        }
        send(player.uuid(), new MotionFrame.MotionState(kernel, false, 0, Map.of(), 0, 0));
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
        Grant grant = find(player.uuid(), kernel);
        return grant == null ? MotionState.IDLE : grant.at(player.ticksLived());
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
        Grant grant = find(player.uuid(), kernel);
        if (grant == null) {
            return;
        }
        int now = player.ticksLived();
        grant.state = grant.at(now).withCharges(Math.max(0, charges)).withCooldown(Math.max(0, cooldownTicks));
        grant.stamp = now;
        sync(player.uuid(), kernel, grant, now);
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks, Vec3 memory) {
        Grant grant = find(player.uuid(), kernel);
        if (grant == null || memory == null || !memory.isFinite()) {
            return;
        }
        int now = player.ticksLived();
        MotionState at = grant.at(now);
        grant.state = new MotionState(Math.max(0, charges), Math.max(0, cooldownTicks), at.phase(), at.phaseTicks(),
            memory);
        grant.stamp = now;
        sync(player.uuid(), kernel, grant, now);
        send(player.uuid(), new MotionFrame.MotionSeed(kernel, MotionFrame.MotionSeed.KEEP_PHASE, memory));
    }

    @Override
    public boolean enter(PlayerRef player, Id kernel, int phase, Vec3 memory) {
        Grant grant = find(player.uuid(), kernel);
        if (grant == null || phase < 0 || memory == null || !memory.isFinite()
                || !FidelityChannels.has(player.uuid(), FidelityProtocol.MOTION)) {
            return false;
        }
        int now = player.ticksLived();
        grant.state = grant.at(now).enter(phase, memory);
        grant.stamp = now;
        send(player.uuid(), new MotionFrame.MotionSeed(kernel, phase, memory));
        return true;
    }

    @Override
    public boolean impulse(PlayerRef player, Vec3 velocity) {
        if (player == null || velocity == null || !velocity.isFinite()
                || !FidelityChannels.has(player.uuid(), FidelityProtocol.MOTION)) {
            return false;
        }
        FidelityChannels.send(player.uuid(), new MotionFrame.MotionImpulse(velocity));
        tolerate(player, velocity.length() * MotionValidation.SLACK + MotionValidation.MARGIN);
        return true;
    }

    @Override
    public boolean mount(PlayerRef player, EntityRef mount) {
        if (player == null || mount == null || !player.isOnline() || !mount.isValid()
                || !player.world().equals(mount.world()) || mount.uuid().equals(player.uuid())) {
            return false;
        }
        if (player.vehicle() != null) {
            player.vehicle().eject();
        }
        return mount.addPassenger(player);
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
        List<MotionListener> heard = listeners.computeIfAbsent(Objects.requireNonNull(kernel, "kernel"),
            (Id added) -> new CopyOnWriteArrayList<>());
        heard.add(Objects.requireNonNull(listener, "listener"));
        return () -> heard.remove(listener);
    }

    private void act(UUID uuid, MotionFrame.MotionAct frame) {
        Grant grant = find(uuid, frame.ability());
        PlayerRef player = player(uuid);
        if (player == null) {
            grants.remove(uuid);
            MoveTolerance.close(uuid);
            return;
        }
        MotionAbility kernel = DeclarationLog.snapshot().motions().get(frame.ability());
        if (grant == null || kernel == null || frame.sequence() <= grant.sequence) {
            return;
        }
        grant.sequence = frame.sequence();
        int now = player.ticksLived();
        MotionState before = grant.at(now);
        PlayerBody body = kernel.mounted() ? PlayerBody.vehicle(player) : new PlayerBody(player);
        if (body == null) {
            return;
        }
        Loc location = player.location();
        MotionValidation.Verdict verdict = MotionValidation.check(kernel, body,
            MotionBits.replay(frame.flags(), location.direction(), frame.clientTick()), before, grant.tuning,
            frame.position(), frame.velocity(), frame.spend());
        if (!verdict.accepted()) {
            Vec3 velocity = player.movement();
            send(uuid, new MotionFrame.MotionCorrect(frame.ability(), frame.sequence(), body.position(), velocity,
                before.charges(), before.cooldownTicks(), 0));
            return;
        }
        grant.state = verdict.state();
        grant.stamp = now;
        if (!kernel.mounted()) {
            tolerate(player, verdict.reach());
        }
        Vec3 arrival = verdict.arrival();
        if (arrival != null) {
            ModRefs.player(player).setPos(arrival.x(), arrival.y(), arrival.z());
        }
        if (verdict.result().noCollideTicks() > 0) {
            PhaseTable.SERVER.open(uuid, verdict.result().noCollideTicks(),
                PhaseTable.sinkFloor(arrival == null ? frame.position().y() : arrival.y(), verdict.result()));
        }
        if (kernel.mounted() && verdict.replayed() && verdict.result().velocity() != null) {
            driveUnsteered(player, frame.velocity());
        }
        List<MotionListener> heard = listeners.get(frame.ability());
        if (heard != null) {
            for (MotionListener listener : heard) {
                listener.acted(player, verdict.result());
            }
        }
        FxCue cue = verdict.result().cue();
        if (cue != null) {
            showCue(player, frame.ability(), cue);
        }
    }

    /**
     * A mount nobody steers, such as a ridden golem, ignores the rider's movement packets, so the server moves it by
     * the accepted act; a steered mount already moves with its rider's packets.
     */
    private static void driveUnsteered(PlayerRef rider, Vec3 velocity) {
        Entity mount = ModRefs.player(rider).getVehicle();
        EntityRef vehicle = rider.vehicle();
        if (mount == null || vehicle == null || mount.getControllingPassenger() != null) {
            return;
        }
        vehicle.setVelocity(velocity);
    }

    /** Lets the player's next moves cover {@code reach} blocks per packet for a few ticks without "moved too quickly". */
    private static void tolerate(PlayerRef player, double reach) {
        ServerPlayer body = ModRefs.player(player);
        MoveTolerance.open(player.uuid(), System.identityHashCode(body), System.identityHashCode(body.level()),
            body.tickCount, reach);
    }

    /** Plays an accepted act's cue on the actor for every other viewer nearby; the actor played it when predicting. */
    private static void showCue(PlayerRef actor, Id kernel, FxCue cue) {
        Loc at = actor.location();
        if (at == null || at.world() == null) {
            return;
        }
        int slash = kernel.path().indexOf('/');
        Id skill = slash > 0 ? Id.of(kernel.namespace(), kernel.path().substring(0, slash)) : null;
        FxFrame.Cue frame = new FxFrame.Cue(cue.id(), skill, new Vec3(at.x(), at.y(), at.z()), actor.entityId(), cue.args());
        Vec3 origin = new Vec3(at.x(), at.y(), at.z());
        for (PlayerRef viewer : at.world().players()) {
            UUID id = viewer.uuid();
            Loc seen = viewer.location();
            if (id.equals(actor.uuid()) || seen == null || !FidelityChannels.has(id, FidelityProtocol.FX_CUES)
                || origin.distanceSquared(new Vec3(seen.x(), seen.y(), seen.z())) > CUE_RANGE * CUE_RANGE) {
                continue;
            }
            FidelityChannels.send(id, frame, FxPriority.GAMEPLAY);
        }
    }

    private void sync(UUID uuid, Id kernel, Grant grant, int now) {
        MotionState state = grant.at(now);
        send(uuid, new MotionFrame.MotionState(kernel, true, grant.tuning.level(), grant.tuning.scalars(),
            state.charges(), state.cooldownTicks()));
    }

    private static void send(UUID uuid, MotionFrame.ToClient frame) {
        if (FidelityChannels.has(uuid, FidelityProtocol.MOTION)) {
            FidelityChannels.send(uuid, frame);
        }
    }

    private Grant find(UUID uuid, Id kernel) {
        Map<Id, Grant> owned = grants.get(uuid);
        return owned == null ? null : owned.get(kernel);
    }

    private static PlayerRef player(UUID uuid) {
        AdaptCore core = AdaptCore.current();
        if (core == null) {
            return null;
        }
        PlayerRef player = core.getPlatform().host().player(uuid);
        return player == null || !player.isOnline() ? null : player;
    }

    /** One player's grant of one kernel; touched only on the server thread. */
    private static final class Grant {
        private MotionTuning tuning;
        private MotionState state;
        private int stamp;
        private int sequence = Integer.MIN_VALUE;

        private Grant(MotionTuning tuning, MotionState state, int stamp) {
            this.tuning = tuning;
            this.state = state;
            this.stamp = stamp;
        }

        /** The state with its cooldown run down to {@code now}; a respawn resets the clock and ends the cooldown. */
        private MotionState at(int now) {
            int elapsed = now - stamp;
            int left = elapsed < 0 ? 0 : Math.max(0, state.cooldownTicks() - elapsed);
            return state.withCooldown(left);
        }
    }
}
