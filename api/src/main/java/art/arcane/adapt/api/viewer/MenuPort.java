package art.arcane.adapt.api.viewer;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;
import java.util.function.Consumer;

/**
 * Opens a declared {@link art.arcane.adapt.api.declare.CustomMenu} on the item in a player's hand; the slots are
 * stored on that item. Where {@link #available()} is false the call reports false and content keeps its chest menu.
 */
@ApiStatus.Experimental
public interface MenuPort {
  MenuPort NONE = new MenuPort() {
  };

  static MenuPort current() {
    return Engine.port(MenuPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /** Opens {@code menu} on the item in {@code hand}, titled {@code title} in Adapt markup. */
  default boolean openItem(PlayerRef player, Id menu, Hand hand, String title) {
    return false;
  }

  /**
   * Opens {@code menu} filled with {@code contents}; {@code onClose} receives the slots as the player left them. The
   * caller stores them wherever it keeps them.
   */
  default boolean open(PlayerRef player, Id menu, String title, List<ItemRef> contents,
                       Consumer<List<ItemRef>> onClose) {
    return false;
  }
}
