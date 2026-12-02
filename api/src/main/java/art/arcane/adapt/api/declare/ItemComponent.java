package art.arcane.adapt.api.declare;

import art.arcane.adapt.api.internal.DeclaredContent;
import art.arcane.adapt.platform.data.DataCodec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Typed data on any item stack: a registered data component where the game has them, a tag under the same id where it
 * does not, and the item's data container on a platform without registered content.
 */
@ApiStatus.Experimental
public final class ItemComponent {
  private ItemComponent() {
  }

  public static <D> Definition<D> of(Id id, DataCodec<D> codec) {
    return new Definition<>(id, codec, null);
  }

  /** A component whose data adds lines under the item's name where the game draws tooltips. */
  public static <D> Definition<D> of(Id id, DataCodec<D> codec, Tooltip<D> tooltip) {
    return new Definition<>(id, codec, Objects.requireNonNull(tooltip, "tooltip"));
  }

  /** Tooltip lines for one component value, in Adapt markup. */
  @FunctionalInterface
  public interface Tooltip<D> {
    List<String> lines(D data);
  }

  public static final class Definition<D> {
    private final Id id;
    private final DataCodec<D> codec;
    private final Tooltip<D> tooltip;

    private Definition(Id id, DataCodec<D> codec, @Nullable Tooltip<D> tooltip) {
      this.id = Objects.requireNonNull(id, "id");
      this.codec = Objects.requireNonNull(codec, "codec");
      this.tooltip = tooltip;
    }

    public Id id() {
      return id;
    }

    public DataCodec<D> codec() {
      return codec;
    }

    /** The lines this component adds to {@code item}'s tooltip; empty without a tooltip or without data. */
    public List<String> tooltip(@Nullable ItemRef item) {
      if (tooltip == null) {
        return List.of();
      }
      return read(item).map(tooltip::lines).map(List::copyOf).orElse(List.of());
    }

    public boolean hasTooltip() {
      return tooltip != null;
    }

    public Optional<D> read(@Nullable ItemRef item) {
      return item == null ? Optional.empty() : DeclaredContent.current().readComponent(this, item);
    }

    public boolean write(ItemRef item, D data) {
      return DeclaredContent.current().writeComponent(this, item, data);
    }

    public boolean remove(ItemRef item) {
      return DeclaredContent.current().removeComponent(this, item);
    }

    @Override
    public String toString() {
      return "ItemComponent[" + id + "]";
    }
  }
}
