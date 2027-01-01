package art.arcane.adapt.engine.data;

import art.arcane.adapt.content.golem.plinth.PlinthSlotItem;
import art.arcane.adapt.engine.data.unit.PlacementStamp;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.volmlib.util.mantle.runtime.Mantle;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.event.world.WorldSaveEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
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
  void aRegionThatStaysUnwritableDoesNotKeepTheOthersFromALaterRetry() throws IOException {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    ItemRef broken = item("broken");
    doThrow(new IllegalStateException("no encoder")).when(itemOps()).encode(broken);
    WorldData.of(world).set(1_025, 64, 1, PlinthSlotItem.of(UUID.randomUUID(), broken));
    for (int region : new int[] {0, 1, 3, 4}) {
      WorldData.of(world).set((region << 9) + 1, 64, 1, STAMP);
    }
    File blocker = blockWrites(WORLD);
    loader.on(new WorldUnloadEvent(world));
    Files.delete(blocker.toPath());

    UnsavedMantles.closeAll();

    for (int region : new int[] {0, 1, 3, 4}) {
      assertThat(Mantle.fileForRegion(mantleFolder(WORLD), region, 0)).as("region %d", region).exists();
    }
    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 2, 0)).doesNotExist();
    doReturn(new String(itemBytes("broken"), StandardCharsets.US_ASCII)).when(itemOps()).encode(broken);
    UnsavedMantles.closeAll();
    assertThat(Mantle.fileForRegion(mantleFolder(WORLD), 2, 0)).exists();
  }

  @Test
  void savedDataAroundAnArrivingPlayerIsReadAhead() throws Exception {
    World world = world(WORLD);
    loader.on(new WorldLoadEvent(world));
    WorldData.of(world).set(-1, 64, -1, STAMP);
    WorldData.of(world).set(5_000, 64, 5_000, STAMP);
    loader.on(new WorldUnloadEvent(world));
    World reloaded = world(WORLD);
    loader.on(new WorldLoadEvent(reloaded));
    AdaptMantle mantle = mantle(WorldData.of(reloaded));
    Player player = player(reloaded, -1, -1);

    loader.on(new PlayerJoinEvent(player, "joined"));
    awaitLoaded(mantle, Mantle.key(-1, -1));
    loader.on(new PlayerTeleportEvent(player, player.getLocation(), new Location(reloaded, 5_000, 64, 5_000)));
    awaitLoaded(mantle, Mantle.key(9, 9));

    assertThat(mantle.getLoadedRegions().keySet()).containsExactlyInAnyOrder(Mantle.key(-1, -1), Mantle.key(9, 9));
  }

  @Test
  void aCancelledTeleportReadsNothingAhead() throws NoSuchMethodException {
    EventHandler teleport = handler(PlayerTeleportEvent.class);
    assertThat(teleport.priority()).isEqualTo(EventPriority.MONITOR);
    assertThat(teleport.ignoreCancelled()).isTrue();
  }

  @Test
  void regionsWithAPlayerInOrBesideThemAreKept() {
    World world = world(WORLD);
    Player edge = player(world, -5, 500);
    Player middle = player(world, 5_376, 256);
    lenient().when(world.getPlayers()).thenReturn(List.of(edge, middle));
    WorldData data = open(world);

    data.trackPlayers();

    assertThat(data.occupiedRegions()).containsExactlyInAnyOrder(
        Mantle.key(-1, 0), Mantle.key(0, 0), Mantle.key(-1, 1), Mantle.key(0, 1), Mantle.key(10, 0));
  }

  private static Player player(World world, int x, int z) {
    Player player = mock(Player.class);
    lenient().when(player.getUniqueId()).thenReturn(UUID.randomUUID());
    lenient().when(player.getLocation()).thenReturn(new Location(world, x, 64, z));
    return player;
  }

  private static void awaitLoaded(AdaptMantle mantle, Long region) throws InterruptedException {
    for (int wait = 0; wait < 500 && !mantle.getLoadedRegions().containsKey(region); wait++) {
      Thread.sleep(20L);
    }
    assertThat(mantle.getLoadedRegions()).containsKey(region);
  }

  private static AdaptMantle mantle(WorldData data) throws ReflectiveOperationException {
    Field field = WorldData.class.getDeclaredField("mantle");
    field.setAccessible(true);
    return (AdaptMantle) field.get(data);
  }

  private static EventHandler handler(Class<? extends Event> type) throws NoSuchMethodException {
    return WorldDataLoader.class.getMethod("on", type).getAnnotation(EventHandler.class);
  }
}
