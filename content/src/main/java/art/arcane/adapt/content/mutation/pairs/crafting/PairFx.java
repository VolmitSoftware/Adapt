package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/** Points and directions Crafting's pair cues share. */
final class PairFx {
  private PairFx() {
  }

  /** {@code vector} laid level and made one block long; south when it has no level part. */
  static Vec3 flat(Vec3 vector) {
    Vec3 level = new Vec3(vector.x(), 0D, vector.z());
    return level.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : level.normalize();
  }

  /** The point on {@code target} at {@code share} of its height, {@code toward} blocks out toward {@code from}. */
  static Loc contact(EntityRef target, Loc from, double share, double toward) {
    Loc feet = target.location();
    Vec3 out = flat(from.position().subtract(feet.position()));
    return feet.add(out.multiply(toward)).add(0D, target.height() * share, 0D);
  }
}
