package art.arcane.adapt.api.world;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Item components content cannot reach through {@link ItemRef}: blocks_attacks (an item that blocks like a shield,
 * 1.21.5+) and a crossbow's loaded projectiles. Where {@link #available()} is false blocksAttacks is false and the
 * crossbow reads are empty.
 */
@ApiStatus.Experimental
public interface ItemComponentPort {
  ItemComponentPort NONE = new ItemComponentPort() {
  };

  static ItemComponentPort current() {
    return Engine.port(ItemComponentPort.class, NONE);
  }

  default boolean available() {
    return false;
  }

  /**
   * Writes the blocks_attacks component on {@code item}, or with a null spec removes it and gives the item type's own
   * value back. A stamp on a non-shield must never be saved: the caller strips it on finish, slot change, drop, death,
   * quit and disable. False before 1.21.5 and where the platform has no component API (Spigot).
   */
  default boolean blocksAttacks(ItemRef item, @Nullable BlocksAttacksSpec spec) {
    return false;
  }

  /** Copies of the projectiles loaded in a crossbow; empty for an unloaded crossbow or another item. */
  default List<ItemRef> chargedProjectiles(ItemRef crossbow) {
    return List.of();
  }

  /** Loads a crossbow with copies of {@code projectiles} (empty unloads it). False for another item. */
  default boolean setChargedProjectiles(ItemRef crossbow, List<ItemRef> projectiles) {
    return false;
  }

  /**
   * The blocks_attacks numbers Adapt uses.
   *
   * @param blockDelaySeconds seconds after raising before blocking starts (vanilla shield 0.25)
   * @param disableCooldownScale scale of the cooldown an axe hit puts on it (vanilla 1, 0 never disabled)
   * @param damageFactor share of incoming damage blocked from the front, 0 to 1 (vanilla shield 1)
   * @param horizontalAngle blocking arc in degrees around the look direction (vanilla 90)
   */
  record BlocksAttacksSpec(float blockDelaySeconds, float disableCooldownScale, float damageFactor,
                           float horizontalAngle) {
    /** The vanilla shield. */
    public static final BlocksAttacksSpec SHIELD = new BlocksAttacksSpec(0.25F, 1.0F, 1.0F, 90.0F);

    public BlocksAttacksSpec {
      blockDelaySeconds = Math.max(0.0F, blockDelaySeconds);
      disableCooldownScale = Math.max(0.0F, disableCooldownScale);
      damageFactor = Math.max(0.0F, Math.min(1.0F, damageFactor));
      horizontalAngle = Math.max(0.0F, Math.min(180.0F, horizontalAngle));
    }
  }
}
