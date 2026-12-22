package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChunkTicketsTest {
  private final List<EventSubscription> subscriptions = new ArrayList<>();
  private final Object rift = new Object();
  private final Object golem = new Object();
  private FakeWorld world;

  @BeforeEach
  void start() {
    world = new FakeWorld("tickets");
    ChunkTickets.register(registrar());
  }

  @AfterEach
  void stop() {
    ChunkTickets.releaseAll(rift);
    ChunkTickets.releaseAll(golem);
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
  }

  @Test
  void theTicketStaysUntilTheLastHolderLetsGo() {
    assertThat(ChunkTickets.hold(world, 1, 2, rift)).isTrue();
    assertThat(ChunkTickets.hold(world, 1, 2, golem)).isTrue();

    ChunkTickets.release(world, 1, 2, rift, true);
    assertThat(world.chunkTickets()).containsExactly(new ChunkPos(1, 2));

    ChunkTickets.release(world, 1, 2, golem, true);
    assertThat(world.chunkTickets()).isEmpty();
  }

  @Test
  void releasingANonHolderChangesNothing() {
    ChunkTickets.hold(world, 0, 0, rift);

    ChunkTickets.release(world, 0, 0, golem, false);

    assertThat(world.chunkTickets()).containsExactly(new ChunkPos(0, 0));
  }

  @Test
  void releaseAllLetsGoOfEveryChunkTheHolderHeld() {
    ChunkTickets.hold(world, 0, 0, rift);
    ChunkTickets.hold(world, 5, 5, rift);
    ChunkTickets.hold(world, 5, 5, golem);

    ChunkTickets.releaseAll(rift);

    assertThat(world.chunkTickets()).containsExactly(new ChunkPos(5, 5));
  }

  @Test
  void stoppingAdaptReleasesEveryTicket(@TempDir Path data) {
    TestAdapt adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of());
    ChunkTickets.hold(world, 0, 0, rift);
    ChunkTickets.hold(world, 3, -1, golem);

    adapt.close();

    assertThat(world.chunkTickets()).isEmpty();
    assertThat(ChunkTickets.hold(world, 0, 0, golem)).isTrue();
    assertThat(world.chunkTickets()).containsExactly(new ChunkPos(0, 0));
  }

  private ContentRegistrar registrar() {
    return (ContentRegistrar) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {ContentRegistrar.class},
        (Object proxy, Method method, Object[] args) -> {
          if (method.getName().equals("listener")) {
            subscriptions.add(AdaptApi.events().subscribe(args[0]));
            return null;
          }
          throw new UnsupportedOperationException(method.getName());
        });
  }
}
