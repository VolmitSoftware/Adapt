package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;

/**
 * Frames of the {@code adapt:motion} channel. Client frames use opcodes 1 to 15 and server frames 16 and up. A mod
 * server opens the channel; a server without registered content never does.
 */
public sealed interface MotionFrame {
  int opcode();

  sealed interface ToServer extends MotionFrame {
  }

  sealed interface ToClient extends MotionFrame {
  }

  /**
   * A kernel tick the client applied and the server must validate; {@code spend} is the charges the tick spent, which
   * the server keeps when it cannot replay the client's phase.
   */
  record MotionAct(Id ability, int sequence, long clientTick, Vec3 position, Vec3 velocity, int flags, int spend)
      implements ToServer {
    @Override
    public int opcode() {
      return 1;
    }
  }

  /** The holder lets go; {@code look} is the look vector at that moment. */
  record HoldAct(Kind kind, Vec3 look) implements ToServer {
    public enum Kind {
      THROW, DROP, BREAK_FREE
    }

    @Override
    public int opcode() {
      return 2;
    }
  }

  /**
   * An edge of a declared binding that no kernel consumed; {@code following} is whether the binding still shares its
   * vanilla action's key.
   */
  record KeyAct(Id binding, boolean press, boolean following) implements ToServer {
    @Override
    public int opcode() {
      return 3;
    }
  }

  /** A gravity key; {@code facing} is the look snapped to a horizontal direction of the current frame, 0 to 3. */
  record GravityAct(Id binding, int facing) implements ToServer {
    @Override
    public int opcode() {
      return 4;
    }
  }

  /** Grants or revokes a kernel and syncs its tuning, charges and cooldown. */
  record MotionState(Id ability, boolean granted, int level, Map<String, Double> scalars, int charges,
                     int cooldownTicks) implements ToClient {
    @Override
    public int opcode() {
      return 16;
    }
  }

  /** Rejects {@code sequence}: the client snaps back to this state. */
  record MotionCorrect(Id ability, int sequence, Vec3 position, Vec3 velocity, int charges, int cooldownTicks,
                       int phase) implements ToClient {
    @Override
    public int opcode() {
      return 17;
    }
  }

  /** Who holds what, to every tracking client; {@code targetEntityId} -1 ends the hold. */
  record HoldState(int holderEntityId, int targetEntityId, boolean block, Vec3 handOffset, float struggle)
      implements ToClient {
    @Override
    public int opcode() {
      return 18;
    }
  }

  /** Adapt's part of a gravity shift for the owner: the remaining budget and whether the last act was accepted. */
  record GravityState(int entityId, int downFace, int spin, long startTick, int easeTicks, int budgetTicks,
                      boolean accepted) implements ToClient {
    @Override
    public int opcode() {
      return 19;
    }
  }

  /** A surface solid for this player; {@code medium} is the ordinal of {@code SurfaceSpec.Medium}. */
  record SurfaceSet(Id key, int medium, double reach, List<BlockPos> cells) implements ToClient {
    @Override
    public int opcode() {
      return 20;
    }
  }

  record SurfaceClear(Id key) implements ToClient {
    @Override
    public int opcode() {
      return 21;
    }
  }

  /** Sets a granted kernel's remembered vector, and its phase when {@code phase} is not -1. */
  record MotionSeed(Id ability, int phase, Vec3 memory) implements ToClient {
    public static final int KEEP_PHASE = -1;

    @Override
    public int opcode() {
      return 22;
    }
  }

  /** A server-given push the client adds to its own velocity. */
  record MotionImpulse(Vec3 velocity) implements ToClient {
    @Override
    public int opcode() {
      return 23;
    }
  }
}
