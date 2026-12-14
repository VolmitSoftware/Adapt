package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class NodeOutlineTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

  @TempDir
  Path data;

  private TestAdapt adapt;
  private final Areas areas = new Areas();
  private WorldRef world;
  private PlayerRef viewer;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of());
    AdaptPorts.install(MarkPort.class, areas);
    world = mock(WorldRef.class);
    when(world.uid()).thenReturn(WORLD);
    viewer = mock(PlayerRef.class);
    when(viewer.uuid()).thenReturn(OWNER);
    when(viewer.world()).thenReturn(world);
    when(viewer.location()).thenReturn(new Loc(world, 0.5D, 65D, 0.5D));
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    adapt.close();
  }

  @Test
  void ownedAreasNearbyAreDrawnAtTheirTrueExtentsRefreshedBeforeTheyEndAndClearedWhenGone() {
    NodeKey key = new NodeKey(WORLD, 0, 64, 0, BlockFace.UP);
    NodeKey stranger = new NodeKey(WORLD, 1, 64, 0, BlockFace.UP);
    NodeIndex index = index(Map.of(key, NodeRecord.builder(OWNER, NodeType.HARVEST, BlockFace.UP).channel(DyeColor.CYAN).build(),
        stranger, NodeRecord.builder(UUID.randomUUID(), NodeType.HARVEST, BlockFace.UP).build()));
    AtomicLong clock = new AtomicLong(1_000L);
    NodeOutline outline = new NodeOutline(new NodeRanges(NodeOutline.CHANNEL), clock::get);

    outline.update(viewer, index, 10);
    outline.update(viewer, index, 10);

    assertThat(areas.shown).hasSize(1);
    Shown first = areas.shown.getFirst();
    assertThat(first.minimum()).isEqualTo(new Loc(world, -2D, 63D, -2D));
    assertThat(first.size()).isEqualTo(new Vec3(5D, 5D, 5D));
    assertThat(first.style().color()).isEqualTo(DyeColor.CYAN.color());
    assertThat(first.style().alpha()).isLessThan(1.0F);
    assertThat(first.ticks()).isEqualTo(NodeOutline.DURATION_TICKS);

    clock.addAndGet(9_000L);
    outline.update(viewer, index, 10);
    assertThat(areas.shown).hasSize(2);
    assertThat(areas.cleared).isEmpty();

    index.remove(key);
    outline.update(viewer, index, 10);
    assertThat(areas.cleared).containsExactly(areas.shown.getFirst().key());

    outline.forget(OWNER);
    assertThat(areas.viewersCleared).containsExactly(OWNER);
  }

  @Test
  void theAreaBeingEditedIsDrawnAsEditedAtItsStoredSizeAndAnAreaWithNoChannelIsInGolemancysColour() {
    NodeKey key = new NodeKey(WORLD, 0, 64, 0, BlockFace.UP);
    NodeIndex index = index(Map.of(key, NodeRecord.builder(OWNER, NodeType.HARVEST, BlockFace.UP).build()));
    NodeOutline outline = new NodeOutline(new NodeRanges(NodeOutline.CHANNEL), () -> 1_000L);

    outline.update(viewer, index, 10);
    outline.select(OWNER, key);
    outline.update(viewer, index, 10);
    outline.forget(OWNER);

    assertThat(areas.shown).hasSize(2);
    assertThat(areas.shown.get(0).style().color()).isEqualTo(Rgb.of(0x00AAAA));
    assertThat(areas.shown.get(0).style().alpha()).isLessThan(1.0F);
    assertThat(areas.shown.get(1).style().alpha()).isEqualTo(1.0F);
    assertThat(areas.viewersCleared).containsExactly(OWNER);
  }

  @Test
  void aClientThatDrawsAreasGetsMoreOfThemThanOneShownDisplays() {
    Map<NodeKey, NodeRecord> nodes = new HashMap<>();
    for (int x = 0; x < NodeOutline.MAX_DRAWN + 4; x++) {
      nodes.put(new NodeKey(WORLD, x, 64, 0, BlockFace.UP), NodeRecord.builder(OWNER, NodeType.HARVEST, BlockFace.UP).build());
    }
    new NodeOutline(new NodeRanges(NodeOutline.CHANNEL), () -> 1_000L).update(viewer, index(nodes), 10);

    assertThat(areas.shown).hasSize(NodeOutline.MAX_DRAWN);
    assertThat(areas.shown.stream().map(Shown::key).distinct().count()).isEqualTo(NodeOutline.MAX_DRAWN);
    assertThat(NodeOutline.MAX_DISPLAYED).isLessThan(NodeOutline.MAX_DRAWN);
  }

  @Test
  void theEditedAreaIsInFocusThenTheSmallestAroundTheViewerThenTheNearest() {
    NodeKey near = new NodeKey(WORLD, 0, 64, 0, BlockFace.UP);
    NodeKey around = new NodeKey(WORLD, 3, 64, 0, BlockFace.UP);
    NodeKey wide = new NodeKey(WORLD, 4, 64, 0, BlockFace.UP);
    NodeRecord small = NodeRecord.builder(OWNER, NodeType.HARVEST, BlockFace.UP).area(new NodeCuboid(-1, 0, -1, 1, 2, 1)).build();
    NodeRecord large = NodeRecord.builder(OWNER, NodeType.HARVEST, BlockFace.UP).area(new NodeCuboid(-4, 0, -4, 4, 4, 4)).build();
    List<NodeIndex.Entry> drawn = List.of(new NodeIndex.Entry(near, small), new NodeIndex.Entry(around, small),
        new NodeIndex.Entry(wide, large));
    Loc standing = new Loc(world, 3.5D, 65.5D, 0.5D);

    assertThat(NodeOutline.focus(drawn, null, standing)).isEqualTo(around);
    assertThat(NodeOutline.focus(drawn, wide, standing)).isEqualTo(wide);
    assertThat(NodeOutline.focus(drawn, null, new Loc(world, 40D, 65D, 40D))).isEqualTo(near);
    assertThat(NodeOutline.focus(List.of(), null, standing)).isNull();
  }

  private static NodeIndex index(Map<NodeKey, NodeRecord> nodes) {
    NodeIndex index = new NodeIndex();
    Map<Long, Map<NodeKey, NodeRecord>> chunks = new HashMap<>();
    for (Map.Entry<NodeKey, NodeRecord> node : nodes.entrySet()) {
      chunks.computeIfAbsent(node.getKey().chunkKey(), (Long ignored) -> new HashMap<>()).put(node.getKey(), node.getValue());
    }
    for (Map.Entry<Long, Map<NodeKey, NodeRecord>> chunk : chunks.entrySet()) {
      index.completeLoad(WORLD, chunk.getKey(), index.beginLoad(WORLD, chunk.getKey()), chunk.getValue());
    }
    return index;
  }

  private record Shown(String key, Loc minimum, Vec3 size, MarkStyle style, int ticks) {
  }

  private static final class Areas implements MarkPort {
    private final List<Shown> shown = new ArrayList<>();
    private final List<String> cleared = new ArrayList<>();
    private final List<UUID> viewersCleared = new ArrayList<>();

    @Override
    public boolean renders(PlayerRef viewer) {
      return true;
    }

    @Override
    public boolean area(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style, int ticks) {
      shown.add(new Shown(key, minimum, size, style, ticks));
      return true;
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
      cleared.add(key);
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
      viewersCleared.add(viewerId);
    }
  }
}
