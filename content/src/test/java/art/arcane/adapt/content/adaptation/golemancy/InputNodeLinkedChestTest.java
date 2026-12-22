package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRunes;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemWorkSettings;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.content.golem.node.NodeService;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class InputNodeLinkedChestTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000c5a1");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000c5a2");

  @Test
  void linkedChestIsTheOwnersNearestInputNodeContainer() {
    WorldRef world = mock(WorldRef.class);
    when(world.uid()).thenReturn(WORLD);
    MobRef body = mock(MobRef.class);
    when(body.world()).thenReturn(world);
    GolemState state = mock(GolemState.class);
    when(state.home()).thenReturn(GolemAnchor.of(WORLD, 0, 64, 0));
    GolemHandle golem = mock(GolemHandle.class);
    when(golem.state()).thenReturn(state);
    when(golem.entity()).thenReturn(body);
    when(golem.owner()).thenReturn(OWNER);
    NodeIndex index = mock(NodeIndex.class);
    when(index.near(eq(WORLD), anyDouble(), anyDouble(), anyDouble(), anyDouble())).thenReturn(List.of(
        entry(6, NodeType.INPUT, OWNER), entry(2, NodeType.DEPOSIT, OWNER), entry(1, NodeType.INPUT, UUID.randomUUID()), entry(4, NodeType.INPUT, OWNER)));
    NodeService nodes = mock(NodeService.class);
    when(nodes.index()).thenReturn(index);
    BlockRef chest = mock(BlockRef.class);
    when(world.blockAt(4, 64, 0)).thenReturn(chest);
    try (MockedStatic<GolemancyRuntime> runtime = mockStatic(GolemancyRuntime.class);
         MockedStatic<GolemRunes> runes = mockStatic(GolemRunes.class)) {
      runtime.when(GolemancyRuntime::nodes).thenReturn(Optional.of(nodes));
      runtime.when(GolemancyRuntime::workSettings).thenReturn(GolemWorkSettings.defaults());
      runes.when(() -> GolemRunes.effects(golem)).thenReturn(mock(GolemRuneEffects.class));

      assertThat(InputNodeBehavior.linkedChest(golem)).isSameAs(chest);

      runtime.when(GolemancyRuntime::nodes).thenReturn(Optional.empty());
      assertThat(InputNodeBehavior.linkedChest(golem)).isNull();
    }
  }

  private static NodeIndex.Entry entry(int x, NodeType type, UUID owner) {
    return new NodeIndex.Entry(new NodeKey(WORLD, x, 64, 0, BlockFace.UP), NodeRecord.builder(owner, type, BlockFace.UP).build());
  }
}
