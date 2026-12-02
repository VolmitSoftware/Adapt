package art.arcane.adapt.content.declare;

import art.arcane.adapt.api.declare.CueSource;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Gesture;
import art.arcane.adapt.api.input.KeyDefault;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionBody;
import art.arcane.adapt.api.motion.MotionInput;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** What Gravity Shift declares: its eight bindings, its cues and its kernel hooks. */
public final class GravityDeclarations {
  public static final Id CATEGORY = Id.adapt("architect");
  public static final Id OWNER = Id.adapt("architect/gravity_shift");
  public static final Binding FLIP = binding("gravity_flip", KeyDefault.of("key.keyboard.unknown"));
  public static final Binding HOME = binding("gravity_home", KeyDefault.of("key.keyboard.unknown"));
  public static final Binding STEP_BACK = binding("gravity_step_back", KeyDefault.of("key.keyboard.unknown"));
  public static final Binding FACE_PICK = binding("gravity_face_pick", KeyDefault.of("key.keyboard.unknown"));
  public static final Binding AHEAD = binding("gravity_ahead", KeyDefault.shift("key.keyboard.up"));
  public static final Binding BEHIND = binding("gravity_behind", KeyDefault.shift("key.keyboard.down"));
  public static final Binding LEFT = binding("gravity_left", KeyDefault.shift("key.keyboard.left"));
  public static final Binding RIGHT = binding("gravity_right", KeyDefault.shift("key.keyboard.right"));
  public static final List<Binding> BINDINGS = List.of(FLIP, HOME, STEP_BACK, FACE_PICK, AHEAD, BEHIND, LEFT, RIGHT);

  public static final Id CUE_TURN = Id.adapt("architect/gravity_turn");
  public static final Id CUE_REFUSE = Id.adapt("architect/gravity_refuse");
  public static final Id CUE_WARN = Id.adapt("architect/gravity_warn");
  public static final Id CUE_HOME = Id.adapt("architect/gravity_home");

  /** Local fall speed the kernel caps to outside world gravity, in blocks per tick. */
  public static final double TERMINAL_SPEED = 1.5D;

  private GravityDeclarations() {
  }

  public static void declare(Declarations declarations) {
    for (Binding binding : BINDINGS) {
      declarations.binding(binding);
    }
    declarations.cue(CUE_TURN, CueSource.data());
    declarations.cue(CUE_REFUSE, CueSource.data());
    declarations.cue(CUE_WARN, CueSource.data());
    declarations.cue(CUE_HOME, CueSource.data());
    declarations.motion(AdaptIds.Kernels.ARCHITECT_GRAVITY_SHIFT, kernel());
  }

  /** Caps the fall speed along the local down outside world gravity, where a fall may have no floor. */
  public static MotionAbility kernel() {
    return (MotionBody body, MotionInput input, MotionState state, MotionTuning tuning) -> {
      MotionState aged = state.aged();
      if (body.orientation().isWorld() || body.onGround()) {
        return MotionResult.pass(aged);
      }
      double terminal = tuning.scalar("terminal", TERMINAL_SPEED);
      Vec3 velocity = body.velocity();
      if (velocity.y() >= -terminal) {
        return MotionResult.pass(aged);
      }
      return MotionResult.act(aged, new Vec3(velocity.x(), -terminal, velocity.z()));
    };
  }

  private static Binding binding(String name, KeyDefault key) {
    return Binding.builder(Id.adapt("architect/" + name), key).category(CATEGORY).gesture(Gesture.PRESS).owner(OWNER)
        .build();
  }
}
