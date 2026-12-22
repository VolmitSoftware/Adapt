package art.arcane.adapt.platform.event.player;

import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A player's raised shield is about to be disabled, by an axe or another disabling hit. Cancelling keeps it raised.
 * Mutable: ticks, cancelled. On Spigot it is posted after the cooldown is set and a cancel clears the cooldown the
 * next tick, so the shield drops once.
 */
@ApiStatus.AvailableSince("1.0.0")
public final class ShieldDisableEvent extends PlayerEvent {
  private final ItemRef shield;
  private final LivingRef attacker;
  private int ticks;

  public ShieldDisableEvent(PlayerRef player, ItemRef shield, @Nullable LivingRef attacker, int ticks) {
    super(player);
    this.shield = Objects.requireNonNull(shield, "shield");
    this.attacker = attacker;
    this.ticks = ticks;
  }

  /** The disabled shield. */
  public ItemRef shield() {
    return shield;
  }

  /** The entity whose hit disables it, or null. */
  public @Nullable LivingRef attacker() {
    return attacker;
  }

  /** Cooldown in ticks before the shield can be raised again. */
  public int ticks() {
    return ticks;
  }

  /** Changes the cooldown; negative values become 0. */
  public void setTicks(int ticks) {
    this.ticks = Math.max(0, ticks);
  }
}
