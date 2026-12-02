package art.arcane.adapt.api.viewer;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a layer draws on modded clients, declared once with the layer's id through {@link #declare(Id, LayerLook)}. A
 * layer without a declared look draws nothing. {@code color} is ARGB; a {@link LayerSpec#tint()} replaces its RGB.
 * {@code block} names the vanilla block whose texture a {@link Kind#TINT} shell or {@link Kind#CRACK} uses. A
 * {@code counted} look also draws the layer's value as pips over the head.
 */
@ApiStatus.Experimental
public record LayerLook(Kind kind, Anchor anchor, @Nullable Id block, int color, boolean counted) {
  public static final LayerLook NONE = new LayerLook(Kind.NONE, Anchor.BODY, null, 0xFFFFFFFF, false);

  private static final Map<Id, LayerLook> DECLARED = new ConcurrentHashMap<>();

  public enum Kind {
    /** Draws nothing. */
    NONE,
    /** The spec's item at the anchor. */
    ITEM,
    /** A translucent shell of a block texture over the whole model. */
    TINT,
    /** Only the value as pips over the head. */
    PIPS,
    /** The charged-creeper swirl over the whole model. */
    AURA,
    /** A small break-stage decal at the anchor; the value picks the stage. */
    CRACK,
    /** A shell of the block the spec's item names, as a body packed from it. */
    COAT
  }

  public enum Anchor {
    BODY, HAND, OFF_HAND, HEAD, MOUTH, BACK, CHEST, FEET, ABOVE
  }

  public LayerLook {
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(anchor, "anchor");
  }

  /** Records {@code look} as how {@code layer} draws and returns the id, for use in a constant's initializer. */
  public static Id declare(Id layer, LayerLook look) {
    DECLARED.put(Objects.requireNonNull(layer, "layer"), Objects.requireNonNull(look, "look"));
    return layer;
  }

  /** The declared look of {@code layer}, or {@link #NONE}. */
  public static LayerLook of(Id layer) {
    return layer == null ? NONE : DECLARED.getOrDefault(layer, NONE);
  }

  public static LayerLook item(Anchor anchor) {
    return new LayerLook(Kind.ITEM, anchor, null, 0xFFFFFFFF, false);
  }

  public static LayerLook tint(Id block, int argb) {
    return new LayerLook(Kind.TINT, Anchor.BODY, block, argb, false);
  }

  public static LayerLook pips(int rgb) {
    return new LayerLook(Kind.PIPS, Anchor.HEAD, null, 0xFF000000 | rgb, true);
  }

  public static LayerLook aura(int rgb) {
    return new LayerLook(Kind.AURA, Anchor.BODY, null, 0xFF000000 | rgb, false);
  }

  public static LayerLook crack(Anchor anchor) {
    return new LayerLook(Kind.CRACK, anchor, null, 0xFFFFFFFF, false);
  }

  public static LayerLook coat() {
    return new LayerLook(Kind.COAT, Anchor.BODY, null, 0xF0FFFFFF, false);
  }

  /** The same look, also drawing the value as pips. */
  public LayerLook withCount() {
    return new LayerLook(kind, anchor, block, color, true);
  }
}
