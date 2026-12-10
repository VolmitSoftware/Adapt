package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.client.protocol.ClientProtocolException;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Wire form of {@link MotionFrame}: the opcode byte, then the record's fields in order. */
public final class MotionFrameCodec {
  private MotionFrameCodec() {
  }

  public static byte[] encodeClient(MotionFrame.ToServer frame) {
    FidelityCodec.Writer out = new FidelityCodec.Writer(FidelityCodec.MAX_MOTION_C2S_BYTES);
    out.u8(frame.opcode());
    if (frame instanceof MotionFrame.MotionAct act) {
      out.id(act.ability());
      out.i32(act.sequence());
      out.i64(act.clientTick());
      out.vec3(act.position());
      out.vec3(act.velocity());
      out.i32(act.flags());
      out.i32(act.spend());
    } else if (frame instanceof MotionFrame.HoldAct hold) {
      out.string(hold.kind().name(), FidelityCodec.MAX_ID_BYTES);
      out.vec3(hold.look());
    } else if (frame instanceof MotionFrame.KeyAct key) {
      out.id(key.binding());
      out.bool(key.press());
      out.bool(key.following());
    } else if (frame instanceof MotionFrame.GravityAct gravity) {
      out.id(gravity.binding());
      out.i32(gravity.facing());
    } else {
      throw new IllegalArgumentException("Unknown motion frame " + frame);
    }
    return out.finish();
  }

  public static byte[] encodeServer(MotionFrame.ToClient frame) {
    FidelityCodec.Writer out = new FidelityCodec.Writer(FidelityCodec.MAX_MOTION_S2C_BYTES);
    out.u8(frame.opcode());
    if (frame instanceof MotionFrame.MotionState state) {
      out.id(state.ability());
      out.bool(state.granted());
      out.i32(state.level());
      Map<String, Double> scalars = new TreeMap<>(state.scalars());
      if (scalars.size() > FidelityCodec.MAX_SCALARS) {
        throw new IllegalArgumentException(scalars.size() + " scalars exceed " + FidelityCodec.MAX_SCALARS);
      }
      out.varInt(scalars.size());
      for (Map.Entry<String, Double> entry : scalars.entrySet()) {
        out.string(entry.getKey(), FidelityCodec.MAX_ID_BYTES);
        out.f64(entry.getValue());
      }
      out.i32(state.charges());
      out.i32(state.cooldownTicks());
    } else if (frame instanceof MotionFrame.MotionCorrect correct) {
      out.id(correct.ability());
      out.i32(correct.sequence());
      out.vec3(correct.position());
      out.vec3(correct.velocity());
      out.i32(correct.charges());
      out.i32(correct.cooldownTicks());
      out.i32(correct.phase());
    } else if (frame instanceof MotionFrame.HoldState hold) {
      out.i32(hold.holderEntityId());
      out.i32(hold.targetEntityId());
      // Released clients read a held-block flag here; no hold carries a block, so it is always false.
      out.bool(false);
      out.vec3(hold.handOffset());
      out.f32(hold.struggle());
    } else if (frame instanceof MotionFrame.GravityState gravity) {
      out.i32(gravity.entityId());
      out.i32(gravity.downFace());
      out.i32(gravity.spin());
      out.i64(gravity.startTick());
      out.i32(gravity.easeTicks());
      out.i32(gravity.budgetTicks());
      out.bool(gravity.accepted());
    } else if (frame instanceof MotionFrame.SurfaceSet surface) {
      out.id(surface.key());
      out.i32(surface.medium());
      out.f64(surface.reach());
      out.positions(surface.cells());
    } else if (frame instanceof MotionFrame.SurfaceClear clear) {
      out.id(clear.key());
    } else if (frame instanceof MotionFrame.MotionSeed seed) {
      out.id(seed.ability());
      out.i32(seed.phase());
      out.vec3(seed.memory());
    } else if (frame instanceof MotionFrame.MotionImpulse impulse) {
      out.vec3(impulse.velocity());
    } else {
      throw new IllegalArgumentException("Unknown motion frame " + frame);
    }
    return out.finish();
  }

  public static MotionFrame.ToServer decodeClient(byte[] encoded) throws ClientProtocolException {
    FidelityCodec.Reader in = new FidelityCodec.Reader(encoded, FidelityCodec.MAX_MOTION_C2S_BYTES);
    int opcode = in.u8();
    MotionFrame.ToServer frame;
    try {
      switch (opcode) {
        case 1:
          frame = new MotionFrame.MotionAct(in.id(), in.i32(), in.i64(), in.vec3(), in.vec3(), in.i32(), in.i32());
          break;
        case 2:
          frame = new MotionFrame.HoldAct(MotionFrame.HoldAct.Kind.valueOf(in.string(FidelityCodec.MAX_ID_BYTES)),
              in.vec3());
          break;
        case 3:
          frame = new MotionFrame.KeyAct(in.id(), in.bool(), in.bool());
          break;
        case 4:
          frame = new MotionFrame.GravityAct(in.id(), in.i32());
          break;
        default:
          throw new ClientProtocolException("unknown serverbound motion opcode " + opcode);
      }
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("bad motion frame " + opcode + ": " + exception.getMessage(), exception);
    }
    in.end();
    return frame;
  }

  public static MotionFrame.ToClient decodeServer(byte[] encoded) throws ClientProtocolException {
    FidelityCodec.Reader in = new FidelityCodec.Reader(encoded, FidelityCodec.MAX_MOTION_S2C_BYTES);
    int opcode = in.u8();
    MotionFrame.ToClient frame;
    try {
      switch (opcode) {
        case 16:
          frame = new MotionFrame.MotionState(in.id(), in.bool(), in.i32(), scalars(in), in.i32(), in.i32());
          break;
        case 17:
          frame = new MotionFrame.MotionCorrect(in.id(), in.i32(), in.vec3(), in.vec3(), in.i32(), in.i32(),
              in.i32());
          break;
        case 18: {
          int holder = in.i32();
          int target = in.i32();
          in.bool();
          frame = new MotionFrame.HoldState(holder, target, in.vec3(), in.f32());
          break;
        }
        case 19:
          frame = new MotionFrame.GravityState(in.i32(), in.i32(), in.i32(), in.i64(), in.i32(), in.i32(),
              in.bool());
          break;
        case 20:
          frame = new MotionFrame.SurfaceSet(in.id(), in.i32(), in.f64(), in.positions());
          break;
        case 21:
          frame = new MotionFrame.SurfaceClear(in.id());
          break;
        case 22:
          frame = new MotionFrame.MotionSeed(in.id(), in.i32(), in.vec3());
          break;
        case 23:
          frame = new MotionFrame.MotionImpulse(in.vec3());
          break;
        default:
          throw new ClientProtocolException("unknown clientbound motion opcode " + opcode);
      }
    } catch (IllegalArgumentException exception) {
      throw new ClientProtocolException("bad motion frame " + opcode + ": " + exception.getMessage(), exception);
    }
    in.end();
    return frame;
  }

  private static Map<String, Double> scalars(FidelityCodec.Reader in) throws ClientProtocolException {
    int count = in.varInt();
    if (count > FidelityCodec.MAX_SCALARS) {
      throw new ClientProtocolException(count + " scalars exceed " + FidelityCodec.MAX_SCALARS);
    }
    Map<String, Double> scalars = new LinkedHashMap<>();
    for (int index = 0; index < count; index++) {
      scalars.put(in.string(FidelityCodec.MAX_ID_BYTES), in.f64());
    }
    return Collections.unmodifiableMap(scalars);
  }
}
