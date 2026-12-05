package art.arcane.adapt.content.golem;

import art.arcane.adapt.content.golem.node.NodeArea;
import art.arcane.adapt.content.golem.node.NodeCuboid;
import art.arcane.adapt.content.golem.node.NodeIndex;
import art.arcane.adapt.content.golem.node.NodeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Linked Nodes, a Binding group perk: the nodes of its kind past its work radius a golem may also work. */
final class GolemLinkedNodes {
  private GolemLinkedNodes() {
  }

  /**
   * The golem's linked nodes among {@code near}: the owner's nodes it can work whose anchor lies past
   * {@code workRadius} from home, nearest to home first, at most {@code max}.
   */
  static List<NodeIndex.Entry> pick(List<NodeIndex.Entry> near, UUID owner, int channels, List<GolemCoreType> cores,
                                    double homeX, double homeY, double homeZ, double workRadius, int max) {
    double radiusSquared = workRadius * workRadius;
    List<NodeIndex.Entry> found = new ArrayList<>();
    for (NodeIndex.Entry entry : near) {
      NodeRecord record = entry.record();
      if (record.owner().equals(owner) && GolemTaskMatch.channel(record.channel(), channels) && GolemTaskMatch.core(record.type(), cores)
          && entry.key().distanceSquared(homeX, homeY, homeZ) > radiusSquared) {
        found.add(entry);
      }
    }
    found.sort(Comparator.comparingDouble((NodeIndex.Entry entry) -> entry.key().distanceSquared(homeX, homeY, homeZ)));
    return found.size() > max ? List.copyOf(found.subList(0, Math.max(0, max))) : found;
  }

  /** {@code linked} ordered by distance from the golem, so it finishes the node it stands at before it moves on. */
  static List<NodeIndex.Entry> fromGolem(List<NodeIndex.Entry> linked, double x, double y, double z) {
    List<NodeIndex.Entry> ordered = new ArrayList<>(linked);
    ordered.sort(Comparator.comparingDouble((NodeIndex.Entry entry) -> entry.key().distanceSquared(x, y, z)));
    return ordered;
  }

  /** A radius around the node's work center that holds every block of its work area. */
  static double seekRadius(NodeRecord record) {
    NodeCuboid area = NodeArea.area(record);
    int reach = Math.max(Math.max(Math.max(-area.minX(), area.maxX()), Math.max(-area.minY(), area.maxY())), Math.max(-area.minZ(), area.maxZ()));
    return Math.sqrt(3D) * (reach + 1D);
  }

  /**
   * Whether a golem at distances {@code fromHome} and {@code fromLink} may keep working a linked node
   * {@code homeToLink} blocks from its home: within its leash of either end, or on the way between them.
   */
  static boolean onLeash(double fromHome, double fromLink, double homeToLink, double leash) {
    return fromHome <= leash || fromLink <= leash || fromHome + fromLink <= homeToLink + leash;
  }
}
