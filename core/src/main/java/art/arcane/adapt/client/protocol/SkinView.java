package art.arcane.adapt.client.protocol;

import art.arcane.adapt.platform.menu.MenuSkin;

import java.util.List;
import java.util.Objects;

/**
 * A skinned chest or dispenser as the client mod draws it over the real container: {@code skinId} names this open
 * window on the server, {@code rows} is the window's row count (3 for a dispenser, whose skin uses its 3 by 3 grid), {@code fields} carries each text entry's current text.
 */
public record SkinView(int skinId, int rows, MenuSkin skin, List<SkinField> fields) {
  public SkinView {
    Objects.requireNonNull(skin, "skin");
    fields = List.copyOf(fields);
    if (rows < 1 || rows > FrameLimits.MAX_PANEL_ROWS) {
      throw new IllegalArgumentException("rows must be 1.." + FrameLimits.MAX_PANEL_ROWS + ": " + rows);
    }
  }

  /** One text entry: the skin's field and the text it starts with. */
  public record SkinField(MenuSkin.Field field, String value) {
    public SkinField {
      Objects.requireNonNull(field, "field");
      Objects.requireNonNull(value, "value");
    }
  }
}
