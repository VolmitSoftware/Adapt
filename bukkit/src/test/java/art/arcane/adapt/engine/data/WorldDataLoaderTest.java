package art.arcane.adapt.engine.data;

import art.arcane.adapt.engine.data.unit.PlacementStamp;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

/** The Bukkit world events reach the mantle data, and no world stays referenced after it unloads. */
@Timeout(60)
class WorldDataLoaderTest extends MatterWorldTestBase {
  private static final PlacementStamp STAMP = new PlacementStamp(4, 5, 6);

  private final WorldDataLoader loader = new WorldDataLoader();

  @AfterEach
  void stopWorlds() {
    WorldData.stop();
  }

  @Test
  void theLoaderHandlesSavesAndUnloadsAndSkipsACancelledUnload() throws NoSuchMethodException {
    assertThat(handler(WorldSaveEvent.class)).isNotNull();
    EventHandler unload = handler(WorldUnloadEvent.class);
    assertThat(unload.priority()).isEqualTo(EventPriority.MONITOR);
    assertThat(unload.ignoreCancelled()).isTrue();
  }

  @Test
  void aWorldSaveWritesItsDataWithoutClosingIt() throws Exception {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData data = WorldData.of(world);
    data.set(1, 64, 1, STAMP);
    File file = Mantle.fileForRegion(mantleFolder(WORLD), 0, 0);
    assertThat(file).doesNotExist();

    loader.on(new WorldSaveEvent(world));

    for (int wait = 0; wait < 500 && !file.exists(); wait++) {
      Thread.sleep(20L);
    }
    assertThat(open(WORLD).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
    assertThat(WorldData.of(world)).isSameAs(data);
    assertThat(data.get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
  }

  @Test
  void anUnloadWritesTheDataAndRetiresTheTickingObject() {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData data = WorldData.of(world);
    data.set(1, 64, 1, STAMP);

    loader.on(new WorldUnloadEvent(world));
    loader.on(new WorldSaveEvent(world));

    assertThat(data.isRuntimeRegistered()).isFalse();
    assertThat(open(WORLD).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
  }

  @Test
  void dataOpenedByAStaleReferenceIsWrittenAndClosedOnItsNextTick() {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData first = WorldData.of(world);
    loader.on(new WorldUnloadEvent(world));

    WorldData late = WorldData.of(world);
    late.set(1, 64, 1, STAMP);
    late.onTick();

    assertThat(late).isNotSameAs(first);
    assertThat(late.isRuntimeRegistered()).isFalse();
    assertThat(open(WORLD).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
  }

  @Test
  void aWorldThatLoadsAgainNeverSharesItsFolderWithASecondOpenMantle() {
    World old = world(WORLD);
    loader.on(new WorldLoadEvent(old));
    loader.on(new WorldUnloadEvent(old));
    WorldData stale = WorldData.of(old);
    stale.set(1, 64, 1, STAMP);
    World reloaded = world(WORLD);

    loader.on(new WorldLoadEvent(reloaded));

    WorldData current = WorldData.of(reloaded);
    assertThat(current).isNotSameAs(stale);
    assertThat(stale.isRuntimeRegistered()).isFalse();
    assertThat(current.get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
    assertThat(WorldData.of(old)).isSameAs(current);
  }

  @Test
  void dataThatCannotBeWrittenAtUnloadReturnsWhenTheWorldLoadsAgain() throws IOException {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData.of(world).set(1, 64, 1, STAMP);
    File blocker = blockWrites(WORLD);
    loader.on(new WorldUnloadEvent(world));
    World reloaded = world(WORLD);

    loader.on(new WorldLoadEvent(reloaded));

    assertThat(WorldData.of(reloaded).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
    Files.delete(blocker.toPath());
    loader.on(new WorldUnloadEvent(reloaded));
    assertThat(open(WORLD).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
  }

  @Test
  void dataThatCannotBeWrittenAtUnloadIsWrittenByALaterRetry() throws IOException {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData.of(world).set(1, 64, 1, STAMP);
    File blocker = blockWrites(WORLD);
    loader.on(new WorldUnloadEvent(world));
    UnsavedMantles.closeAll();
    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 0, 0)).doesNotExist();

    Files.delete(blocker.toPath());
    UnsavedMantles.closeAll();

    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 0, 0)).exists();
    assertThat(open(WORLD).get(1, 64, 1, PlacementStamp.class)).isEqualTo(STAMP);
  }

  @Test
  void regionsWithAPlayerInOrBesideThemAreKept() {
    World world = world(WORLD);
    Player edge = player(world, -5, 500);
    Player middle = player(world, 5_376, 256);
    lenient().when(world.getPlayers()).thenReturn(List.of(edge, middle));

    assertThat(open(world).occupiedRegions()).containsExactlyInAnyOrder(
        Mantle.key(-1, 0), Mantle.key(0, 0), Mantle.key(-1, 1), Mantle.key(0, 1), Mantle.key(10, 0));
  }

  private static Player player(World world, int x, int z) {
    Player player = mock(Player.class);
    lenient().when(player.getLocation()).thenReturn(new Location(world, x, 64, z));
    return player;
  }

  private static EventHandler handler(Class<? extends Event> type) throws NoSuchMethodException {
    return WorldDataLoader.class.getMethod("on", type).getAnnotation(EventHandler.class);
  }
}
