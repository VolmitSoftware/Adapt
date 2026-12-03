package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HunterSnareLineRootTest {
  @TempDir
  Path data;

  @Test
  void snaresRootMonstersButNeverBosses() {
    FakeWorld world = TestPlatform.builder(data).build().world();

    assertTrue(HunterSnares.rootable(monster(world, "zombie")));
    assertFalse(HunterSnares.rootable(monster(world, "warden")));
    assertFalse(HunterSnares.rootable(monster(world, "elder_guardian")));
    FakeLiving wither = monster(world, "wither");
    wither.trait(EntityTrait.BOSS);
    assertFalse(HunterSnares.rootable(wither));
    assertFalse(HunterSnares.rootable(world.add(new FakeLiving(Id.minecraft("pig"), new Loc(world, 0D, 61D, 0D)))));
  }

  private static FakeLiving monster(FakeWorld world, String type) {
    FakeLiving living = world.add(new FakeLiving(Id.minecraft(type), new Loc(world, 0D, 61D, 0D)));
    living.trait(EntityTrait.MONSTER);
    return living;
  }

  @Test
  void rootScalarFullyStopsMovementAtDefaultAmplifier() {
    assertEquals(-1.0, HunterSnares.rootSpeedScalar(6));
  }

  @Test
  void rootScalarMatchesSlownessParityBelowTheCap() {
    assertEquals(-0.15, HunterSnares.rootSpeedScalar(0), 1.0e-9);
    assertEquals(-0.3, HunterSnares.rootSpeedScalar(1), 1.0e-9);
    assertEquals(-0.6, HunterSnares.rootSpeedScalar(3), 1.0e-9);
  }

  @Test
  void rootScalarClampsAtFullStopForHighAmplifiers() {
    assertEquals(-1.0, HunterSnares.rootSpeedScalar(40));
    assertEquals(-1.0, HunterSnares.rootSpeedScalar(Integer.MAX_VALUE));
  }

  @Test
  void rootScalarFloorsNegativeAmplifiersToSlownessOne() {
    assertEquals(HunterSnares.rootSpeedScalar(0), HunterSnares.rootSpeedScalar(-5));
  }

  @Test
  void rootScalarIsMonotonicallyStrongerWithAmplifier() {
    assertTrue(HunterSnares.rootSpeedScalar(2) < HunterSnares.rootSpeedScalar(1));
    assertTrue(HunterSnares.rootSpeedScalar(1) < HunterSnares.rootSpeedScalar(0));
  }
}
