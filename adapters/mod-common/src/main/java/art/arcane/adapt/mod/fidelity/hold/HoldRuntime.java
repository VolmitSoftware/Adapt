package art.arcane.adapt.mod.fidelity.hold;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.declare.EntityKind;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.internal.HostPlatform;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.MotionFrame;
import art.arcane.adapt.mod.platform.ModHosts;
import art.arcane.adapt.mod.platform.ModPlatform;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Every live hold and every creature in flight from one, ticked on the server thread. */
final class HoldRuntime {
    static final HoldRuntime INSTANCE = new HoldRuntime();
    static final Id SLOW_KEY = Id.adapt("hold_slow");
    static final double VIEW_RANGE = 128.0D;
    static final int STATE_INTERVAL = 4;
    static final float STATE_STEP = 0.02F;
    static final int FLIGHT_TICKS = 80;
    static final double STOP_SHARE = 0.3D;
    static final double CORRECT_DISTANCE = 2.0D;

    private final Map<UUID, ModHold> byHolder = new LinkedHashMap<>();
    private final Map<UUID, ModHold> byTarget = new LinkedHashMap<>();
    private final List<ModHold> fixed = new ArrayList<>();
    private final List<Flight> flights = new ArrayList<>();
    private final List<BiConsumer<Hold, EntityRef>> passListeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean hooked = new AtomicBoolean();
    private volatile HoldSettings settings = HoldSettings.defaults();

    private static final class Flight {
        private final ModHold hold;
        private final EntityRef target;
        private Vec3 last;
        private int ticks;

        private Flight(ModHold hold, EntityRef target, Vec3 velocity) {
            this.hold = hold;
            this.target = target;
            this.last = velocity;
        }
    }

    private HoldRuntime() {
    }

    void start(HoldSettings loaded) {
        settings = loaded;
        if (hooked.compareAndSet(false, true)) {
            ModHosts.onServerTick(server -> tick());
            ModHosts.onServerStopping(server -> clear());
        }
    }

    HoldSettings settings() {
        return settings;
    }

    boolean busy(EntityRef entity) {
        UUID id = entity.uuid();
        return byHolder.containsKey(id) || byTarget.containsKey(id);
    }

    Optional<Hold> of(EntityRef holder) {
        return Optional.ofNullable(byHolder.get(holder.uuid()));
    }

    Optional<Hold> holding(EntityRef target) {
        return Optional.ofNullable(byTarget.get(target.uuid()));
    }

    static boolean stillsAi(UUID target) {
        ModHold hold = INSTANCE.byTarget.get(target);
        return hold != null && hold.restoreAware();
    }

    static boolean shields(UUID target, UUID attacker) {
        ModHold hold = attacker == null ? null : INSTANCE.byTarget.get(target);
        return hold != null && attacker.equals(hold.holder().uuid());
    }

    Optional<Hold> begin(LivingRef holder, LivingRef target, HoldSpec spec, double mass, double maxMass) {
        return seat(holder, null, hand(holder, spec), target, spec, mass, maxMass);
    }

    /** Holds the target on an anchor fixed at {@code at}; the target's feet sit at the anchor. */
    Optional<Hold> beginFixed(LivingRef target, Loc at, HoldSpec spec, double mass, double maxMass) {
        return seat(null, at, at, target, spec, mass, maxMass);
    }

    private Optional<Hold> seat(@Nullable LivingRef holder, @Nullable Loc fixed, Loc spawnAt, LivingRef target,
                                HoldSpec spec, double mass, double maxMass) {
        Optional<HoldBody> spawned = HoldBodies.spawn(spawnAt);
        if (spawned.isEmpty()) {
            return Optional.empty();
        }
        HoldBody body = spawned.get();
        boolean player = target instanceof PlayerRef;
        if (!player && !body.seat(target)) {
            body.discard();
            return Optional.empty();
        }
        HoldSpec.BreakFree mode = player ? HoldSpec.BreakFree.JUMP_TAPS : spec.breakFree();
        int limit = HoldMath.limitTicks(spec.maxTicks(), mode, mass, maxMass, player);
        boolean restoreAware = false;
        if (!spec.targetMayAct() && target instanceof MobRef mob && mob.isAware()) {
            mob.setAware(false);
            restoreAware = true;
        }
        ModHold hold = new ModHold(this, holder, fixed, target, null, spec, body, mass, maxMass, limit, restoreAware);
        open(hold, target.uuid());
        return Optional.of(hold);
    }

    Optional<Hold> beginBlock(PlayerRef holder, BlockRef block, HoldSpec spec, double mass, double maxMass) {
        Optional<HoldBody> spawned = HoldBodies.spawn(hand(holder, spec));
        if (spawned.isEmpty()) {
            return Optional.empty();
        }
        HoldBody body = spawned.get();
        BlockStateRef state = block.state();
        body.seatBlock(state);
        block.setType(Id.minecraft("air"), true);
        int limit = HoldMath.limitTicks(spec.maxTicks(), HoldSpec.BreakFree.NEVER, mass, maxMass, false);
        ModHold hold = new ModHold(this, holder, null, null, state, spec, body, mass, maxMass, limit, false);
        open(hold, body.entity().uuid());
        return Optional.of(hold);
    }

    private void open(ModHold hold, UUID targetId) {
        LivingRef holder = hold.holderOrNull();
        byTarget.put(targetId, hold);
        if (holder != null) {
            byHolder.put(holder.uuid(), hold);
            double slow = HoldMath.holderSlow(hold.spec().holderSlow(), hold.mass(), hold.maxMass());
            if (slow > 0.0D) {
                holder.setTransientModifier(Attributes.MOVEMENT_SPEED,
                        new AttributeMod(SLOW_KEY, -slow, AttributeOperation.ADD_MULTIPLIED_TOTAL));
            }
        } else {
            fixed.add(hold);
        }
        hold.body().moveTo(anchor(hold));
        broadcast(hold, false);
    }

    private static Vec3 anchor(ModHold hold) {
        LivingRef holder = hold.holderOrNull();
        Loc fixed = hold.fixedOrNull();
        return holder != null ? hand(holder, hold.spec()).position() : fixed.position();
    }

    void tick() {
        if (!byHolder.isEmpty()) {
            for (ModHold hold : new ArrayList<>(byHolder.values())) {
                tickHold(hold);
            }
        }
        if (!fixed.isEmpty()) {
            for (ModHold hold : new ArrayList<>(fixed)) {
                tickHold(hold);
            }
        }
        if (!flights.isEmpty()) {
            tickFlights();
        }
    }

    private void tickHold(ModHold hold) {
        LivingRef holder = hold.holderOrNull();
        EntityRef target = hold.targetOrNull();
        if (holder != null && ((holder instanceof PlayerRef player && !player.isOnline()) || holder.isDead()
                || !holder.isValid())) {
            end(hold, HoldEnd.Reason.HOLDER_GONE, null);
            return;
        }
        if (!hold.body().entity().isValid()) {
            end(hold, HoldEnd.Reason.TARGET_GONE, null);
            return;
        }
        WorldRef world = holder != null ? holder.world() : hold.fixedOrNull().world();
        if (target != null && (!target.isValid() || target.isDead() || !target.world().equals(world))) {
            end(hold, HoldEnd.Reason.TARGET_GONE, null);
            return;
        }
        if (!hold.body().entity().world().equals(world)) {
            end(hold, HoldEnd.Reason.HOLDER_GONE, null);
            return;
        }
        int ticks = hold.tick();
        Vec3 hand = anchor(hold);
        hold.body().moveTo(hand);
        if (target instanceof PlayerRef held) {
            follow(held, hand);
        }
        if (target != null && !passListeners.isEmpty()) {
            passes(hold, target);
        }
        float struggle = HoldMath.struggle(ticks, hold.limitTicks(), hold.mass(), hold.maxMass());
        if (ticks % STATE_INTERVAL == 0 && Math.abs(struggle - hold.struggle()) >= STATE_STEP) {
            hold.struggle(struggle);
            hold.body().struggle(struggle);
            broadcast(hold, false);
        }
        if (hold.limitTicks() > 0 && ticks >= hold.limitTicks()) {
            boolean escapes = target instanceof PlayerRef || hold.spec().breakFree() != HoldSpec.BreakFree.NEVER;
            end(hold, escapes ? HoldEnd.Reason.BROKE_FREE : HoldEnd.Reason.TIMED_OUT, null);
        }
    }

    /**
     * A held player stays standing and off any vehicle: its own client keeps it at the hand, and the server only pulls
     * it back when it has strayed.
     */
    private static void follow(PlayerRef held, Vec3 hand) {
        held.setFallDistance(0.0F);
        Vec3 seat = HoldMath.seatPoint(hand, held.height());
        if (held.location().position().distanceSquared(seat) > CORRECT_DISTANCE * CORRECT_DISTANCE) {
            Loc at = held.location();
            held.teleport(new Loc(at.world(), seat.x(), seat.y(), seat.z(), at.yaw(), at.pitch()), TeleportCause.PLUGIN);
        }
    }

    void end(ModHold hold, HoldEnd.Reason reason, @Nullable Vec3 velocity) {
        if (!hold.close()) {
            return;
        }
        LivingRef holder = hold.holderOrNull();
        if (holder != null) {
            byHolder.remove(holder.uuid(), hold);
            holder.removeModifier(Attributes.MOVEMENT_SPEED, SLOW_KEY);
        } else {
            fixed.remove(hold);
        }
        byTarget.values().remove(hold);
        Loc at = hold.body().entity().location();
        hold.body().unseat();
        hold.body().discard();
        EntityRef target = hold.targetOrNull();
        if (hold.restoreAware() && target instanceof MobRef mob) {
            mob.setAware(true);
        }
        broadcast(hold, true);
        Vec3 thrown = reason == HoldEnd.Reason.THROWN && velocity != null ? velocity : Vec3.ZERO;
        BlockStateRef block = hold.block();
        if (block != null) {
            throwBlock(hold, block, at, thrown);
        } else if (target != null && target.isValid() && reason == HoldEnd.Reason.THROWN) {
            target.setFallDistance(0.0F);
            target.setVelocity(thrown);
            flights.add(new Flight(hold, target, thrown));
        }
        Consumer<HoldEnd> onEnd = hold.spec().onEnd();
        if (onEnd != null) {
            onEnd.accept(new HoldEnd(hold, reason, reason == HoldEnd.Reason.THROWN ? thrown : null));
        }
    }

    private void throwBlock(ModHold hold, BlockStateRef block, Loc at, Vec3 velocity) {
        double speed = velocity.length();
        AtomicBoolean landed = new AtomicBoolean();
        ThrownSpec spec = ThrownSpec.builder(EntityKind.THROWN_BLOCK.id())
                .spin(speed > 0.1D ? 12.0D : 0.0D)
                .gravity(0.06D)
                .damage(HoldMath.contactDamage(speed, hold.mass()))
                .placeOnLand()
                .onHit(hit -> {
                    if (landed.compareAndSet(false, true)) {
                        impact(hold, null, hit.at(), speed, hit.entity(), HoldMath.faceNormal(velocity, false));
                    }
                })
                .build();
        ThrownPort.current().throwBlock(hold.holder(), block, at, velocity, spec);
    }

    private void tickFlights() {
        Iterator<Flight> iterator = flights.iterator();
        while (iterator.hasNext()) {
            Flight flight = iterator.next();
            flight.ticks++;
            EntityRef target = flight.target;
            if (!target.isValid() || target.isDead() || flight.ticks > FLIGHT_TICKS) {
                iterator.remove();
                continue;
            }
            Vec3 velocity = target.velocity();
            EntityRef struck = struck(flight);
            boolean stopped = flight.ticks > 2 && (target.isOnGround()
                    || velocity.lengthSquared() < flight.last.lengthSquared() * STOP_SHARE * STOP_SHARE);
            if (struck != null || stopped) {
                iterator.remove();
                double speed = flight.last.length();
                if (target instanceof LivingRef living) {
                    double damage = HoldMath.impactDamage(speed, flight.hold.mass());
                    if (damage > 0.0D) {
                        living.damage(damage, flight.hold.holder());
                    }
                }
                if (struck instanceof LivingRef hit && mayHurt(flight.hold.holder(), struck)) {
                    double damage = HoldMath.contactDamage(speed, flight.hold.mass());
                    if (damage > 0.0D) {
                        hit.damage(damage, flight.hold.holder());
                    }
                }
                impact(flight.hold, target, target.location(), speed, struck,
                        HoldMath.faceNormal(flight.last, target.isOnGround()));
                continue;
            }
            flight.last = velocity;
        }
    }

    private @Nullable EntityRef struck(Flight flight) {
        EntityRef target = flight.target;
        double reach = target.width() * 0.5D + 0.3D;
        for (EntityRef near : target.nearbyEntities(reach, target.height() * 0.5D + 0.3D, reach)) {
            if (near.uuid().equals(target.uuid()) || near.uuid().equals(flight.hold.holder().uuid())) {
                continue;
            }
            if (near instanceof LivingRef && near.isValid() && !near.isDead()) {
                return near;
            }
        }
        return null;
    }

    private void impact(ModHold hold, @Nullable EntityRef thrown, Loc at, double speed, @Nullable EntityRef struck,
                        Vec3 normal) {
        Consumer<HoldImpact> onImpact = hold.spec().onImpact();
        if (onImpact != null) {
            onImpact.accept(new HoldImpact(hold, thrown, at, speed, struck, struck == null ? normal : Vec3.ZERO));
        }
    }

    Subscription onPass(BiConsumer<Hold, EntityRef> listener) {
        passListeners.add(listener);
        return () -> passListeners.remove(listener);
    }

    /** Fires pass listeners once for each entity the held target is carried into. */
    private void passes(ModHold hold, EntityRef target) {
        double reach = target.width() * 0.5D + 0.2D;
        Set<UUID> passed = hold.passed();
        for (EntityRef near : target.nearbyEntities(reach, target.height() * 0.5D + 0.2D, reach)) {
            EntityRef holder = hold.holder();
            if (near.uuid().equals(target.uuid()) || (holder != null && near.uuid().equals(holder.uuid())) || !near.isValid()
                    || !passed.add(near.uuid())) {
                continue;
            }
            for (BiConsumer<Hold, EntityRef> listener : passListeners) {
                listener.accept(hold, near);
            }
        }
    }

    void onAct(UUID player, MotionFrame.HoldAct act) {
        if (act.kind() == MotionFrame.HoldAct.Kind.BREAK_FREE) {
            ModHold held = byTarget.get(player);
            if (held != null && held.targetOrNull() instanceof PlayerRef && held.tap() >= HoldMath.BREAK_FREE_TAPS) {
                end(held, HoldEnd.Reason.BROKE_FREE, null);
            }
            return;
        }
        ModHold hold = byHolder.get(player);
        if (hold == null) {
            return;
        }
        if (act.kind() == MotionFrame.HoldAct.Kind.DROP) {
            end(hold, HoldEnd.Reason.DROPPED, null);
            return;
        }
        Vec3 look = act.look();
        if (look == null || !look.isFinite() || look.lengthSquared() < 1.0E-6D) {
            look = hold.holderOrNull().eyeLocation().direction();
        }
        end(hold, HoldEnd.Reason.THROWN, HoldMath.throwVelocity(look, hold.mass(), hold.maxMass()));
    }

    private void broadcast(ModHold hold, boolean ended) {
        EntityRef target = hold.targetOrNull();
        int targetId = ended ? -1 : (target != null ? target.entityId() : hold.body().entity().entityId());
        MotionFrame.HoldState frame = new MotionFrame.HoldState(hold.holder().entityId(), targetId, hold.isBlock(),
                hold.spec().handOffset(), hold.struggle());
        Loc origin = hold.holder().location();
        List<UUID> inRange = new ArrayList<>();
        for (PlayerRef viewer : origin.world().players()) {
            if (viewer.location().distanceSquared(origin) <= VIEW_RANGE * VIEW_RANGE
                    && FidelityChannels.has(viewer.uuid(), FidelityProtocol.HOLDS)) {
                inRange.add(viewer.uuid());
            }
        }
        UUID heldPlayer = target instanceof PlayerRef held && FidelityChannels.has(held.uuid(), FidelityProtocol.HOLDS)
                ? held.uuid() : null;
        Set<UUID> recipients = recipients(hold.told(), inRange, heldPlayer);
        for (UUID viewer : recipients) {
            FidelityChannels.send(viewer, frame);
        }
        if (ended) {
            hold.told().clear();
        } else {
            hold.told().addAll(recipients);
        }
    }

    /**
     * Who gets a hold frame: viewers near the holder now, everyone an earlier frame reached, and the held player, so
     * the end reaches every client still drawing the hold even after the holder changed world or walked off.
     */
    static Set<UUID> recipients(Set<UUID> told, List<UUID> inRange, @Nullable UUID heldPlayer) {
        Set<UUID> recipients = new LinkedHashSet<>(told);
        recipients.addAll(inRange);
        if (heldPlayer != null) {
            recipients.add(heldPlayer);
        }
        return recipients;
    }

    private void clear() {
        List<ModHold> live = new ArrayList<>(byHolder.values());
        live.addAll(fixed);
        for (ModHold hold : live) {
            hold.close();
            LivingRef holder = hold.holderOrNull();
            if (holder != null) {
                holder.removeModifier(Attributes.MOVEMENT_SPEED, SLOW_KEY);
            }
            BlockStateRef block = hold.block();
            if (block != null) {
                BlockRef at = hold.body().entity().world().blockAt(hold.body().entity().location());
                if (at.isAir()) {
                    at.setState(block, false);
                }
            }
            if (hold.restoreAware() && hold.targetOrNull() instanceof MobRef mob) {
                mob.setAware(true);
            }
            hold.body().unseat();
            hold.body().discard();
        }
        byHolder.clear();
        byTarget.clear();
        fixed.clear();
        flights.clear();
    }

    static boolean mayHurt(EntityRef actor, EntityRef target) {
        if (!(actor instanceof PlayerRef player)) {
            return true;
        }
        HostPlatform platform = ModPlatform.platform();
        return platform != null && platform.protection().allowsDamage(player, target, null);
    }

    private static Loc hand(LivingRef holder, HoldSpec spec) {
        Loc eye = holder.eyeLocation();
        return Loc.of(eye.world(), HoldMath.handPoint(eye.position(), eye.yaw(), eye.pitch(), eye.yaw(),
                spec.handOffset()));
    }
}
