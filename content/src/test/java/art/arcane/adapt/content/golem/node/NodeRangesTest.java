package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.internal.PackLookViewers;
import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Areas for vanilla clients, all private: footprint, corners and edges from block displays, pack cards on top for pack holders. */
class NodeRangesTest {
  private static final Vec3 OFFSET = new Vec3(-2D, -1D, -2D);
  private static final Vec3 SIZE = new Vec3(5D, 3D, 5D);
  private static final int PLAIN_FOCUSED = 4 + 8 + 16 + 4 + 4 + 1;
  private static final int PACK_CARDS = 20 + 4 + 8 + 4;
  private static final int PACK_BLOCKS = 4 + 4 + 1;

  private final Set<UUID> loaded = new HashSet<>();
  private final List<BlockDisplayRef> blocks = new ArrayList<>();
  private final List<ItemDisplayRef> items = new ArrayList<>();
  private final List<Id> blockIds = new ArrayList<>();
  private final Map<BlockStateRef, Id> states = new HashMap<>();
  private final List<Runnable> later = new ArrayList<>();
  private final AdaptScheduler scheduler = mock(AdaptScheduler.class);
  private MockedStatic<AdaptApi> api;
  private AdaptCore core;
  private WorldRef world;
  private PlayerRef viewer;

  @BeforeEach
  void install() {
    core = TestCores.install();
    ItemOps ops = mock(ItemOps.class);
    when(ops.create(any(Id.class), anyInt())).thenAnswer(call -> {
      ItemRef item = mock(ItemRef.class);
      when(item.copyWithAmount(anyInt())).thenReturn(item);
      return item;
    });
    when(ops.blockState(any(Id.class))).thenAnswer(call -> {
      BlockStateRef state = mock(BlockStateRef.class);
      states.put(state, call.getArgument(0));
      return state;
    });
    when(core.getPlatform().host().items()).thenReturn(ops);
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(UUID.randomUUID());
    when(world.spawnBlockDisplay(any(Loc.class), any(BlockStateRef.class), any())).thenAnswer(call -> {
      BlockDisplayRef display = mock(BlockDisplayRef.class);
      when(display.isValid()).thenReturn(true);
      when(display.data()).thenReturn(mock(DataHolder.class));
      call.<Consumer<BlockDisplayRef>>getArgument(2).accept(display);
      blocks.add(display);
      blockIds.add(states.get(call.<BlockStateRef>getArgument(1)));
      return display;
    });
    when(world.spawnItemDisplay(any(Loc.class), any(ItemRef.class), any())).thenAnswer(call -> {
      ItemDisplayRef display = mock(ItemDisplayRef.class);
      when(display.isValid()).thenReturn(true);
      when(display.data()).thenReturn(mock(DataHolder.class));
      call.<Consumer<ItemDisplayRef>>getArgument(2).accept(display);
      items.add(display);
      return display;
    });
    viewer = mock(PlayerRef.class);
    when(viewer.uuid()).thenReturn(UUID.randomUUID());
    when(viewer.world()).thenReturn(world);
    when(viewer.isOnline()).thenReturn(true);
    AdaptPorts.install(PackLookViewers.class, new PackLookViewers() {
      @Override
      public boolean loaded(PlayerRef shown) {
        return loaded.contains(shown.uuid());
      }
    });
    api = mockStatic(AdaptApi.class, CALLS_REAL_METHODS);
    api.when(AdaptApi::scheduler).thenReturn(scheduler);
    when(scheduler.owns(any(Loc.class))).thenReturn(true);
    when(scheduler.runAt(any(Loc.class), any(Runnable.class))).thenAnswer(call -> {
      call.<Runnable>getArgument(1).run();
      return true;
    });
    when(scheduler.runAt(any(Loc.class), any(Runnable.class), anyLong())).thenAnswer(call -> later.add(call.getArgument(1)));
    when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class))).thenAnswer(call -> {
      call.<Runnable>getArgument(1).run();
      return true;
    });
  }

  @AfterEach
  void clear() {
    api.close();
    AdaptPorts.uninstall(PackLookViewers.class);
    TestCores.clear();
  }

  private void show(NodeRanges ranges, Vec3 offset, boolean edited, boolean focused) {
    ranges.show(viewer, "a", new Loc(world, 10D, 64D, 10D), offset, SIZE, DyeColor.CYAN, edited, focused, 200);
  }

  @Test
  void aFocusedAreaWithoutThePackIsTracedInConcreteWithAGlassHighlightShownOnlyToItsViewer() {
    NodeRanges ranges = new NodeRanges("test");

    show(ranges, OFFSET, false, true);

    assertThat(items).isEmpty();
    assertThat(blocks).hasSize(PLAIN_FOCUSED);
    assertThat(blockIds.subList(0, PLAIN_FOCUSED - 1)).containsOnly(Id.minecraft("cyan_concrete"));
    assertThat(blockIds.getLast()).isEqualTo(Id.minecraft("cyan_stained_glass"));
    for (BlockDisplayRef display : blocks) {
      verify(display).setVisibleByDefault(false);
      verify(display).setPersistent(false);
      verify(display, never()).setGlowing(true);
      verify(core.getPlatform().viewers()).showEntity(viewer, display);
    }
  }

  @Test
  void anAreaOutOfFocusShowsOnlyItsPerimeterLineAndCorners() {
    NodeRanges ranges = new NodeRanges("test");
    show(ranges, OFFSET, false, false);
    assertThat(blocks).hasSize(4 + 8);
    assertThat(items).isEmpty();

    loaded.add(viewer.uuid());
    NodeRanges packed = new NodeRanges("pack");
    packed.show(viewer, "b", new Loc(world, 10D, 64D, 10D), OFFSET, SIZE, DyeColor.CYAN, false, false, 200);
    assertThat(items).hasSize(4 + 4);
    assertThat(blocks).hasSize(4 + 8);
  }

  @Test
  void aPackHolderGetsCurtainEdgeAndCornerCardsAndTheEditedAreaGetsAClimbingBand() {
    loaded.add(viewer.uuid());
    NodeRanges ranges = new NodeRanges("test");

    show(ranges, OFFSET, true, true);

    assertThat(items).hasSize(PACK_CARDS);
    assertThat(blocks).hasSize(PACK_BLOCKS + 4);
    for (ItemDisplayRef card : items) {
      verify(card).setItem(any(ItemRef.class));
      verify(core.getPlatform().viewers()).showEntity(viewer, card);
    }
    for (Runnable task : List.copyOf(later)) {
      task.run();
    }
    for (BlockDisplayRef band : blocks.subList(PACK_BLOCKS, PACK_BLOCKS + 4)) {
      verify(band).setInterpolationDuration(NodeRanges.SCAN_TICKS);
    }
    verify(blocks.get(PACK_BLOCKS - 1), times(4)).setInterpolationDuration(5 * NodeRanges.SWEEP_TICKS_PER_BLOCK);
  }

  @Test
  void leavingTheEditOrTheFocusRebuildsTheArea() {
    NodeRanges ranges = new NodeRanges("test");
    show(ranges, OFFSET, true, true);
    List<BlockDisplayRef> edited = List.copyOf(blocks);

    show(ranges, OFFSET, false, true);
    assertThat(blocks).hasSize(edited.size() + PLAIN_FOCUSED);
    for (BlockDisplayRef display : edited) {
      verify(display).remove();
    }

    show(ranges, OFFSET, false, false);
    assertThat(blocks).hasSize(edited.size() + PLAIN_FOCUSED + 12);
  }

  @Test
  void movingAnAreaReposesItsDisplaysInPlaceAndClearingRemovesThem() {
    NodeRanges ranges = new NodeRanges("test");
    show(ranges, OFFSET, false, true);
    show(ranges, OFFSET, false, true);
    assertThat(blocks).hasSize(PLAIN_FOCUSED);

    show(ranges, new Vec3(-1D, -1D, -2D), false, true);
    assertThat(blocks).hasSize(PLAIN_FOCUSED);
    DisplayRef bar = blocks.getFirst();
    verify(bar).setInterpolationDuration(NodeRanges.GLIDE_TICKS);
    verify(bar, atLeastOnce()).setTransform(any(Transform.class));

    ranges.clear(viewer.uuid(), "a");
    for (BlockDisplayRef display : blocks) {
      verify(display).remove();
    }
  }

  @Test
  void anAreaNotShownAgainWithinItsDurationIsRemoved() {
    NodeRanges ranges = new NodeRanges("test");
    show(ranges, OFFSET, false, true);

    for (Runnable task : List.copyOf(later)) {
      task.run();
    }

    for (BlockDisplayRef display : blocks) {
      verify(display).remove();
    }
  }

  @Test
  void theOutlineStandsOnTheMostCommonGroundAroundThePerimeter() {
    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(true);
    BlockRef solid = mock(BlockRef.class);
    when(solid.isSolid()).thenReturn(true);
    BlockRef air = mock(BlockRef.class);
    when(world.blockAt(anyInt(), anyInt(), anyInt())).thenAnswer(call -> {
      int x = call.getArgument(0);
      int y = call.getArgument(1);
      return y <= (x == 8 ? 64 : 63) ? solid : air;
    });
    Loc anchor = new Loc(world, 10D, 64D, 10D);

    assertThat(NodeRanges.floor(anchor, OFFSET, SIZE)).isEqualTo(0D);

    when(world.isChunkLoaded(anyInt(), anyInt())).thenReturn(false);
    assertThat(NodeRanges.floor(anchor, OFFSET, SIZE)).isEqualTo(-1D);
  }
}
