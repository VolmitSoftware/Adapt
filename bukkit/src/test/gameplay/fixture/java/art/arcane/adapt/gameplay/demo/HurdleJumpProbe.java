package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.gameplay.Fixtures;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Records the first complete jump callback and the row's early position sample for one armed take. */
public final class HurdleJumpProbe {
    private static final String REPLY = "ADAPT_QA DEMO HURDLE_JUMP ";

    private final Map<UUID, Take> takes = new ConcurrentHashMap<>();
    private final LongSupplier tick;
    private final Supplier<MotionPort> motionPort;

    public HurdleJumpProbe() {
        this(() -> Fixtures.host().currentTick(), MotionPort::current);
    }

    HurdleJumpProbe(LongSupplier tick, Supplier<MotionPort> motionPort) {
        this.tick = tick;
        this.motionPort = motionPort;
    }

    public String execute(PlayerRef player, String action) {
        UUID actor = player.uuid();
        return switch (action) {
            case "arm" -> {
                takes.put(actor, new Take(null, null, null));
                yield REPLY + "armed";
            }
            case "sample" -> {
                Take take = takes.computeIfPresent(actor, (id, current) -> current.after() == null ? current
                        : new Take(current.before(), current.after(), new Early(tick.getAsLong(), player.location().z(), player.velocity())));
                yield REPLY + (take != null && take.early() != null ? "sampled" : "no completed callback");
            }
            case "read" -> {
                Take take = takes.get(actor);
                if (take == null || take.early() == null || !takes.remove(actor, take)) {
                    yield REPLY + "waiting";
                }
                Callback before = take.before();
                Callback after = take.after();
                Early early = take.early();
                yield REPLY + "callbackTick=" + before.tick() + " before=" + before.velocity() + " after=" + after.velocity()
                        + " motionPortAvailable=" + after.portAvailable() + " pushCharges=" + before.charges() + "->" + after.charges()
                        + " sampleTick=" + early.tick() + " earlyTravelZ=" + (early.z() - before.z()) + " earlyVelocity=" + early.velocity();
            }
            default -> throw new IllegalArgumentException("Unknown hurdle-jump action " + action);
        };
    }

    @Handle(priority = EventPriority.HIGHEST)
    public void beforeJump(PlayerJumpEvent event) {
        takes.computeIfPresent(event.player().uuid(), (id, take) -> take.after() == null
                ? new Take(callback(event), null, null) : take);
    }

    // The fixture registers after Adapt. Its MONITOR handler runs after the ability's MONITOR handler.
    @Handle(priority = EventPriority.MONITOR)
    public void afterJump(PlayerJumpEvent event) {
        takes.computeIfPresent(event.player().uuid(), (id, take) -> take.after() == null && take.before() != null
                && take.before().dispatchId() == event.dispatchId() ? new Take(take.before(), callback(event), null) : take);
    }

    @Handle
    public void quit(PlayerQuitEvent event) {
        takes.remove(event.player().uuid());
    }

    private Callback callback(PlayerJumpEvent event) {
        PlayerRef player = event.player();
        MotionPort port = motionPort.get();
        boolean available = port.available();
        int charges = available ? port.state(player, CraftingDeclarations.KERNEL_PUSH).charges() : 0;
        return new Callback(event.dispatchId(), tick.getAsLong(), player.location().z(), player.velocity(), available, charges);
    }

    private record Callback(long dispatchId, long tick, double z, Vec3 velocity, boolean portAvailable, int charges) { }

    private record Early(long tick, double z, Vec3 velocity) { }

    private record Take(Callback before, Callback after, Early early) { }
}
