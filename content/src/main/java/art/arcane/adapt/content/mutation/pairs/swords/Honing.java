package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.adaptation.sword.SwordsWhetstoneRitual;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

/**
 * What the Whetstone Ritual abilities share: the ritual's grindstone click, telling a ritual that just ran, and
 * sharpening a sword the way the ritual does.
 */
final class Honing {
  static final Id GRINDSTONE = Id.minecraft("grindstone");
  private static final long FRESH_SLACK_MILLIS = 250L;

  private Honing() {
  }

  static @Nullable SwordsWhetstoneRitual ritual() {
    SwordsWhetstoneRitual ritual = PairAbility.owned(SwordsWhetstoneRitual.ID, SwordsWhetstoneRitual.class);
    return ritual == null || !ritual.isEnabled() ? null : ritual;
  }

  /** The player's Whetstone Ritual level; 0 without it. */
  static int ritualLevel(PlayerRef player) {
    return SwordsKit.level(player, ritual());
  }

  /** Whether {@code e} is the ritual's click: a sneaking main-hand right click on a grindstone. */
  static boolean grindstoneClick(PlayerInteractEvent e) {
    return e.hand() == Hand.MAIN_HAND && e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.clickedBlock() != null
        && GRINDSTONE.equals(e.clickedBlock().type()) && e.player().isSneaking();
  }

  /** {@link #grindstoneClick} before the ritual handled it: the game still lets them use the grindstone. */
  static boolean freshGrindstoneClick(PlayerInteractEvent e) {
    return grindstoneClick(e) && e.useBlock() != UseResult.DENY;
  }

  /** Whether the ritual's shared timer lets the player sharpen again, {@code cooldownMillis} after the last one. */
  static boolean ready(SwordsWhetstoneRitual ritual, PlayerRef player, long cooldownMillis) {
    return ritual.ritualCooldown.isReady(player.uuid(), cooldownMillis);
  }

  /**
   * Whether a sharpening started for the player during this click: their sharpness runs out no sooner than the
   * ritual's own time at their level from now.
   */
  static boolean justSharpened(SwordsWhetstoneRitual ritual, PlayerRef player) {
    int level = ritualLevel(player);
    Long until = ritual.sharpUntil.get(player.uuid());
    long now = System.currentTimeMillis();
    return level > 0 && until != null && until - now >= (ritual.getBuffDurationTicks(level) * 50L) - FRESH_SLACK_MILLIS;
  }

  /**
   * Sharpens the player as the ritual does, with {@code steps} sharpness steps (the ritual's first step is 1) for
   * {@code durationTicks}, replacing the sharpness running now; a {@code cooldownMillis} above 0 also starts the
   * ritual's shared timer.
   */
  static void sharpen(SwordsWhetstoneRitual ritual, PlayerRef player, int steps, int durationTicks, long cooldownMillis) {
    long now = System.currentTimeMillis();
    int ticks = Math.max(1, durationTicks);
    ritual.sharpUntil.put(player.uuid(), now + (ticks * 50L));
    AdaptAttributeService.get().applyTimed(player, ritual.getId().toString(), SwordsWhetstoneRitual.SHARP_SLOT,
        Attributes.ATTACK_DAMAGE, SwordsWhetstoneRitual.sharpnessDamage(Math.max(0, steps - 1)),
        AttributeOperation.ADD_VALUE, ticks);
    HudStatus.duration(player.uuid(), ritual, now, ticks * 50L);
    if (cooldownMillis > 0L) {
      ritual.ritualCooldown.mark(player.uuid(), cooldownMillis);
    }
    ritual.ritualFx(player, ritualLevel(player));
    SwordsWhetstoneRitual.glint(player, ticks, 0);
  }

  /** The ritual's sharpness steps at the player's level, the first step being 1. */
  static int steps(SwordsWhetstoneRitual ritual, PlayerRef player) {
    return ritual.getBuffStrength(ritualLevel(player)) + 1;
  }
}
