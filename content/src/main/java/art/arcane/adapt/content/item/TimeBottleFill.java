package art.arcane.adapt.content.item;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;

/**
 * The Time in a Bottle fill stage drawn on the bottle where items carry model variants: empty, then four sand levels.
 * A pour raises the stage one level at a time so the sand visibly rises in the hotbar.
 */
public final class TimeBottleFill {
  static final int STAGES = 4;
  private static final long TICKS_PER_LEVEL = 3L;

  private TimeBottleFill() {
  }

  /** The stage for a fill of {@code fraction}: 0 when empty, else 1 to 4. */
  static int stage(double fraction) {
    if (!(fraction > 0D)) {
      return 0;
    }
    return (int) Math.max(1L, Math.min(STAGES, (long) Math.ceil(Math.min(1D, fraction) * STAGES)));
  }

  /** Draws stage {@code stage} on {@code bottle}; false where it cannot. */
  static boolean show(ItemRef bottle, int stage) {
    if (stage <= 0) {
      for (ItemVariants.Variant variant : ItemVariants.TIME_BOTTLE) {
        ItemVariants.clear(bottle, variant);
      }
      return true;
    }
    return ItemVariants.apply(bottle, ItemVariants.TIME_BOTTLE.get(Math.min(STAGES, stage) - 1));
  }

  /**
   * Draws the stage for a fill of {@code fraction} on {@code bottle} without writing it back; for callers that store
   * the bottle themselves right after changing its time. Does nothing where items carry no variants.
   */
  public static void mark(ItemRef bottle, double fraction) {
    if (ItemVariants.live() && ChronoTimeBottle.isBindableItem(bottle)) {
      show(bottle, stage(fraction));
    }
  }

  /**
   * Pours the bottle in {@code slot} of {@code player}'s inventory from {@code from} to {@code to} of its capacity,
   * one level every few ticks; the stored time itself is already written.
   */
  public static void pour(PlayerRef player, int slot, double from, double to) {
    if (!ItemVariants.live()) {
      return;
    }
    int start = stage(from);
    int end = stage(to);
    if (start == end) {
      level(player, slot, end);
      return;
    }
    int direction = end > start ? 1 : -1;
    long delay = 0L;
    for (int stage = start + direction; stage != end + direction; stage += direction) {
      int shown = stage;
      if (delay == 0L) {
        level(player, slot, shown);
      } else {
        AdaptApi.scheduler().runEntity(player, () -> level(player, slot, shown), delay);
      }
      delay += TICKS_PER_LEVEL;
    }
  }

  private static void level(PlayerRef player, int slot, int stage) {
    ItemRef bottle = player.inventory().item(slot);
    if (bottle == null || bottle.isEmpty() || !ChronoTimeBottle.isBindableItem(bottle)) {
      return;
    }
    if (show(bottle, stage)) {
      player.inventory().setItem(slot, bottle);
    }
  }
}
