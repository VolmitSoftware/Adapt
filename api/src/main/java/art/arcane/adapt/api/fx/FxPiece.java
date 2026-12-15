package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.List;

/** Centred, one-block parts. The same cuts in sixteenths drive the mesh and the baked item. */
@ApiStatus.Experimental
public enum FxPiece {
  FRAGMENT(PackLook.FRAGMENT, cut(0, 0, 3, 11, 5, 13), cut(2, 5, 0, 16, 12, 16), cut(6, 12, 4, 13, 16, 14)),
  PLATE(PackLook.PLATE, cut(0, 2, 3, 16, 14, 13), cut(2, 0, 0, 14, 16, 3), cut(2, 0, 13, 14, 16, 16)),
  SHARD(PackLook.SHARD, cut(0, 0, 0, 16, 6, 16), cut(3, 6, 2, 15, 12, 13), cut(7, 12, 4, 13, 16, 10)),
  SEAM(PackLook.SEAM, cut(0, 0, 1, 9, 6, 14), cut(4, 6, 0, 16, 11, 16), cut(8, 11, 3, 14, 16, 13)),
  STRUT(PackLook.STRUT, cut(0, 0, 0, 16, 3, 16), cut(3, 3, 3, 13, 13, 13), cut(0, 13, 0, 16, 16, 16));

  private final PackLook look;
  private final List<Cut> cuts;

  FxPiece(PackLook look, Cut... cuts) {
    this.look = look;
    this.cuts = List.of(cuts);
  }

  public PackLook look() {
    return look;
  }

  public List<Cut> cuts() {
    return cuts;
  }

  public record Cut(Vec3 from, Vec3 to) {}

  private static Cut cut(int x, int y, int z, int right, int top, int back) {
    return new Cut(new Vec3(x, y, z), new Vec3(right, top, back));
  }
}
