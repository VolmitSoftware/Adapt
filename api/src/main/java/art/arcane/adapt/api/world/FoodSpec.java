package art.arcane.adapt.api.world;

import art.arcane.adapt.platform.entity.PlayerRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** One food grant: hunger points, saturation modifier, eating time, edible when full, and what eating it does. */
@ApiStatus.Experimental
public record FoodSpec(int nutrition, float saturation, int eatTicks, boolean alwaysEdible,
                       @Nullable Consumer<PlayerRef> onEaten) {
}
