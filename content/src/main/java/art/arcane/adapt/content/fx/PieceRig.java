package art.arcane.adapt.content.fx;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxPiece;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

/** One moving part sharing the audience and lifetime of its enclosing display rigs. */
public final class PieceRig {
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Brightness LIGHT = new Brightness(12, 15);

  private final DisplayRig plain;
  private final @Nullable DisplayRig pack;
  private final @Nullable DisplayRef block;
  private final @Nullable DisplayRef item;

  public PieceRig(DisplayRig plain, @Nullable PackScene scene, FxPiece shape, int tint, Id material, Transform pose) {
    this.plain = plain;
    this.pack = scene == null ? null : scene.rig();
    block = plain.block(material, pinned(pose), LIGHT);
    ItemRef model = pack == null ? null : shape.look().item(Rgb.of(tint), 0);
    item = model == null ? null : pack.item(model, pose, Billboard.FIXED, LIGHT);
  }

  public void move(Transform pose, int ticks) {
    if (block != null) {
      plain.pose(block, pinned(pose), ticks);
    }
    if (item != null && pack != null) {
      pack.pose(item, pose, ticks);
    }
  }

  private static Transform pinned(Transform pose) {
    return DisplayRig.pinned(pose.translation(), pose.leftRotation(), pose.scale(), CENTRE);
  }
}
