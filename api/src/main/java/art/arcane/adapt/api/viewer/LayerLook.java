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
 * {@code block} names the vanilla block whose texture a {@link Kind#TINT} shell uses, the item an {@link Kind#ITEM}
 * look carries when the spec sends none, or the texture of an {@link Kind#INSET} or {@link Kind#SKIN}. A
 * {@code counted} look also draws
 * the layer's value as pips; every counted layer on one entity shares a single row over the head.
 */
@ApiStatus.Experimental
public record LayerLook(Kind kind, Anchor anchor, @Nullable Id block, int color, boolean counted) {
  public static final LayerLook NONE = new LayerLook(Kind.NONE, Anchor.BODY, null, 0xFFFFFFFF, false);
  /**
   * Broken armour plate: a flush destroy-stage crack card on the chest. The one look for every sunder and armour-crack
   * state, so a stripped plate reads the same whichever skill broke it; a spec tint recolours it.
   */
  public static final LayerLook ARMOR_CRACK = new LayerLook(Kind.INSET, Anchor.CHEST,
      Id.minecraft("block/destroy_stage_6"), 0xE6FFFFFF, false);

  private static final Map<Id, LayerLook> DECLARED = new ConcurrentHashMap<>();

  public enum Kind {
    /** Draws nothing. */
    NONE,
    /** The spec's item, or the declared one, at the anchor. */
    ITEM,
    /** A translucent shell of a block texture over the whole model. */
    TINT,
    /** Only the value as pips over the head. */
    PIPS,
    /** A shell of the block the spec's item names, as a body packed from it. */
    COAT,
    /**
     * A flat textured card flush on a body face, scaled with the body's width. Insets at one anchor stack outward in
     * the order they were shown.
     */
    INSET,
    /**
     * A player-skin layout texture over the player's own model, slightly grown, so only its painted parts show: the
     * texture's {@code _right} form on a right-handed body, its {@code _left} form on a left-handed one. For worn
     * pieces no anchor reaches, such as a forearm wrap.
     */
    SKIN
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

  /** An item look that carries {@code item} when the spec sends none. */
  public static LayerLook item(Anchor anchor, Id item) {
    return new LayerLook(Kind.ITEM, anchor, Objects.requireNonNull(item, "item"), 0xFFFFFFFF, false);
  }

  public static LayerLook tint(Id block, int argb) {
    return new LayerLook(Kind.TINT, Anchor.BODY, block, argb, false);
  }

  public static LayerLook pips(int rgb) {
    return new LayerLook(Kind.PIPS, Anchor.HEAD, null, 0xFF000000 | rgb, true);
  }

  public static LayerLook coat() {
    return new LayerLook(Kind.COAT, Anchor.BODY, null, 0xF0FFFFFF, false);
  }

  /**
   * A card of {@code texture} (a path under the namespace's {@code textures/}, such as {@code adapt:fx/golem_filigree})
   * flush on the {@link Anchor#CHEST}, {@link Anchor#BODY} or {@link Anchor#BACK} face.
   */
  public static LayerLook inset(Anchor anchor, Id texture, int argb) {
    if (anchor != Anchor.CHEST && anchor != Anchor.BODY && anchor != Anchor.BACK) {
      throw new IllegalArgumentException("an inset sits on the chest, body or back face, not " + anchor);
    }
    return new LayerLook(Kind.INSET, anchor, Objects.requireNonNull(texture, "texture"), argb, false);
  }

  /**
   * A skin-layout overlay: {@code texture} names the pair {@code <texture>_right} and {@code <texture>_left} (paths
   * under the namespace's {@code textures/}, such as {@code adapt:fx/crafting/hand_wrap}); the client picks one by
   * the drawn player's main arm.
   */
  public static LayerLook skin(Id texture) {
    return new LayerLook(Kind.SKIN, Anchor.BODY, Objects.requireNonNull(texture, "texture"), 0xFFFFFFFF, false);
  }

  /** The same look, also drawing the value as pips. */
  public LayerLook withCount() {
    return new LayerLook(kind, anchor, block, color, true);
  }
}
