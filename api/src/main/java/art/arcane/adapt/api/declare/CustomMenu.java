package art.arcane.adapt.api.declare;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * A registered menu type whose slots live on an item, such as a backpack: {@code rows} rows of nine slots. A slot
 * takes only what {@code accepts} allows, any item but another holder of this menu when null. Opened with
 * {@link art.arcane.adapt.api.viewer.MenuPort}.
 */
@ApiStatus.Experimental
public record CustomMenu(Id id, int rows, @Nullable Predicate<ItemRef> accepts) {
  public CustomMenu {
    Objects.requireNonNull(id, "id");
    if (rows < 1 || rows > 6) {
      throw new IllegalArgumentException("A menu has 1 to 6 rows: " + rows);
    }
  }
}
