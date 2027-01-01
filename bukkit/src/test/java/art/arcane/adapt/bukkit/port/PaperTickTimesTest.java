package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.engine.tick.TickPressure;
import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import org.bukkit.Server;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaperTickTimesTest {
  @AfterEach
  void reset() {
    TickPressure.reset();
  }

  @Test
  void tickEndEventsDriveThePressureUntilTheFeedStops() throws Exception {
    Plugin plugin = mock(Plugin.class);
    Server server = mock(Server.class);
    PluginManager plugins = mock(PluginManager.class);
    when(plugin.getServer()).thenReturn(server);
    when(server.getPluginManager()).thenReturn(plugins);

    Listener listener = PaperTickTimes.start(plugin);

    ArgumentCaptor<EventExecutor> executor = ArgumentCaptor.forClass(EventExecutor.class);
    verify(plugins).registerEvent(eq(ServerTickEndEvent.class), eq(listener), any(EventPriority.class),
        executor.capture(), eq(plugin));
    executor.getValue().execute(listener, new ServerTickEndEvent(1, 20D, 30_000_000L));
    assertThat(TickPressure.current()).isZero();
    executor.getValue().execute(listener, new ServerTickEndEvent(2, 70D, 0L));
    assertThat(TickPressure.current()).isPositive();

    PaperTickTimes.stop(listener);
    assertThat(TickPressure.current()).isZero();
  }
}
