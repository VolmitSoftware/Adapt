package art.arcane.adapt.content.golem;

import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.platform.value.BlockFace;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class GolemLinkedNodesTest {
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000d101");
  private static final UUID WORLD = UUID.fromString("00000000-0000-0000-0000-00000000d102");

  @Test
  void linksTheNearestNodesOfItsKindPastItsRadiusUpToTheCount() {
    NodeIndex.Entry inside = entry(10, OWNER, NodeType.HARVEST);
    NodeIndex.Entry nearest = entry(40, OWNER, NodeType.HARVEST);
    NodeIndex.Entry second = entry(50, OWNER, NodeType.HARVEST);
    NodeIndex.Entry third = entry(60, OWNER, NodeType.HARVEST);
    NodeIndex.Entry fourth = entry(70, OWNER, NodeType.HARVEST);
    NodeIndex.Entry otherKind = entry(45, OWNER, NodeType.LUMBER);
    NodeIndex.Entry otherOwner = entry(42, UUID.randomUUID(), NodeType.HARVEST);

    List<NodeIndex.Entry> linked = GolemLinkedNodes.pick(List.of(fourth, otherKind, third, inside, otherOwner, second, nearest), OWNER, 0,
        List.of(GolemCoreType.HARVESTER), 0D, 64D, 0D, 32D, 3);

    assertThat(linked).containsExactly(nearest, second, third);
  }

  @Test
  void theGolemFinishesTheNodeItStandsAtBeforeMovingOn() {
    NodeIndex.Entry a = entry(40, OWNER, NodeType.HARVEST);
    NodeIndex.Entry b = entry(60, OWNER, NodeType.HARVEST);

    assertThat(GolemLinkedNodes.fromGolem(List.of(a, b), 59D, 64D, 0D)).containsExactly(b, a);
  }

  @Test
  void theLeashHoldsNearEitherEndAndOnTheWayBetween() {
    assertThat(GolemLinkedNodes.onLeash(60D, 2D, 61D, 48D)).isTrue();
    assertThat(GolemLinkedNodes.onLeash(45D, 50D, 90D, 48D)).isTrue();
    assertThat(GolemLinkedNodes.onLeash(70D, 60D, 61D, 48D)).isFalse();
  }

  private static NodeIndex.Entry entry(int x, UUID owner, NodeType type) {
    return new NodeIndex.Entry(new NodeKey(WORLD, x, 64, 0, BlockFace.UP), NodeRecord.builder(owner, type, BlockFace.UP).build());
  }
}
