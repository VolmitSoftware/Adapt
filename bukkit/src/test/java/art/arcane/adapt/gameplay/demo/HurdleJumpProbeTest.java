package art.arcane.adapt.gameplay.demo;

import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.content.skill.CraftingDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.AnnotatedHandlers;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HurdleJumpProbeTest {
    private final PlayerRef actor = mock(PlayerRef.class);
    private final WorldRef world = mock(WorldRef.class);
    private final AtomicLong tick = new AtomicLong(100);
    private final List<Throwable> errors = new ArrayList<>();
    private final AdaptEventBus bus = new AdaptEventBus((owner, event, failure) -> errors.add(failure));

    @Test
    void recordsTheFirstCallbackAndEarlyTravelOnTheSameTake() {
        when(actor.uuid()).thenReturn(UUID.randomUUID());
        Loc start = new Loc(world, 0.5, 64, 2.0);
        when(actor.location()).thenReturn(start);
        AtomicReference<Vec3> velocity = new AtomicReference<>(new Vec3(0, 0.42, 0.2));
        when(actor.velocity()).thenAnswer(ignored -> velocity.get());
        bus.register(this, PlayerJumpEvent.class, EventPriority.MONITOR, event -> velocity.set(new Vec3(0, 0.42, 0.86)));
        HurdleJumpProbe probe = new HurdleJumpProbe(tick::get, () -> MotionPort.NONE);
        AnnotatedHandlers.register(bus, probe);

        assertThat(probe.execute(actor, "arm")).endsWith("armed");
        assertThat(probe.execute(actor, "read")).endsWith("waiting");
        PlayerJumpEvent before = new PlayerJumpEvent(actor, start);
        bus.post(before, EventPriority.HIGHEST);
        bus.post(new PlayerJumpEvent(actor, start), EventPriority.MONITOR);
        assertThat(probe.execute(actor, "sample")).endsWith("no completed callback");

        PlayerJumpEvent after = new PlayerJumpEvent(actor, start);
        after.setDispatchId(before.dispatchId());
        bus.post(after, EventPriority.MONITOR);
        tick.set(104);
        when(actor.location()).thenReturn(new Loc(world, 0.5, 64.7, 3.75));
        bus.post(new PlayerJumpEvent(actor, start));
        velocity.set(new Vec3(0, 0.2, 0.4));
        assertThat(probe.execute(actor, "sample")).endsWith("sampled");
        assertThat(probe.execute(actor, "read")).contains("callbackTick=100", "before=" + new Vec3(0, 0.42, 0.2),
                "after=" + new Vec3(0, 0.42, 0.86), "motionPortAvailable=false", "pushCharges=0->0", "sampleTick=104",
                "earlyTravelZ=1.75", "earlyVelocity=" + new Vec3(0, 0.2, 0.4));
        assertThat(probe.execute(actor, "read")).endsWith("waiting");
        assertThat(errors).isEmpty();
    }

    @Test
    void reportsPortChargesAndDropsAnArmedTakeWhenItsActorLeaves() {
        when(actor.uuid()).thenReturn(UUID.randomUUID());
        Loc start = new Loc(world, 0.5, 64, 2.0);
        when(actor.location()).thenReturn(start);
        when(actor.velocity()).thenReturn(Vec3.ZERO);
        MotionPort port = mock(MotionPort.class);
        when(port.available()).thenReturn(true);
        when(port.state(actor, CraftingDeclarations.KERNEL_PUSH)).thenReturn(MotionState.IDLE, MotionState.IDLE.withCharges(1));
        HurdleJumpProbe probe = new HurdleJumpProbe(tick::get, () -> port);
        AnnotatedHandlers.register(bus, probe);

        probe.execute(actor, "arm");
        assertThat(probe.execute(actor, "sample")).endsWith("no completed callback");
        bus.post(new PlayerJumpEvent(actor, start));
        probe.execute(actor, "sample");
        assertThat(probe.execute(actor, "read")).contains("motionPortAvailable=true", "pushCharges=0->1");

        probe.execute(actor, "arm");
        bus.post(new PlayerJumpEvent(actor, start));
        probe.execute(actor, "sample");
        bus.post(new PlayerQuitEvent(actor));
        assertThat(probe.execute(actor, "read")).endsWith("waiting");
        assertThat(probe.execute(actor, "sample")).endsWith("no completed callback");
        assertThat(errors).isEmpty();
    }
}
