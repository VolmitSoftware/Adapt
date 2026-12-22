package art.arcane.adapt.content.adaptation.herbalism;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The pure orderings Herbalism's waves use. */
public final class HerbalismMotion {
  private HerbalismMotion() {
  }

  /** {dx, dz} offsets nearest the centre first: the order a field sweep or growth wave runs in. */
  public static List<int[]> sweepOrder(List<int[]> offsets) {
    List<int[]> ordered = new ArrayList<>(offsets);
    ordered.sort(Comparator.comparingInt((int[] offset) -> (offset[0] * offset[0]) + (offset[1] * offset[1])));
    return ordered;
  }
}
