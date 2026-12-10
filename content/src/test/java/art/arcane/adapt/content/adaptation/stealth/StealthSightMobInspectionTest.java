package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StealthSightMobInspectionTest {
  private static final int LIMIT = 32;

  @TempDir
  Path data;

  @Test
  void anInvisibleMobBehindFortyVisibleOnesIsStillInspected() {
    FakeWorld world = TestPlatform.builder(data).build().world();
    Loc viewer = new Loc(world, 0.5D, 61D, 0.5D);
    List<MobRef> mobs = new ArrayList<>();
    for (int i = 0; i < 40; i++) {
      mobs.add(mob(world, 20D + i, Id.minecraft("zombie")));
    }
    StealthRewardGuardsTest.TestMob hidden = mob(world, 3D, Id.minecraft("zombie"));
    hidden.setInvisible(true);
    mobs.add(hidden);

    List<MobRef> inspected = StealthSight.mobsToInspect(mobs, viewer, MobRef::isInvisible, LIMIT);

    assertThat(inspected).containsExactly(hidden);
  }

  @Test
  void moreInvisibleMobsThanTheLimitAreInspectedNearestFirst() {
    FakeWorld world = TestPlatform.builder(data).build().world();
    Loc viewer = new Loc(world, 0.5D, 61D, 0.5D);
    List<MobRef> mobs = new ArrayList<>();
    for (int i = LIMIT + 8; i > 0; i--) {
      StealthRewardGuardsTest.TestMob mob = mob(world, i, Id.minecraft("zombie"));
      mob.setInvisible(true);
      mobs.add(mob);
    }

    List<MobRef> inspected = StealthSight.mobsToInspect(mobs, viewer, MobRef::isInvisible, LIMIT);

    assertThat(inspected).hasSize(LIMIT);
    assertThat(inspected.getFirst().location().x()).isEqualTo(1.5D);
    assertThat(inspected.getLast().location().x()).isEqualTo(LIMIT + 0.5D);
  }

  private static StealthRewardGuardsTest.TestMob mob(FakeWorld world, double x, Id type) {
    return world.add(new StealthRewardGuardsTest.TestMob(type, new Loc(world, x + 0.5D, 61D, 0.5D)));
  }
}
