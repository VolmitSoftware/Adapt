package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A player opening a naturally generated loot container (chest, barrel, minecart chest) rolled its loot table.
 * Rolls started by plugins are not posted. Mutable: the loot list, where the platform supplies it.
 */
@ApiStatus.AvailableSince("1.0.0")
public class PlayerLootGenerateEvent extends AdaptEvent {
  private final PlayerRef player;
  private final Loc location;
  private final List<ItemRef> loot = new ArrayList<>();
  private Id lootTable;

  public PlayerLootGenerateEvent(PlayerRef player, Loc location) {
    this.player = Objects.requireNonNull(player, "player");
    this.location = Objects.requireNonNull(location, "location");
  }

  /** The player who opened the container. */
  public PlayerRef player() {
    return player;
  }

  /** Origin of the loot roll, at the container. */
  public Loc location() {
    return location;
  }

  /** Id of the rolled loot table, or null when the platform does not say. */
  public @Nullable Id lootTable() {
    return lootTable;
  }

  /**
   * The rolled items, editable: add, remove or replace entries and the container receives the list as it stands
   * after dispatch. Empty where the platform posts the roll without its items.
   */
  public List<ItemRef> loot() {
    return loot;
  }

  /** Set by the platform bridge before dispatch. Handlers do not call it. */
  @ApiStatus.Internal
  public void setLoot(@Nullable Id lootTable, List<ItemRef> loot) {
    this.lootTable = lootTable;
    this.loot.clear();
    this.loot.addAll(loot);
  }
}
