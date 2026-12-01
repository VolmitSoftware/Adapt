package art.arcane.adapt.client.view;

import java.util.Objects;

/**
 * A mutation tool the adaptation {@code adaptationId} hands out: its id, plain localized name, icon and the level of that
 * adaptation its recipe unlocks at. The recipe itself is drawn with the adaptation's other recipes.
 */
public record ToolView(String adaptationId, String toolId, String name, IconRef icon, int requiredLevel) {
  public ToolView {
    Objects.requireNonNull(adaptationId, "adaptationId");
    Objects.requireNonNull(toolId, "toolId");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(icon, "icon");
  }
}
