package art.arcane.adapt.platform.menu;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * How clients that can draw it dress a vanilla window Adapt opens (a station, an ender chest, a block's own container):
 * {@code id} names the layout, {@code kit} the theme kit (the owning skill's id, as {@link MenuSkin#builder}), and
 * {@code icon} the item shown in the window's header. A chest, dispenser or hopper window gets the kit's storage skin
 * on its own grid; any other window keeps its vanilla art under the kit's header. The look only paints: slots, items and
 * clicks stay the window's own.
 */
@ApiStatus.AvailableSince("1.0.0")
public record WindowLook(String id, String kit, Id icon) {
  public WindowLook {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(kit, "kit");
    Objects.requireNonNull(icon, "icon");
    if (id.isEmpty() || id.length() > MenuSkin.MAX_ID || kit.isEmpty() || kit.length() > MenuSkin.MAX_ID) {
      throw new IllegalArgumentException("id and kit must be 1.." + MenuSkin.MAX_ID + " characters: " + id + ", " + kit);
    }
  }
}
