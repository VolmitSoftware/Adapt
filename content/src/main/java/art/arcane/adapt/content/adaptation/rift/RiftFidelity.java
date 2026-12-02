package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The modded Rift pieces the pair abilities share: item sprites flying through small tears, tether lines, outlines and
 * entity layers. Each call does nothing and returns false where the port behind it is missing, so callers keep their
 * own effect as the else branch.
 */
public final class RiftFidelity {
  public static final Rgb RIFT = new Rgb(170, 90, 255);
  public static final Rgb TEAR = new Rgb(220, 170, 255);
  public static final String MARKS = "adapt:rift";
  public static final FlyInSpec TEAR_FLIGHT = new FlyInSpec(1, 10, 0.5D, null);
  public static final Id SHELL_LAYER = LayerLook.declare(Id.adapt("rift/void_shell"), LayerLook.aura(0x9A5FE0));
  public static final Id FADE_LAYER = LayerLook.declare(Id.adapt("rift/void_fade"), LayerLook.aura(0xFFFFFF));
  public static final Id STONE_LAYER = LayerLook.declare(Id.adapt("rift/stone_skin"), LayerLook.tint(Id.minecraft("stone"), 0xCCB0B0B0));
  public static final Id SUNDER_LAYER = LayerLook.declare(Id.adapt("rift/sunder"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id BLEED_LAYER = LayerLook.declare(Id.adapt("rift/bleed"), LayerLook.crack(LayerLook.Anchor.CHEST));
  public static final Id SKIN_LAYER = Id.adapt("rift/ghost_skin");
  public static final Id SINK_LAYER = Id.adapt("rift/sink");

  private RiftFidelity() {
  }

  /** Whether registered content (items, blocks, styles) is live on this server. */
  public static boolean registered() {
    return Declarations.registered();
  }

  public static boolean flies() {
    return FlyInPort.current().available();
  }

  /** A point beside the player's main hand at chest height, where a hand tear opens. */
  public static Loc hand(PlayerRef player) {
    Loc eye = player.eyeLocation();
    Vec3 look = eye.direction().withY(0D);
    Vec3 forward = look.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
    Vec3 right = new Vec3(-forward.z(), 0D, forward.x());
    return eye.add(forward.multiply(0.45D)).add(right.multiply(0.35D)).add(0D, -0.45D, 0D);
  }

  /** {@code item} flies from {@code from} into a tear opening at {@code tearAt}, then is gone. */
  public static boolean intoTear(ContentComponent owner, ItemRef item, Loc from, Loc tearAt, @Nullable PlayerRef cause) {
    if (item == null || item.isEmpty() || !FlyInPort.current().fly(item, from, tearAt, TEAR_FLIGHT)) {
      return false;
    }
    tear(owner, tearAt, cause);
    return true;
  }

  /** {@code item} flies from {@code from} to the player, through a small tear opening where it starts. */
  public static boolean toPlayer(ContentComponent owner, PlayerRef player, ItemRef item, Loc from) {
    if (item == null || item.isEmpty() || !FlyInPort.current().fly(item, from, player, TEAR_FLIGHT)) {
      return false;
    }
    tear(owner, from, player);
    return true;
  }

  /** {@code item} slides out of an access tear beside the player's hand and into the player. */
  public static boolean outOfTear(ContentComponent owner, PlayerRef player, ItemRef item) {
    Loc at = hand(player);
    if (item == null || item.isEmpty() || !FlyInPort.current().fly(item, at, player, TEAR_FLIGHT)) {
      return false;
    }
    Fx.cue(owner, at, new FxCue(RiftCues.ACCESS_TEAR, RiftCues.facing(player.eyeLocation().direction())),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter unused) -> {
        });
    return true;
  }

  /** {@code item} flies from the player's hand into a tear at {@code to}, as a stack sent away. */
  public static boolean fromPlayer(ContentComponent owner, PlayerRef player, ItemRef item, Loc to) {
    Loc at = hand(player);
    if (item == null || item.isEmpty() || !FlyInPort.current().fly(item, at, to, TEAR_FLIGHT)) {
      return false;
    }
    tear(owner, to, player);
    return true;
  }

  /** A small tear at {@code at}, client only. */
  public static void tear(ContentComponent owner, Loc at, @Nullable PlayerRef cause) {
    Fx.cue(owner, at, FxCue.of(RiftCues.TEAR), FxPriority.TRANSITION, FxKind.AESTHETIC, cause,
        (FxEmitter unused) -> {
        });
  }

  /** A tether line from {@code start} to {@code end} drawn for {@code viewer}. */
  public static boolean tether(PlayerRef viewer, String key, Loc start, Loc end, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.line(MARKS, key, viewer, start, end, MarkStyle.outline(RIFT), ticks);
  }

  /** An outline on {@code entity} for {@code viewer}, through walls when asked. */
  public static boolean outline(PlayerRef viewer, String key, EntityRef entity, Rgb color, int ticks,
                                boolean throughWalls) {
    MarkPort marks = MarkPort.current();
    MarkStyle style = MarkStyle.outline(color);
    return marks.renders(viewer) && marks.entity(MARKS, key, viewer, entity,
        throughWalls ? style.seenThroughWalls() : style, ticks);
  }

  /** A block outline at {@code block} for {@code viewer}. */
  public static boolean outlineBlock(PlayerRef viewer, String key, Loc block, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return marks.renders(viewer) && marks.box(MARKS, key, viewer, Loc.of(block.world(), block.blockPos()), new Vec3(1D, 1D, 1D),
        MarkStyle.outline(color).seenThroughWalls(), ticks);
  }

  public static void clearMark(PlayerRef viewer, String key) {
    MarkPort.current().clearViewerKey(MARKS, key, viewer.uuid());
  }

  /** A static layer on {@code entity} for everyone near it. */
  public static boolean layer(EntityRef entity, Id layer, int value, @Nullable Rgb tint, int ticks) {
    LayerPort layers = LayerPort.current();
    if (!layers.available()) {
      return false;
    }
    LayerSpec spec = LayerSpec.of(layer).value(value).forTicks(ticks);
    return layers.show(entity, tint == null ? spec : spec.tint(tint));
  }

  public static void hideLayer(EntityRef entity, Id layer) {
    LayerPort.current().hide(entity, layer);
  }
}
