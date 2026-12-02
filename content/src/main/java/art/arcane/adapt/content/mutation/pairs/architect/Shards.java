package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.function.Consumer;

/** Real fragments of a thrown block flying from where it broke to each creature it shares with. */
final class Shards {
  private static final double SPEED = 0.7D;

  private Shards() {
  }

  /** Flies one {@code piece} from {@code from} at {@code mob}, running {@code strike} on contact; false where nothing flies. */
  static boolean fly(PlayerRef thrower, Loc from, LivingRef mob, Id piece, Consumer<LivingRef> strike) {
    ThrownPort port = ThrownPort.current();
    if (!port.available()) {
      return false;
    }
    Loc start = from.add(0D, 0.4D, 0D);
    Vec3 toward = mob.location().add(0D, mob.height() * 0.5D, 0D).position().subtract(start.position());
    if (toward.lengthSquared() < 1.0E-4D) {
      return false;
    }
    ItemRef shard = AdaptApi.platform().host().items().create(piece, 1);
    return shard != null && port.throwItem(thrower, shard, start, toward.normalize().multiply(SPEED),
        ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_ITEM)
            .spin(40D)
            .gravity(0.02D)
            .lifetimeTicks(20)
            .onHit((ThrownHit landed) -> {
              if (landed.entity() instanceof LivingRef struck) {
                strike.accept(struck);
              }
            })
            .build()).isPresent();
  }
}
