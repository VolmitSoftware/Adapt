package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

/**
 * HUD widget ids for {@link ScreenPort#hud} and the args each one reads. Every widget reads {@link #TICKS} (how long
 * it stays, 0 until cleared), {@link #COLOR} and {@link #KEY} (a second widget of the same id under another key).
 */
@ApiStatus.Experimental
public final class HudWidgets {
  /** An hourglass beside the hotbar. Reads {@link #VALUE} (sand left), {@link #REVERSE} (sand runs up). */
  public static final Id HOURGLASS = Id.adapt("hud/hourglass");
  /** A ring around one status effect icon. Reads {@link #EFFECT}, {@link #VALUE} (fill), {@link #PULSE}. */
  public static final Id EFFECT_RING = Id.adapt("hud/effect_ring");
  /** A row of pips above the hotbar. Reads {@link #COUNT}, {@link #MAX}. */
  public static final Id PIPS = Id.adapt("hud/pips");
  /** A short meter above the hotbar. Reads {@link #VALUE}, {@link #LABEL}. */
  public static final Id METER = Id.adapt("hud/meter");
  /** A charge bar under the crosshair. Reads {@link #VALUE}, {@link #FROM} and {@link #TICKS} to animate a fill. */
  public static final Id CHARGE_BAR = Id.adapt("hud/charge_bar");
  /** A closing arc around the crosshair, from full to empty over {@link #TICKS}. */
  public static final Id CLOSING_ARC = Id.adapt("hud/closing_arc");
  /** A second air bubble row. Reads {@link #VALUE} (bubbles left, 0 to 1). */
  public static final Id AIR_ROW = Id.adapt("hud/air_row");
  /** Animates the food bar: {@link #FROM} to {@link #VALUE} in shanks of 0 to 1, sand-coloured when {@link #COLOR}. */
  public static final Id FOOD_POUR = Id.adapt("hud/food_pour");
  /** A counter beside the crosshair. Reads {@link #COUNT}, {@link #FROZEN} (drawn greyed). */
  public static final Id COUNTER = Id.adapt("hud/counter");
  /**
   * A small item or effect icon above the hotbar. Reads {@link #ICON_ID} (item or effect id), {@link #PULSE},
   * {@link #FROZEN} (greyed), {@link #LABEL} (small text under it) and {@link #VALUE} with {@link #FROM} (a ring around
   * it that moves from {@code FROM} to {@code VALUE} over {@link #TICKS}).
   */
  public static final Id ICON = Id.adapt("hud/icon");

  /**
   * Re-skins the health hearts. Reads {@link #COLOR} and {@link #LABEL} (a style name such as {@code bark}); with
   * {@link #ABSORPTION} it skins only the absorption hearts and ends once they are spent.
   */
  public static final Id HEARTS = Id.adapt("hud/hearts");

  /**
   * A ring of {@link #COUNT} slots around the crosshair, slot {@code i} showing {@link #ICON_ID}{@code i} (else
   * {@link #ICON_ID}), the slot at {@link #VALUE} (index from 0) picked out in {@link #COLOR} with {@link #LABEL} under
   * the ring.
   */
  public static final Id RADIAL = Id.adapt("hud/radial");

  /**
   * The kit header over a vanilla window Adapt opened: the theme kit's plate above the screen with a small live view.
   * Reads {@link #KIT} (the theme kit), {@link #ICON_ID} (the window's item), {@link #VALUE} (distance in blocks to a
   * container opened from afar, 0 for none) and {@link #LABEL}; it goes when the screen closes.
   */
  public static final Id MENU_HEADER = Id.adapt("hud/menu_header");

  /**
   * How aware nearby creatures are of the sneaking viewer: an eye over the crosshair, shut at {@link #VALUE} 0 and wide
   * open at 1, and a soft wedge at the screen edge toward each of {@link #COUNT} sources. Source {@code i} reads
   * {@link #SOURCE}{@code i} (its entity), {@link #AT}{@code i} (its position) and {@link #AWARE}{@code i} (0 to 1).
   * The client eases every change, so a resend each scan never jumps.
   */
  public static final Id DETECTION = Id.adapt("hud/detection");

  public static final String TICKS = "ticks";
  public static final String SOURCE = "source";
  public static final String AT = "at";
  public static final String AWARE = "aware";
  public static final String COLOR = "color";
  public static final String KEY = "key";
  public static final String VALUE = "value";
  public static final String FROM = "from";
  public static final String COUNT = "count";
  public static final String MAX = "max";
  public static final String REVERSE = "reverse";
  public static final String FROZEN = "frozen";
  public static final String PULSE = "pulse";
  public static final String EFFECT = "effect";
  public static final String ICON_ID = "icon";
  public static final String LABEL = "label";
  public static final String KIT = "kit";
  public static final String ABSORPTION = "absorption";

  private HudWidgets() {
  }
}
