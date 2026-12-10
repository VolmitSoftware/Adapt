package art.arcane.adapt.client.fx;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class FidelityClientNetTest {
    @Test
    void headerShowAndClearUseTheReceivingPacketQueueBetweenTwoVanillaOpens() {
        Queue<Runnable> packets = new ArrayDeque<>();
        Queue<Runnable> clientTasks = new ArrayDeque<>();
        AtomicReference<String> active = new AtomicReference<>();
        List<String> handled = new ArrayList<>();

        packets.add(() -> active.set("A"));
        FxFrame.Hud show = new FxFrame.Hud(HudWidgets.MENU_HEADER, FxArgs.EMPTY);
        FidelityClientNet.clientDispatcher(show, clientTasks::add, packets::add)
                .accept(() -> handled.add("show " + active.get()));
        FxFrame.HudClear clear = new FxFrame.HudClear(HudWidgets.MENU_HEADER, null);
        FidelityClientNet.clientDispatcher(clear, clientTasks::add, packets::add)
                .accept(() -> handled.add("clear " + active.get()));
        packets.add(() -> {
            active.set("B");
            handled.add("open B");
        });
        FxFrame.Hud ordinary = new FxFrame.Hud(HudWidgets.METER, FxArgs.EMPTY);
        FidelityClientNet.clientDispatcher(ordinary, clientTasks::add, packets::add)
                .accept(() -> handled.add("ordinary " + active.get()));

        packets.forEach(Runnable::run);
        clientTasks.forEach(Runnable::run);
        assertEquals(List.of("show A", "clear A", "open B", "ordinary B"), handled);
    }

    @Test
    void aLoaderWithoutASeparateHeaderQueueKeepsItsExistingDispatch() {
        Consumer<Runnable> ordinary = Runnable::run;
        FxFrame.Hud show = new FxFrame.Hud(HudWidgets.MENU_HEADER, FxArgs.EMPTY);

        assertSame(ordinary, FidelityClientNet.clientDispatcher(show, ordinary, null));
    }
}
