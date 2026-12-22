package art.arcane.adapt.content.skill;

import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The Pickaxes key binding and the climb and rise kernels. */
class PickaxesDeclarationsHooksTest {
  private static final MotionTuning ON = new MotionTuning(1, Map.of("active", 1D));

  @Test
  void theKeyFollowsSwapHandsForEveryPickaxePairThatPressesIt() {
    assertThat(PickaxesDeclarations.KEY.id()).isEqualTo(Id.adapt("pickaxe/key"));
    assertThat(PickaxesDeclarations.KEY.follows()).isEqualTo(VanillaAction.SWAP_HANDS);
    assertThat(PickaxesDeclarations.KEY.owners()).hasSize(8)
        .contains(BindingOwners.pair("pickaxe", "tragoul", AbilitySlot.FIRST),
            BindingOwners.pair("pickaxe", "excavation", AbilitySlot.THIRD));
  }

  @Test
  void cragbiteClimbsOnJumpHangsOnSneakAndNeedsAWall() {
    MotionResult climb = PickaxesDeclarations.CRAGBITE.step(body(true, false), input(VanillaAction.JUMP), MotionState.IDLE, ON);
    assertThat(climb.acted()).isTrue();
    assertThat(climb.velocity().y()).isCloseTo(0.2D, within(1.0E-9D));

    MotionResult hang = PickaxesDeclarations.CRAGBITE.step(body(true, false), input(VanillaAction.SNEAK), MotionState.IDLE, ON);
    assertThat(hang.velocity().y()).isZero();

    assertThat(PickaxesDeclarations.CRAGBITE.step(body(false, false), input(VanillaAction.JUMP), MotionState.IDLE, ON)
        .acted()).isFalse();
    assertThat(PickaxesDeclarations.CRAGBITE.step(body(true, false), input(VanillaAction.JUMP), MotionState.IDLE,
        MotionTuning.ofLevel(1)).acted()).isFalse();
  }

  @Test
  void upburrowRisesABlockEveryThreeTicksWhileActive() {
    MotionResult rise = PickaxesDeclarations.UPBURROW.step(body(false, true), input(null), MotionState.IDLE, ON);
    assertThat(rise.acted()).isTrue();
    assertThat(rise.velocity().y()).isCloseTo(1D / 3D, within(1.0E-9D));
    assertThat(PickaxesDeclarations.UPBURROW.step(body(false, true), input(null), MotionState.IDLE, MotionTuning.ofLevel(1))
        .acted()).isFalse();
  }

  private static MotionBody body(boolean wall, boolean onGround) {
    return new MotionBody() {
      @Override
      public Vec3 position() {
        return Vec3.ZERO;
      }

      @Override
      public Vec3 velocity() {
        return new Vec3(0D, -0.3D, 0D);
      }

      @Override
      public boolean onGround() {
        return onGround;
      }

      @Override
      public boolean sprinting() {
        return false;
      }

      @Override
      public Fluid fluid() {
        return Fluid.NONE;
      }

      @Override
      public Pose pose() {
        return Pose.STANDING;
      }

      @Override
      public double width() {
        return 0.6D;
      }

      @Override
      public double height() {
        return 1.8D;
      }

      @Override
      public Orientation orientation() {
        return Orientation.WORLD;
      }

      @Override
      public Optional<WallContact> wallContact(double reach) {
        return wall ? Optional.of(new WallContact(new Vec3(1D, 0D, 0D), 0.2D)) : Optional.empty();
      }

      @Override
      public Id blockAt(double dx, double dy, double dz) {
        return Id.minecraft("stone");
      }

      @Override
      public boolean collides(double dx, double dy, double dz) {
        return false;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return -1D;
      }
    };
  }

  private static MotionInput input(VanillaAction held) {
    return new MotionInput() {
      @Override
      public boolean down(VanillaAction action) {
        return action == held;
      }

      @Override
      public boolean pressed(VanillaAction action) {
        return false;
      }

      @Override
      public boolean released(VanillaAction action) {
        return false;
      }

      @Override
      public boolean down(Id binding) {
        return false;
      }

      @Override
      public boolean pressed(Id binding) {
        return false;
      }

      @Override
      public boolean released(Id binding) {
        return false;
      }

      @Override
      public float forward() {
        return 0F;
      }

      @Override
      public float strafe() {
        return 0F;
      }

      @Override
      public Vec3 look() {
        return new Vec3(1D, 0D, 0D);
      }

      @Override
      public long tick() {
        return 0L;
      }
    };
  }
}
