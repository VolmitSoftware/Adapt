package art.arcane.adapt.gameplay.proof;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class QuitCleanupTest {
    private final PlayerRef player = mock(PlayerRef.class);

    @Test
    void everyQuitHandlerRunsOnceWithThePlayer() {
        Memory memory = new Memory();

        assertThat(QuitCleanup.run(player, List.of(memory))).isEmpty();

        assertThat(memory.forgotten).containsExactly(player, player);
        assertThat(memory.joined).isZero();
    }

    @Test
    void aFailingHandlerIsReportedAndTheRestStillRuns() {
        Memory memory = new Memory();

        assertThat(QuitCleanup.run(player, List.of(new Broken(), memory))).containsExactly("Broken: lost");

        assertThat(memory.forgotten).hasSize(2);
    }

    private static class Shared {
        final List<PlayerRef> forgotten = new ArrayList<>();

        @Handle
        public final void leave(PlayerQuitEvent event) {
            forgotten.add(event.player());
        }
    }

    private static final class Memory extends Shared {
        int joined;

        @Handle
        public void on(PlayerQuitEvent event) {
            forgotten.add(event.player());
        }

        @Handle
        public void on(PlayerJoinEvent event) {
            joined++;
        }

        public void unmarked(PlayerQuitEvent event) {
            joined++;
        }
    }

    private static final class Broken {
        @Handle
        public void on(PlayerQuitEvent event) {
            throw new IllegalStateException("lost");
        }
    }
}
