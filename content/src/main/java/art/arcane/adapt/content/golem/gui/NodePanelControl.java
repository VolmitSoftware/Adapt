package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.content.golem.node.NodeRecord;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** One control in a node's panel. {@code look} is the item look its icon draws with, or null to show the plain item. */
public record NodePanelControl(String id, ItemRef icon, String name, List<String> lore,
                               UnaryOperator<NodeRecord> leftClick, UnaryOperator<NodeRecord> rightClick, Consumer<PlayerRef> open,
                               String look) {
  public NodePanelControl(String id, ItemRef icon, String name, List<String> lore,
                          UnaryOperator<NodeRecord> leftClick, UnaryOperator<NodeRecord> rightClick, Consumer<PlayerRef> open) {
    this(id, icon, name, lore, leftClick, rightClick, open, null);
  }

  /** This control with its icon drawn as look {@code key}. */
  public NodePanelControl withLook(String key) {
    return new NodePanelControl(id, icon, name, lore, leftClick, rightClick, open, key);
  }

  public NodePanelControl {
    Objects.requireNonNull(id);
    Objects.requireNonNull(icon);
    Objects.requireNonNull(name);
    lore = List.copyOf(lore);
    if (leftClick != null && open != null) {
      throw new IllegalArgumentException("Node panel control " + id + " cannot both edit the node and open a menu on left-click");
    }
  }
}
