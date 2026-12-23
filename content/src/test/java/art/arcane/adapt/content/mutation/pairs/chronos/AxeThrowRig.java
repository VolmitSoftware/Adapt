package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;

/** Throws the held axe through Worldsplitter on a Chronos and Axes bench and lands it where a test says. */
final class AxeThrowRig {
  static final Id IRON_AXE = Id.minecraft("iron_axe");

  final SignatureBench bench;
  private final RecallKitBench clicks;

  AxeThrowRig(SignatureBench bench) {
    this.bench = bench;
    this.clicks = new RecallKitBench(bench);
  }

  /** Left-clicks the air with an iron axe and returns the axe in flight. */
  ProjectileRef throwAxe() {
    bench.upgrade("axes", Worldsplitter.class, 1);
    bench.player.holding(FakeItem.tool(IRON_AXE, 250));
    clicks.click(InteractAction.LEFT_CLICK_AIR);
    for (EntityRef entity : bench.world.entities()) {
      if (entity instanceof ProjectileRef ball && ball.isValid() && bench.player.uuid().equals(ball.shooterId())) {
        return ball;
      }
    }
    throw new AssertionError("no axe left the hand");
  }

  /** Throws and lands the axe on {@code target} without letting any time pass; the axe that flew. */
  ProjectileRef land(LivingRef target) {
    ProjectileRef ball = throwAxe();
    ((FakeEntity) ball).moveTo(target.location().add(0D, 1D, 0D));
    bench.adapt.post(new ProjectileHitEvent(ball, target, null, null));
    return ball;
  }

  /** Throws and lands the axe on {@code target}, then lets the smash and the return start run. */
  void strike(LivingRef target) {
    land(target);
    bench.advance(25);
  }

  /** Throws and lands the axe on the ground {@code z} blocks ahead where nothing stands. */
  void miss(double z) {
    ProjectileRef ball = throwAxe();
    Loc ground = new Loc(bench.world, 0.5D, SignatureBench.Y, z);
    ((FakeEntity) ball).moveTo(ground);
    bench.adapt.post(new ProjectileHitEvent(ball, null, bench.world.blockAt(0, SignatureBench.Y - 1, (int) z), null));
    bench.advance(25);
  }

  FakeLiving zombie(double x, double z) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, z));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    zombie.trait(EntityTrait.ZOMBIE);
    zombie.setAttributeBase(Attributes.MAX_HEALTH, 20D);
    zombie.setHealth(20D);
    return bench.world.add(zombie);
  }
}
