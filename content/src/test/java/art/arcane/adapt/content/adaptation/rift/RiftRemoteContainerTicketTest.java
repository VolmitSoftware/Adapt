package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Every remote container registry holding a chunk keeps the one shared chunk ticket until the last lets go. */
class RiftRemoteContainerTicketTest {
  @Test
  void aSecondHolderLettingGoKeepsTheTicketForTheFirst() throws Exception {
    WorldRef world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.addChunkTicket(2, 1)).thenReturn(true);
    Loc target = new Loc(world, 33D, 64D, 17D);
    RiftAccessViewRegistry.ChunkKey chunk = new RiftAccessViewRegistry.ChunkKey(world.uid(), 2, 1);
    RiftRemoteContainers access = registry();
    RiftRemoteContainers pocket = registry();

    ensure(access, target, chunk);
    ensure(pocket, target, chunk);
    release(pocket, chunk);

    verify(world, never()).removeChunkTicket(2, 1);
    verify(world, never()).requestChunkUnload(2, 1);

    release(access, chunk);

    verify(world, times(1)).removeChunkTicket(2, 1);
  }

  private static RiftRemoteContainers registry() {
    return new RiftRemoteContainers(mock(Adaptation.class), (PlayerRef p) -> {
    }, (PlayerRef p) -> {
    });
  }

  private static void ensure(RiftRemoteContainers containers, Loc target, RiftAccessViewRegistry.ChunkKey chunk)
      throws Exception {
    Method ensure = RiftRemoteContainers.class.getDeclaredMethod("ensureTicket", Loc.class,
        RiftAccessViewRegistry.ChunkKey.class);
    ensure.setAccessible(true);
    ensure.invoke(containers, target, chunk);
  }

  private static void release(RiftRemoteContainers containers, RiftAccessViewRegistry.ChunkKey chunk) throws Exception {
    Method release = RiftRemoteContainers.class.getDeclaredMethod("releaseTicketOwned",
        RiftAccessViewRegistry.ChunkKey.class, boolean.class);
    release.setAccessible(true);
    release.invoke(containers, chunk, true);
  }
}
