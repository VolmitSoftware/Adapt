package art.arcane.adapt.api.item;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * An item {@code /adapt give} hands out, built by the same factory the game uses each time it is given.
 *
 * @param id      the id it is given by; its first path segment is the category {@code /adapt give} groups it under
 * @param factory builds one stack
 */
@ApiStatus.Experimental
public record GiveItem(Id id, Supplier<ItemRef> factory) {
  public GiveItem {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(factory, "factory");
  }

  /** One fresh stack. */
  public ItemRef create() {
    return factory.get();
  }
}
