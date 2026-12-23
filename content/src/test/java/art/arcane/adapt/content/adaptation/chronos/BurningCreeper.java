package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeMob;
import art.arcane.adapt.testkit.FakeWorld;

/**
 * A lit creeper whose fuse burns as vanilla's does: in the creature's own tick, after the server's tasks and whatever
 * its speed or AI, with a hiss each time a tick starts at 0.
 */
public final class BurningCreeper {
  private final FakeMob mob;
  private int hisses;
  private boolean exploded;

  private BurningCreeper(FakeMob mob) {
    this.mob = mob;
  }

  public static BurningCreeper at(FakeWorld world, double x, double y, double z, int swell) {
    FakeMob mob = FakeMob.at(world, Id.minecraft("creeper"), x, y, z).swell(swell);
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return new BurningCreeper(mob);
  }

  public FakeMob mob() {
    return mob;
  }

  /** Runs {@code ticks} server ticks, {@code tasks} being one tick of the scheduler. */
  public void burn(Runnable tasks, int ticks) {
    for (int tick = 0; tick < ticks && !exploded; tick++) {
      tasks.run();
      if (mob.swell() == 0) {
        hisses++;
      }
      mob.swell(mob.swell() + 1);
      exploded = mob.swell() >= mob.maxFuse();
    }
  }

  public int hisses() {
    return hisses;
  }

  public boolean exploded() {
    return exploded;
  }
}
