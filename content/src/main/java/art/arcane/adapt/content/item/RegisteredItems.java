package art.arcane.adapt.content.item;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * Type checks for items Adapt registers on modded servers. There a stack carries the registered id
 * ({@code adapt:<id>}) instead of the vanilla base item Bukkit stacks use, so a check against the base alone
 * misses it.
 */
public final class RegisteredItems {
  private RegisteredItems() {
  }

  /** Whether {@code stack} is of {@code item}'s vanilla base item or of the registered item itself. */
  public static boolean baseOrRegistered(@Nullable ItemRef stack, CustomItem.Definition<?> item) {
    if (stack == null || stack.isEmpty()) {
      return false;
    }
    Id type = stack.type();
    return item.baseItem().equals(type) || item.id().equals(type);
  }
}
