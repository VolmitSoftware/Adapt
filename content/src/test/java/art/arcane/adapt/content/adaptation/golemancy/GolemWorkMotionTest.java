package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The golem body step abilities time to a hit, next to the work blow the golem jobs use. */
class GolemWorkMotionTest {
  private static final FakeWorld WORLD = new FakeWorld("world");
  private static final Loc TARGET = new Loc(WORLD, 3D, 64D, 0D);

  private static MobRef golem(String type) {
    MobRef body = mock(MobRef.class);
    when(body.type()).thenReturn(Id.minecraft(type));
    when(body.isValid()).thenReturn(false);
    when(body.isOnGround()).thenReturn(true);
    when(body.velocity()).thenReturn(Vec3.ZERO);
    when(body.location()).thenReturn(new Loc(WORLD, 0D, 64D, 0D));
    return body;
  }

  @Test
  void aPosedFrostGolemOnlyTurnsAndIsNeverMoved() {
    MobRef frost = golem("snow_golem");

    GolemWorkMotion.pose(frost, TARGET);

    verify(frost, never()).setVelocity(any());
    verify(frost, never()).swingHand(any());
  }

  @Test
  void aFrostGolemAtWorkHopsAtTheJob() {
    MobRef frost = golem("snow_golem");

    GolemWorkMotion.swing(frost, TARGET);

    verify(frost).setVelocity(any());
  }

  @Test
  void aPosedBoneGolemSwingsItsArmWithoutMoving() {
    MobRef bone = golem("skeleton");

    GolemWorkMotion.pose(bone, TARGET);

    verify(bone).swingHand(Hand.MAIN_HAND);
    verify(bone, never()).setVelocity(any());
  }

  @Test
  void walkToPathsOnlyWhenTheGolemIsOutOfReach() {
    FakeWorld world = new FakeWorld("work");
    MobRef body = mock(MobRef.class);
    when(body.isValid()).thenReturn(true);
    when(body.location()).thenReturn(new Loc(world, 0.5D, 64D, 0.5D));
    when(body.pathTo(any(Loc.class), anyDouble())).thenReturn(true);
    GolemHandle golem = mock(GolemHandle.class);
    when(golem.entity()).thenReturn(body);
    BlockRef near = mock(BlockRef.class);
    when(near.location()).thenReturn(new Loc(world, 1D, 64D, 0D));
    BlockRef far = mock(BlockRef.class);
    when(far.location()).thenReturn(new Loc(world, 10D, 64D, 0D));

    assertThat(GolemWorkMotion.walkTo(golem, near, 2D)).isTrue();
    verify(body, never()).pathTo(any(Loc.class), anyDouble());

    assertThat(GolemWorkMotion.walkTo(golem, far, 2D)).isTrue();
    verify(body).pathTo(any(Loc.class), anyDouble());

    when(golem.isDormant()).thenReturn(true);
    assertThat(GolemWorkMotion.walkTo(golem, far, 2D)).isFalse();
  }
}
