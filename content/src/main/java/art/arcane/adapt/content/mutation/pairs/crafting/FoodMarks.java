package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Marks that food and drops carry from where they came from into what is cooked or crafted from them. */
final class FoodMarks {
  private FoodMarks() {
  }

  /** The first value of {@code key} among the grid's ingredients, or null. */
  static <T> @Nullable T carried(List<ItemRef> ingredients, DataKey<T> key) {
    for (ItemRef cell : ingredients) {
      T value = cell == null || cell.isEmpty() ? null : cell.data().get(key);
      if (value != null) {
        return value;
      }
    }
    return null;
  }

  /** A copy of {@code item} carrying {@code value} under {@code key}; {@code item} itself when it already does. */
  static <T> ItemRef marked(ItemRef item, DataKey<T> key, T value) {
    if (Objects.equals(item.data().get(key), value)) {
      return item;
    }
    ItemRef marked = item.copy();
    marked.data().set(key, value);
    return marked;
  }

  /** Whether {@code item} is food: edible to the server or one of {@code dishes}, ids without the minecraft prefix. */
  static boolean food(@Nullable ItemRef item, List<String> dishes) {
    return item != null && !item.isEmpty()
        && (AdaptApi.platform().host().items().isEdible(item.type()) || dishes.contains(item.type().path()));
  }

  /** Every effect a potion carries: its custom effects and those of its base potion. */
  static List<EffectInstance> effects(@Nullable ItemRef potion) {
    PotionContents contents = potion == null ? null : potion.potionContents().orElse(null);
    if (contents == null) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>(contents.customEffects());
    Id base = contents.potion();
    if (base != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(base));
    }
    return effects;
  }

  /** An effect written as id, amplifier and ticks, to carry on an item. */
  static String write(EffectInstance effect) {
    return effect.type() + ";" + effect.amplifier() + ";" + effect.durationTicks();
  }

  /** The effect {@link #write} wrote, or null when it does not read. */
  static @Nullable EffectInstance read(@Nullable String written) {
    String[] parts = written == null ? new String[0] : written.split(";");
    if (parts.length != 3) {
      return null;
    }
    try {
      return EffectInstance.of(Id.parse(parts[0]), Integer.parseInt(parts[2]), Integer.parseInt(parts[1])).withParticles(true);
    } catch (IllegalArgumentException malformed) {
      return null;
    }
  }
}
