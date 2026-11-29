package art.arcane.adapt.client.protocol;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * How a client that negotiated {@link ClientProtocol#THEMED_PANEL} dresses a panel: {@code theme} names the skill whose
 * page theme it wears, empty for the plain book; {@code progress} maps a tile's slot to how full its bar is, 0 to 1,
 * in slot order.
 */
public record PanelDress(String theme, Map<Integer, Double> progress) {
  public static final PanelDress PLAIN = new PanelDress("", Map.of());

  public PanelDress {
    Objects.requireNonNull(theme, "theme");
    TreeMap<Integer, Double> copy = new TreeMap<>();
    for (Map.Entry<Integer, Double> entry : progress.entrySet()) {
      double fraction = entry.getValue() == null || entry.getValue().isNaN() ? 0.0 : entry.getValue();
      copy.put(entry.getKey(), Math.max(0.0, Math.min(1.0, fraction)));
    }
    progress = Collections.unmodifiableMap(copy);
  }

  /** The bar of the tile in {@code slot}, or null when it has none. */
  public Double progress(int slot) {
    return progress.get(slot);
  }
}
