package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyModifier;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.api.motion.WallContact;
import art.arcane.adapt.content.declare.GravityDeclarations;
import art.arcane.adapt.platform.entity.Pose;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ArchitectGravityShiftRulesTest {
  @Test
  void negativeBudgetIsUnlimitedAndTheDefaultLevelThreeBudgetIsUnlimited() {
    assertThat(ArchitectGravityShiftRules.unlimited(-1.0D)).isTrue();
    assertThat(ArchitectGravityShiftRules.unlimited(0.0D)).isFalse();
    assertThat(ArchitectGravityShiftRules.unlimited(90.0D)).isFalse();
    assertThat(ArchitectGravityShiftRules.unlimited(ArchitectGravityShiftRules.byLevel(3, 20.0D, 45.0D, -1.0D))).isTrue();
    assertThat(ArchitectGravityShiftRules.unlimited(ArchitectGravityShiftRules.byLevel(2, 20.0D, 45.0D, -1.0D))).isFalse();
  }

  @Test
  void onlyShiftArrowsAreBoundByDefault() {
    Set<String> keys = new HashSet<>();
    int unbound = 0;
    for (Binding binding : GravityDeclarations.BINDINGS) {
      assertThat(binding.follows()).isNull();
      assertThat(binding.category()).isEqualTo(Id.adapt("architect"));
      assertThat(binding.id().path()).startsWith("architect/gravity_");
      if (binding.key().key().equals("key.keyboard.unknown")) {
        unbound++;
      } else {
        assertThat(binding.key().modifier()).isEqualTo(KeyModifier.SHIFT);
        keys.add(binding.key().key());
      }
    }
    assertThat(keys).containsExactlyInAnyOrder("key.keyboard.up", "key.keyboard.down", "key.keyboard.left", "key.keyboard.right");
    assertThat(unbound).isEqualTo(4);
  }

  @Test
  void eachBindingMapsToOneAction() {
    assertThat(ArchitectGravityShiftRules.action(GravityDeclarations.FLIP)).isEqualTo(ArchitectGravityShiftRules.Action.FLIP);
    assertThat(ArchitectGravityShiftRules.action(GravityDeclarations.HOME)).isEqualTo(ArchitectGravityShiftRules.Action.HOME);
    assertThat(ArchitectGravityShiftRules.action(GravityDeclarations.STEP_BACK)).isEqualTo(ArchitectGravityShiftRules.Action.STEP_BACK);
    assertThat(ArchitectGravityShiftRules.action(GravityDeclarations.FACE_PICK)).isEqualTo(ArchitectGravityShiftRules.Action.FACE_PICK);
    assertThat(ArchitectGravityShiftRules.turn(GravityDeclarations.AHEAD)).isEqualTo(Turn.AHEAD);
    assertThat(ArchitectGravityShiftRules.turn(GravityDeclarations.BEHIND)).isEqualTo(Turn.BEHIND);
    assertThat(ArchitectGravityShiftRules.turn(GravityDeclarations.LEFT)).isEqualTo(Turn.LEFT);
    assertThat(ArchitectGravityShiftRules.turn(GravityDeclarations.RIGHT)).isEqualTo(Turn.RIGHT);
    assertThat(ArchitectGravityShiftRules.action(GravityDeclarations.LEFT)).isEqualTo(ArchitectGravityShiftRules.Action.TURN);
  }

  @Test
  void levelsUnlockWallsThenFlipThenFacePick() {
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.TURN, 1)).isTrue();
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.FLIP, 1)).isFalse();
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.FLIP, 2)).isTrue();
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.FACE_PICK, 2)).isFalse();
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.FACE_PICK, 3)).isTrue();
    assertThat(ArchitectGravityShiftRules.allowed(ArchitectGravityShiftRules.Action.HOME, 1)).isTrue();
    assertThat(ArchitectGravityShiftRules.faceReach(1, 3, 8)).isEqualTo(3.0D);
    assertThat(ArchitectGravityShiftRules.faceReach(2, 3, 8)).isEqualTo(8.0D);
    assertThat(ArchitectGravityShiftRules.faceReach(3, 3, 8)).isZero();
  }

  @Test
  void budgetDrainsWhileShiftedAndRefillsAtHalfSpeed() {
    assertThat(ArchitectGravityShiftRules.budget(400, 400, 20, true, 0.5)).isEqualTo(380.0D);
    assertThat(ArchitectGravityShiftRules.budget(380, 400, 20, false, 0.5)).isEqualTo(390.0D);
    assertThat(ArchitectGravityShiftRules.budget(399, 400, 20, false, 0.5)).isEqualTo(400.0D);
    assertThat(ArchitectGravityShiftRules.budget(5, 400, 20, true, 0.5)).isZero();
  }

  @Test
  void graceForgivesTheSetDistance() {
    assertThat(ArchitectGravityShiftRules.graceDamage(10, 12)).isZero();
    assertThat(ArchitectGravityShiftRules.graceDamage(20, 12)).isEqualTo(8.0D);
  }

  @Test
  void unsupportedFallCountsOnlyAlongDown() {
    Vec3 east = new Vec3(1, 0, 0);
    assertThat(ArchitectGravityShiftRules.fallAlong(Vec3.ZERO, new Vec3(2, 5, 0), east)).isEqualTo(2.0D);
    assertThat(ArchitectGravityShiftRules.fallAlong(Vec3.ZERO, new Vec3(-2, 0, 0), east)).isZero();
    assertThat(ArchitectGravityShiftRules.beyondBuildLimits(400, -64, 320, 16)).isTrue();
    assertThat(ArchitectGravityShiftRules.beyondBuildLimits(330, -64, 320, 16)).isFalse();
  }

  @Test
  void kernelCapsLocalFallSpeedOnlyOutsideWorldGravity() {
    MotionTuning tuning = MotionTuning.ofLevel(1);
    MotionResult world = GravityDeclarations.kernel().step(body(Orientation.WORLD, new Vec3(0, -3, 0)), null, MotionState.IDLE, tuning);
    assertThat(world.velocity()).isNull();

    Orientation wall = new Orientation(BlockFace.EAST, 0);
    MotionResult capped = GravityDeclarations.kernel().step(body(wall, new Vec3(0.2, -3, 0)), null, MotionState.IDLE, tuning);
    assertThat(capped.velocity()).isEqualTo(new Vec3(0.2, -GravityDeclarations.TERMINAL_SPEED, 0));

    MotionResult slow = GravityDeclarations.kernel().step(body(wall, new Vec3(0, -0.5, 0)), null, MotionState.IDLE, tuning);
    assertThat(slow.velocity()).isNull();
  }

  private static MotionBody body(Orientation orientation, Vec3 velocity) {
    return new MotionBody() {
      @Override
      public Vec3 position() {
        return Vec3.ZERO;
      }

      @Override
      public Vec3 velocity() {
        return velocity;
      }

      @Override
      public boolean onGround() {
        return false;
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
        return orientation;
      }

      @Override
      public Optional<WallContact> wallContact(double reach) {
        return Optional.empty();
      }

      @Override
      public Id blockAt(double dx, double dy, double dz) {
        return Id.minecraft("air");
      }

      @Override
      public boolean collides(double dx, double dy, double dz) {
        return false;
      }

      @Override
      public double ledgeBelow(double maxDrop) {
        return -1.0D;
      }
    };
  }
}
