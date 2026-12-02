package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * A static overlay on a mob or player: a mark, plate, overlay texture or carried item. A layer never moves limbs.
 * {@code value} is the layer's own number, such as a stack count or fill stage. {@code durationTicks} 0 means until
 * hidden. An empty {@code viewers} shows it to everyone tracking the entity; otherwise only those players see it.
 */
@ApiStatus.Experimental
public record LayerSpec(Id layer, int value, @Nullable Rgb tint, @Nullable ItemRef item, int durationTicks,
                        List<PlayerRef> viewers) {
  public LayerSpec {
    Objects.requireNonNull(layer, "layer");
    viewers = List.copyOf(viewers);
  }

  public static LayerSpec of(Id layer) {
    return new LayerSpec(layer, 0, null, null, 0, List.of());
  }

  public LayerSpec value(int newValue) {
    return new LayerSpec(layer, newValue, tint, item, durationTicks, viewers);
  }

  public LayerSpec tint(Rgb color) {
    return new LayerSpec(layer, value, color, item, durationTicks, viewers);
  }

  public LayerSpec item(ItemRef carried) {
    return new LayerSpec(layer, value, tint, carried, durationTicks, viewers);
  }

  public LayerSpec forTicks(int ticks) {
    return new LayerSpec(layer, value, tint, item, ticks, viewers);
  }

  public LayerSpec onlyFor(PlayerRef viewer) {
    return new LayerSpec(layer, value, tint, item, durationTicks, List.of(viewer));
  }

  public LayerSpec onlyFor(Collection<? extends PlayerRef> players) {
    return new LayerSpec(layer, value, tint, item, durationTicks, List.copyOf(players));
  }
}
