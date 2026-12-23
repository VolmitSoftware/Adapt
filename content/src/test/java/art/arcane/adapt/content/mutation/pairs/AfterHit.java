package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeProjectile;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** What the game itself does to a shot once its hit event is over, whether or not that event was cancelled. */
public final class AfterHit {
  private AfterHit() {
  }

  /** A large fireball or wither skull primes its explosion and is gone. The event tells whether it burst. */
  public static ExplosionPrimeEvent burst(SignatureBench bench, FakeProjectile shot) {
    ExplosionPrimeEvent prime = bench.adapt.post(new ExplosionPrimeEvent(shot, 1F, true));
    shot.remove();
    return prime;
  }

  /** An arrow whose damage was refused drops off its target at a tenth of its speed, turned around. */
  public static void dropOff(FakeProjectile arrow) {
    arrow.setVelocity(arrow.velocity().multiply(-0.1D));
  }

  /** An arrow that struck a block sticks in it. */
  public static void stick(FakeProjectile arrow) {
    arrow.setInBlock(true);
    arrow.setVelocity(Vec3.ZERO);
  }

  /** The one projectile of {@code type} in the world. */
  public static FakeProjectile only(SignatureBench bench, String type) {
    List<FakeProjectile> flying = bench.world.entities().stream()
        .filter((EntityRef entity) -> entity.isValid() && entity.type().equals(Id.minecraft(type)))
        .map(FakeProjectile.class::cast).toList();
    assertThat(flying).as(type + " in flight").hasSize(1);
    return flying.getFirst();
  }
}
