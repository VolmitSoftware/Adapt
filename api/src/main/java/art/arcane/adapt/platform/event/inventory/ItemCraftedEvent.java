package art.arcane.adapt.platform.event.inventory;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;
import java.util.function.BooleanSupplier;

/** One craft completed and the result reached the player. Posted once per crafted batch. Not cancellable. */
@ApiStatus.AvailableSince("1.0.0")
public class ItemCraftedEvent extends AdaptEvent {
  private final PlayerRef player;
  private final ItemRef crafted;
  private final Id recipeKey;
  private BooleanSupplier confirmation;

  public ItemCraftedEvent(PlayerRef player, ItemRef crafted, Id recipeKey) {
    this.player = Objects.requireNonNull(player, "player");
    this.crafted = Objects.requireNonNull(crafted, "crafted");
    this.recipeKey = recipeKey;
  }

  /** Whether the craft completed. On platforms that infer a craft from its click, query this on the following tick. */
  public boolean confirmed() {
    return !dispatchCancelled() && (confirmation == null || confirmation.getAsBoolean());
  }

  /** Set by a bridge that must verify the grid was consumed after the native event. */
  @ApiStatus.Internal
  public void setConfirmation(BooleanSupplier confirmation) {
    this.confirmation = confirmation;
  }

  /** The player who received the result. */
  public PlayerRef player() {
    return player;
  }

  /** The crafted stack. */
  public ItemRef crafted() {
    return crafted;
  }

  /** Id of the recipe, or null when the platform does not report one. Paper never does. */
  public Id recipeKey() {
    return recipeKey;
  }
}
