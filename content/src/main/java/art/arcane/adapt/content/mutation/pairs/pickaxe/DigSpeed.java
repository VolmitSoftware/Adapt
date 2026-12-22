package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.util.Map;
import java.util.UUID;

/**
 * A pair's timed break speed bonus. The attribute speeds every block, so the pair ends it as soon as the player starts
 * digging a block the bonus is not meant for.
 */
final class DigSpeed {
  private static final long MILLIS_PER_TICK = 50L;

  private final Adaptation<?> owner;
  private final String slot;
  private final Map<UUID, Long> expiresAt;

  DigSpeed(Adaptation<?> owner, String slot, Map<UUID, Long> expiresAt) {
    this.owner = owner;
    this.slot = slot;
    this.expiresAt = expiresAt;
  }

  void apply(PlayerRef player, double bonus, long durationTicks) {
    if (!player.hasAttribute(Attributes.BLOCK_BREAK_SPEED)) {
      return;
    }
    expiresAt.put(player.uuid(), System.currentTimeMillis() + (durationTicks * MILLIS_PER_TICK));
    AdaptAttributeService.get().applyTimed(player, owner.getId().toString(), slot, Attributes.BLOCK_BREAK_SPEED, bonus,
        AttributeOperation.ADD_MULTIPLIED_BASE, durationTicks);
  }

  /** True while a bonus applied earlier is still running for {@code player}. */
  boolean active(PlayerRef player) {
    Long until = expiresAt.get(player.uuid());
    return until != null && until > System.currentTimeMillis();
  }

  void end(PlayerRef player) {
    Long until = expiresAt.remove(player.uuid());
    if (until != null && until > System.currentTimeMillis()) {
      AdaptAttributeService.get().remove(player, owner.getId().toString(), slot, Attributes.BLOCK_BREAK_SPEED);
    }
  }
}
