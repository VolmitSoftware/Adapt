package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.api.internal.MenuPrompts;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.node.NodeFilters;
import art.arcane.adapt.content.golem.node.NodeItemTags;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.content.golem.node.NodeRules;
import art.arcane.adapt.content.golem.node.NodeTagLookup;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuClick;
import art.arcane.adapt.platform.menu.MenuInput;

import java.util.Objects;
import java.util.Optional;

/**
 * Item tags for a node's filter: typed into the node menu's field on native clients, or asked through {@link MenuPrompts}
 * from the menu's add button everywhere else. The node menu opens again after every answer.
 */
public final class NodeTagPrompt {
  static final int MAX_TAG_LENGTH = 128;

  private final NodeTagLookup tags;
  private final NodeAreaSelector areas;

  public NodeTagPrompt(NodeAreaSelector areas) {
    this(NodeItemTags.shared(), areas);
  }

  NodeTagPrompt(NodeTagLookup tags, NodeAreaSelector areas) {
    this.tags = Objects.requireNonNull(tags);
    this.areas = Objects.requireNonNull(areas);
  }

  /** Asks for a tag; an unknown tag asks again, cancelling shows the node menu unchanged. */
  public void begin(PlayerRef player, NodeKey key) {
    String title = Text.renderFor(player.uuid(), () -> Text.key("adapt.golemancy.node_message.tag_prompt").resolve());
    MenuPrompts.current().text(player, title, "", MAX_TAG_LENGTH,
        (String typed) -> Text.renderFor(player.uuid(), () -> submit(player, key, typed.trim())),
        () -> NodeGui.open(player, key, this, areas));
  }

  /** Adds or removes a tag typed into the open node menu; an invalid tag leaves the menu open. */
  public MenuInput input(NodeKey key) {
    Objects.requireNonNull(key);
    return (MenuClick context, String text) -> {
      PlayerRef player = context.viewer();
      Text.renderFor(player.uuid(), () -> enter(player, key, text.trim()));
    };
  }

  private void submit(PlayerRef player, NodeKey key, String typed) {
    if (!player.isOnline()) {
      return;
    }
    Optional<String> tag = tag(player, typed);
    if (tag.isEmpty()) {
      begin(player, key);
      return;
    }
    apply(player, key, tag.get());
  }

  private void enter(PlayerRef player, NodeKey key, String message) {
    if (player.isOnline()) {
      tag(player, message).ifPresent(entry -> apply(player, key, entry));
    }
  }

  private Optional<String> tag(PlayerRef player, String message) {
    Optional<String> tag = NodeFilters.normalizeTag(message).filter(tags::exists);
    if (tag.isEmpty()) {
      GolemGuiSupport.message(player, TextFormat.RED + Text.key("adapt.golemancy.node_message.tag_invalid").with("tag", message).resolve());
    }
    return tag;
  }

  private void apply(PlayerRef player, NodeKey key, String entry) {
    int level = NodeGui.level(player);
    if (!NodeRules.allowsBlacklistAndTags(level)) {
      NodeGui.open(player, key, this, areas);
      return;
    }
    int slots = NodeGui.filterSlots(level);
    NodeGui.openAfter(player, key, this, areas, current -> {
      NodeFilters.FilterEdit change = NodeFilters.toggleTag(current, entry, slots);
      switch (change.outcome()) {
        case ADDED -> GolemGuiSupport.notify(player, Text.key("adapt.golemancy.node_message.filter_added").with("item", entry));
        case REMOVED -> GolemGuiSupport.notify(player, Text.key("adapt.golemancy.node_message.filter_removed").with("item", entry));
        case FULL -> GolemGuiSupport.warn(player, Text.key("adapt.golemancy.node_message.filter_full").withMarkup("count", String.valueOf(slots)));
        case REPLACED, UNCHANGED -> {
        }
      }
      return change.record();
    });
  }
}
