package art.arcane.adapt.content.fx;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.SchedulerForwarding;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.internal.PackLookViewers;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.util.common.scheduling.Tasks;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pack scenes and their routing: a pack holder is shown the item displays and never the blocks, a player without the
 * pack the reverse; parts are hidden by default, lit, eased by the client and faded through the weaker models.
 */
class PackSceneTest {
  private WorldRef world;
  private PlayerRef holder;
  private PlayerRef plain;
  private ContentComponent owner;
  private AdaptCore core;
  private AdaptClock clock;
  private final Set<UUID> loaded = new HashSet<>();
  private final List<ItemDisplayRef> displays = new ArrayList<>();
  private final List<Runnable> scheduled = new ArrayList<>();
  private final List<ItemRef> items = new ArrayList<>();

  @BeforeEach
  void install() {
    core = TestCores.install();
    clock = mock(AdaptClock.class);
    TestCores.setField(core, "systemClock", clock);
    ItemOps ops = mock(ItemOps.class);
    when(ops.create(any(Id.class), anyInt())).thenAnswer(call -> {
      ItemRef item = mock(ItemRef.class);
      when(item.copyWithAmount(anyInt())).thenReturn(item);
      items.add(item);
      return item;
    });
    when(ops.blockState(any(Id.class))).thenReturn(mock(BlockStateRef.class));
    when(core.getPlatform().host().items()).thenReturn(ops);
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.isLoaded()).thenReturn(true);
    holder = player();
    plain = player();
    loaded.add(holder.uuid());
    when(world.players()).thenReturn(List.of(holder, plain));
    when(world.spawnItemDisplay(any(Loc.class), any(ItemRef.class), any())).thenAnswer(call -> {
      ItemDisplayRef display = mock(ItemDisplayRef.class);
      when(display.isValid()).thenReturn(true);
      when(display.data()).thenReturn(mock(DataHolder.class));
      call.<Consumer<ItemDisplayRef>>getArgument(2).accept(display);
      displays.add(display);
      return display;
    });
    owner = mock(ContentComponent.class);
    when(owner.areParticlesEnabled()).thenReturn(true);
    AdaptPorts.install(PackLookViewers.class, new PackLookViewers() {
      @Override
      public boolean loaded(PlayerRef viewer) {
        return loaded.contains(viewer.uuid());
      }
    });
  }

  @AfterEach
  void clear() {
    DisplayRig.closeAll();
    AdaptPorts.uninstall(PackLookViewers.class);
    TestCores.clear();
  }

  private PlayerRef player() {
    PlayerRef player = mock(PlayerRef.class);
    when(player.uuid()).thenReturn(UUID.randomUUID());
    when(player.location()).thenReturn(new Loc(world, 0D, 64D, 0D));
    when(player.world()).thenReturn(world);
    when(player.isOnline()).thenReturn(true);
    return player;
  }

  private void run(String toml, Runnable body) throws Exception {
    AdaptConfig config = TomlCodec.fromToml(toml, AdaptConfig.class);
    try (MockedStatic<AdaptConfig> configuration = mockStatic(AdaptConfig.class);
         MockedStatic<Tasks> scheduling = SchedulerForwarding.mockTasks()) {
      configuration.when(AdaptConfig::get).thenReturn(config);
      scheduling.when(() -> Tasks.runEntity(any(PlayerRef.class), any(Runnable.class))).thenAnswer(call -> {
        call.<Runnable>getArgument(1).run();
        return true;
      });
      scheduling.when(() -> Tasks.runAt(any(Loc.class), any(Runnable.class), anyInt())).thenAnswer(call -> {
        scheduled.add(call.<Runnable>getArgument(1));
        return true;
      });
      body.run();
    }
  }

  @Test
  void viewersAreSplitByWhoLoadedThePack() {
    assertThat(PackLook.viewer(holder)).isTrue();
    assertThat(PackLook.plainViewer(holder)).isFalse();
    assertThat(PackLook.viewer(plain)).isFalse();
    assertThat(PackLook.plainViewer(plain)).isTrue();
    assertThat(PackScene.viewerNear(new Loc(world, 3D, 64D, 0D), 8D)).isTrue();
    assertThat(PackScene.viewerNear(new Loc(world, 300D, 64D, 0D), 8D)).isFalse();
  }

  @Test
  void aScenePartIsHiddenLitAndShownOnlyToThePackHolder() throws Exception {
    run("", () -> {
      PackScene scene = PackScene.open(owner, new Loc(world, 0D, 64D, 0D), 16D, 40, FxKind.AESTHETIC, null, 1D);
      assertThat(scene).isNotNull();
      scene.part(PackLook.RUNE_RING, Rgb.of(0x3366FF), Vec3.ZERO, new Vec3(2D, 1D, 2D), Quat.IDENTITY, 0D);
      scene.show();
    });

    ItemDisplayRef display = displays.get(0);
    verify(display).setVisibleByDefault(false);
    verify(display).setPersistent(false);
    verify(display).setBrightness(new Brightness(15, 15));
    verify(items.get(0)).setItemModel(Id.adapt("fx/rune_ring"));
    verify(items.get(0)).setFireworkStarColor(Rgb.of(0x3366FF));
    verify(core.getPlatform().viewers()).showEntity(holder, display);
    verify(core.getPlatform().viewers(), never()).showEntity(plain, display);
  }

  @Test
  void aMoveIsOneEasedUpdateAndTheEndStepsThroughTheWeakerModels() throws Exception {
    PackScene[] opened = new PackScene[1];
    run("", () -> {
      PackScene scene = PackScene.open(owner, new Loc(world, 0D, 64D, 0D), 16D, 40, FxKind.AESTHETIC, null, 1D);
      opened[0] = scene;
      int part = scene.part(PackLook.STAR, null, Vec3.ZERO, new Vec3(1D, 1D, 1D), Quat.IDENTITY, 0D);
      scene.show();
      scene.move(part, new Vec3(0D, 2D, 0D), new Vec3(3D, 3D, 3D), 12);
      scene.end(8, 1D);
      // The first task is the rig's lifetime limit, which would remove it before it fades.
      List<Runnable> tasks = List.copyOf(scheduled);
      for (Runnable task : tasks.subList(1, tasks.size())) {
        task.run();
      }
    });

    ItemDisplayRef display = displays.get(0);
    // The end replaces the move that still waited, starts on the second tick and arrives on the eighth.
    verify(display).setInterpolationDuration(6);
    ArgumentCaptor<Transform> poses = ArgumentCaptor.forClass(Transform.class);
    verify(display, atLeastOnce()).setTransform(poses.capture());
    assertThat(poses.getAllValues()).anyMatch((Transform pose) -> pose.scale().x() == 3D && pose.translation().y() == 2D);
    verify(display, times(1 + PackLook.FADES)).setItem(any(ItemRef.class));
    verify(items.get(1)).setItemModel(Id.adapt("fx/star_f1"));
    verify(items.get(2)).setItemModel(Id.adapt("fx/star_f2"));
    assertThat(opened[0].closed()).isTrue();
  }

  @Test
  void endingDuringLaunchCancelsGrowthAndClosesOnce() throws Exception {
    run("", () -> {
      PackScene scene = PackScene.open(owner, new Loc(world, 0D, 64D, 0D), 16D, 40, FxKind.AESTHETIC, null, 0.6D);
      scene.part(PackLook.SAND, null, Vec3.ZERO, new Vec3(4, 4, 4), Quat.IDENTITY, 0);
      scene.start(6, 10);
      scene.end(10, 0.15D);
      int before = scheduled.size();
      scene.end(10, 0.15D);
      // Skip the lifetime guard and run the pending launch before the fade callbacks.
      for (Runnable task : List.copyOf(scheduled).subList(1, before)) {
        task.run();
      }
      assertThat(scheduled).hasSize(before);
      assertThat(scene.closed()).isTrue();
      verify(displays.get(0), never()).setInterpolationDuration(6);
    });
  }

  @Test
  void aStationaryShellChecksForViewersWithoutResendingItsPose() throws Exception {
    run("", () -> {
      PackScene scene = PackScene.open(owner, new Loc(world, 0D, 64D, 0D), 16D, 40, FxKind.AESTHETIC, null, 0.6D);
      scene.part(PackLook.SAND, null, Vec3.ZERO, new Vec3(4, 4, 4), Quat.IDENTITY, 0);
      scene.start(6, 10);
      when(clock.tick()).thenReturn(2L);
      scheduled.get(1).run();
      loaded.add(plain.uuid());
      scheduled.get(2).run();
      verify(core.getPlatform().viewers()).showEntity(plain, displays.get(0));
      verify(displays.get(0), never()).setInterpolationDuration(10);
      scene.close();
    });
  }

  @Test
  void aFlourishGivesTheHolderOneModelAndThePlainPlayerTheBlocks() throws Exception {
    run("", () -> SigilRig.ring(owner, new Loc(world, 0D, 64D, 0D), FxKind.AESTHETIC, null, Id.minecraft("sand"), 10, 0.5D, 3D, 10));

    verify(world, times(1)).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, times(10)).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }

  @Test
  void withOnlyPackHoldersNearAFlourishSpawnsNoBlocks() throws Exception {
    loaded.add(plain.uuid());

    run("", () -> SigilRig.ring(owner, new Loc(world, 0D, 64D, 0D), FxKind.AESTHETIC, null, Id.minecraft("sand"), 10, 0.5D, 3D, 10));

    verify(world, times(1)).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }

  @Test
  void aBlockWithNoPackColourKeepsTheBlockRigForEveryone() throws Exception {
    run("", () -> SigilRig.ring(owner, new Loc(world, 0D, 64D, 0D), FxKind.AESTHETIC, null, Id.minecraft("oak_planks"), 10, 0.5D, 3D, 10));

    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, times(10)).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }

  @Test
  void outsideFullNoPackSceneOpens() throws Exception {
    run("[effects]\nmode = \"SIMPLE\"\n", () -> SigilRig.ring(owner, new Loc(world, 0D, 64D, 0D), FxKind.AESTHETIC, null,
        Id.minecraft("sand"), 10, 0.5D, 3D, 10));

    verify(world, never()).spawnItemDisplay(any(Loc.class), any(ItemRef.class), any());
    verify(world, never()).spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any());
  }
}
