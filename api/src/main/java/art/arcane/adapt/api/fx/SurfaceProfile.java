package art.arcane.adapt.api.fx;

import org.jetbrains.annotations.ApiStatus;

/** Deterministic variation along a broken wave front. Bounds and targeting meshes use a continuous edge. */
@ApiStatus.Experimental
public enum SurfaceProfile {
  EARTH(0.1D, 0.38D),
  LEAVES(0.05D, 0.28D),
  FLAME(0.025D, 0.44D),
  SURF(0.06D, 0.4D),
  GUST(0.16D, 0.24D);

  private final double gap;
  private final double relief;

  SurfaceProfile(double gap, double relief) {
    this.gap = gap;
    this.relief = relief;
  }

  public double gap() {
    return gap;
  }

  /** Fixed per panel so an edge never flickers between frames. */
  public double height(int index) {
    int hash = (index + 1) * 0x9E3779B9;
    return 1D - relief * ((hash ^ hash >>> 16) & 255) / 255D;
  }
}
