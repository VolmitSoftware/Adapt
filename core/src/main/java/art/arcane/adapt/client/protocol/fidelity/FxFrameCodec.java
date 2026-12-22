package art.arcane.adapt.client.protocol.fidelity;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxShape;
import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.client.protocol.ClientProtocolException;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Wire form of {@link FxFrame}: the opcode byte, then the record's fields in order. */
public final class FxFrameCodec {
  private FxFrameCodec() {
  }

  /** Throws {@link IllegalArgumentException} for a frame that breaks a limit or carries an item particle. */
  public static byte[] encode(FxFrame frame) {
    FidelityCodec.Writer out = new FidelityCodec.Writer(FidelityCodec.MAX_FX_BYTES);
    out.u8(frame.opcode());
    if (frame instanceof FxFrame.Shape shape) {
      out.optionalId(shape.skill());
      out.optionalId(shape.partner());
      out.vec3(shape.at());
      shape(out, shape.shape());
      out.i32(shape.color());
      out.bool(shape.forced());
    } else if (frame instanceof FxFrame.Cue cue) {
      out.id(cue.cue());
      out.optionalId(cue.skill());
      out.vec3(cue.at());
      out.i32(cue.entityId());
      args(out, cue.args());
    } else if (frame instanceof FxFrame.CueAttach attach) {
      out.i32(attach.handle());
      out.id(attach.cue());
      out.optionalId(attach.skill());
      out.i32(attach.entityId());
      args(out, attach.args());
    } else if (frame instanceof FxFrame.CueUpdate update) {
      out.i32(update.handle());
      args(out, update.args());
    } else if (frame instanceof FxFrame.CueEnd end) {
      out.i32(end.handle());
    } else if (frame instanceof FxFrame.Mark mark) {
      out.string(mark.channel(), FidelityCodec.MAX_ID_BYTES);
      out.string(mark.key(), FidelityCodec.MAX_ID_BYTES);
      out.string(mark.kind().name(), FidelityCodec.MAX_ID_BYTES);
      out.vec3(mark.a());
      out.vec3(mark.b());
      out.i32(mark.entityId());
      out.optionalString(mark.blockState(), FidelityCodec.MAX_TEXT_BYTES);
      out.i32(mark.color());
      out.f32(mark.alpha());
      out.f32(mark.width());
      out.bool(mark.filled());
      out.bool(mark.throughWalls());
      out.i32(mark.durationTicks());
      out.optionalString(mark.text(), FidelityCodec.MAX_TEXT_BYTES);
      out.f32(mark.value());
    } else if (frame instanceof FxFrame.MarkClear clear) {
      out.string(clear.channel(), FidelityCodec.MAX_ID_BYTES);
      out.string(clear.key(), FidelityCodec.MAX_ID_BYTES);
    } else if (frame instanceof FxFrame.ScreenFx screen) {
      out.id(screen.effect());
      out.f32(screen.strength());
      out.i32(screen.fadeInTicks());
      out.i32(screen.holdTicks());
      out.i32(screen.fadeOutTicks());
      out.i32(screen.color());
    } else if (frame instanceof FxFrame.ScreenFxStop stop) {
      out.id(stop.effect());
    } else if (frame instanceof FxFrame.Layer layer) {
      out.i32(layer.entityId());
      out.id(layer.layer());
      out.i32(layer.value());
      out.i32(layer.color());
      out.optionalId(layer.item());
      out.i32(layer.durationTicks());
      out.u8(layer.look().kind().ordinal());
      out.u8(layer.look().anchor().ordinal());
      out.optionalId(layer.look().block());
      out.i32(layer.look().color());
      out.bool(layer.look().counted());
    } else if (frame instanceof FxFrame.LayerClear clear) {
      out.i32(clear.entityId());
      out.optionalId(clear.layer());
    } else if (frame instanceof FxFrame.BreakWave wave) {
      out.i32(wave.breakerEntityId());
      out.positions(wave.ordered());
      out.i32(wave.blocksPerTick());
      out.i32(wave.stageTicks());
    } else if (frame instanceof FxFrame.Shock shock) {
      out.vec3(shock.center());
      out.f64(shock.radius());
      out.f64(shock.strength());
      out.i32(shock.travelTicks());
      out.vec3(shock.direction());
      out.f64(shock.coneDegrees());
    } else if (frame instanceof FxFrame.FlyIn flyIn) {
      out.id(flyIn.item());
      out.i32(flyIn.count());
      out.vec3(flyIn.from());
      out.vec3(flyIn.to());
      out.i32(flyIn.toEntityId());
      out.i32(flyIn.travelTicks());
      out.f64(flyIn.arc());
      out.optionalId(flyIn.arriveSound());
      out.i32(flyIn.experience());
      out.u8(flyIn.end().ordinal());
      out.u8(flyIn.orientation().ordinal());
    } else if (frame instanceof FxFrame.EnchantClues clues) {
      out.u8(clues.slot());
      if (clues.enchantments().size() > 255) {
        throw new IllegalArgumentException("too many clues");
      }
      out.u8(clues.enchantments().size());
      for (int index = 0; index < clues.enchantments().size(); index++) {
        out.id(clues.enchantments().get(index));
        out.i32(clues.levels().get(index));
      }
      out.u8(clues.icons().size());
      for (Id icon : clues.icons()) {
        out.optionalId(icon);
      }
    } else if (frame instanceof FxFrame.TickScale scale) {
      out.i32(scale.entityId());
      out.f64(scale.factor());
      out.i32(scale.ticks());
    } else if (frame instanceof FxFrame.Hud hud) {
      out.id(hud.widget());
      args(out, hud.args());
    } else if (frame instanceof FxFrame.HudClear clear) {
      out.id(clear.widget());
      out.optionalString(clear.key(), FidelityCodec.MAX_ID_BYTES);
    } else if (frame instanceof FxFrame.ClientState state) {
      out.id(state.kind());
      args(out, state.args());
    } else if (frame instanceof FxFrame.Glint glint) {
      out.i32(glint.entityId());
      out.u8(glint.slot());
      out.f32(glint.from());
      out.f32(glint.to());
      out.i32(glint.ticks());
    } else if (frame instanceof FxFrame.Nameplate plate) {
      out.i32(plate.entityId());
      out.optionalString(plate.text(), FidelityCodec.MAX_TEXT_BYTES);
      out.i32(plate.ticks());
    } else if (frame instanceof FxFrame.EntityTween tween) {
      out.i32(tween.entityId());
      out.u8(tween.scales().size());
      for (Float scale : tween.scales()) {
        out.f32(scale);
      }
    } else {
      throw new IllegalArgumentException("Unknown fx frame " + frame);
    }
    return out.finish();
  }

  public static FxFrame decode(byte[] encoded) throws ClientProtocolException {
    FidelityCodec.Reader in = new FidelityCodec.Reader(encoded, FidelityCodec.MAX_FX_BYTES);
    int opcode = in.u8();
    FxFrame frame;
    try {
      frame = read(in, opcode);
    } catch (IllegalArgumentException | NullPointerException exception) {
      throw new ClientProtocolException("bad fx frame " + opcode + ": " + exception.getMessage(), exception);
    }
    in.end();
    return frame;
  }

  private static FxFrame read(FidelityCodec.Reader in, int opcode) throws ClientProtocolException {
    switch (opcode) {
      case 1:
        return new FxFrame.Shape(in.optionalId(), in.optionalId(), in.vec3(), shape(in), in.i32(), in.bool());
      case 2:
        return new FxFrame.Cue(in.id(), in.optionalId(), in.vec3(), in.i32(), args(in));
      case 3:
        return new FxFrame.CueAttach(in.i32(), in.id(), in.optionalId(), in.i32(), args(in));
      case 4:
        return new FxFrame.CueUpdate(in.i32(), args(in));
      case 5:
        return new FxFrame.CueEnd(in.i32());
      case 6:
        return new FxFrame.Mark(in.string(FidelityCodec.MAX_ID_BYTES), in.string(FidelityCodec.MAX_ID_BYTES),
            FxFrame.Mark.Kind.valueOf(in.string(FidelityCodec.MAX_ID_BYTES)), in.vec3(), in.vec3(), in.i32(),
            in.optionalString(FidelityCodec.MAX_TEXT_BYTES), in.i32(), in.f32(), in.f32(), in.bool(), in.bool(),
            in.i32(), in.optionalString(FidelityCodec.MAX_TEXT_BYTES), in.f32());
      case 7:
        return new FxFrame.MarkClear(in.string(FidelityCodec.MAX_ID_BYTES), in.string(FidelityCodec.MAX_ID_BYTES));
      case 8:
        return new FxFrame.ScreenFx(in.id(), in.f32(), in.i32(), in.i32(), in.i32(), in.i32());
      case 9:
        return new FxFrame.ScreenFxStop(in.id());
      case 10:
        return new FxFrame.Layer(in.i32(), in.id(), in.i32(), in.i32(), in.optionalId(), in.i32(), look(in));
      case 11:
        return new FxFrame.LayerClear(in.i32(), in.optionalId());
      case 12:
        return new FxFrame.BreakWave(in.i32(), in.positions(), in.i32(), in.i32());
      case 13:
        return new FxFrame.Shock(in.vec3(), in.f64(), in.f64(), in.i32(), in.vec3(), in.f64());
      case 14:
        return flyIn(in);
      case 15:
        return new FxFrame.TickScale(in.i32(), in.f64(), in.i32());
      case 16:
        return enchantClues(in);
      case 17:
        return new FxFrame.Hud(in.id(), args(in));
      case 18:
        return new FxFrame.HudClear(in.id(), in.optionalString(FidelityCodec.MAX_ID_BYTES));
      case 19:
        return new FxFrame.ClientState(in.id(), args(in));
      case 20:
        return new FxFrame.Glint(in.i32(), in.u8(), in.f32(), in.f32(), in.i32());
      case 21:
        return new FxFrame.Nameplate(in.i32(), in.optionalString(FidelityCodec.MAX_TEXT_BYTES), in.i32());
      case 22:
        return entityTween(in);
      default:
        throw new ClientProtocolException("unknown fx opcode " + opcode);
    }
  }

  private static FxFrame.FlyIn flyIn(FidelityCodec.Reader in) throws ClientProtocolException {
    Id item = in.id();
    int count = in.i32();
    Vec3 from = in.vec3();
    Vec3 to = in.vec3();
    int toEntityId = in.i32();
    int travelTicks = in.i32();
    double arc = in.f64();
    Id arriveSound = in.optionalId();
    int experience = in.i32();
    int end = in.u8();
    int orientation = in.u8();
    if (end >= FlyInSpec.FlightEnd.values().length || orientation >= FlyInSpec.Orientation.values().length) {
      throw new ClientProtocolException("unknown fly-in end " + end + "/" + orientation);
    }
    return new FxFrame.FlyIn(item, count, from, to, toEntityId, travelTicks, arc, arriveSound, experience,
        FlyInSpec.FlightEnd.values()[end], FlyInSpec.Orientation.values()[orientation]);
  }

  private static LayerLook look(FidelityCodec.Reader in) throws ClientProtocolException {
    int kind = in.u8();
    int anchor = in.u8();
    if (kind >= LayerLook.Kind.values().length || anchor >= LayerLook.Anchor.values().length) {
      throw new ClientProtocolException("unknown layer look " + kind + "/" + anchor);
    }
    return new LayerLook(LayerLook.Kind.values()[kind], LayerLook.Anchor.values()[anchor], in.optionalId(), in.i32(),
        in.bool());
  }

  private static FxFrame.EnchantClues enchantClues(FidelityCodec.Reader in) throws ClientProtocolException {
    int slot = in.u8();
    int count = in.u8();
    List<Id> enchantments = new ArrayList<>(count);
    List<Integer> levels = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      enchantments.add(in.id());
      levels.add(in.i32());
    }
    int iconCount = in.u8();
    if (iconCount != 0 && iconCount != count) {
      throw new ClientProtocolException("one icon slot per clue");
    }
    List<Id> icons = new ArrayList<>(iconCount);
    for (int index = 0; index < iconCount; index++) {
      icons.add(in.optionalId());
    }
    return new FxFrame.EnchantClues(slot, enchantments, levels, icons);
  }

  private static FxFrame.EntityTween entityTween(FidelityCodec.Reader in) throws ClientProtocolException {
    int entityId = in.i32();
    int count = in.u8();
    List<Float> scales = new ArrayList<>(count);
    for (int index = 0; index < count; index++) {
      scales.add(in.f32());
    }
    return new FxFrame.EntityTween(entityId, scales);
  }

  private static void args(FidelityCodec.Writer out, FxArgs args) {
    out.bytes(args.encode(), FidelityCodec.MAX_ARGS_BYTES);
  }

  private static FxArgs args(FidelityCodec.Reader in) throws ClientProtocolException {
    return FxArgs.decode(in.bytes(FidelityCodec.MAX_ARGS_BYTES));
  }

  private static void shape(FidelityCodec.Writer out, FxShape shape) {
    out.u8(shape.code());
    out.particle(shape.particle());
    if (shape instanceof FxShape.Point point) {
      out.i32(point.count());
      out.f64(point.ox());
      out.f64(point.oy());
      out.f64(point.oz());
      out.f64(point.spread());
      out.f64(point.speed());
    } else if (shape instanceof FxShape.Ring ring) {
      out.f64(ring.radius());
      out.i32(ring.points());
      out.f64(ring.yOffset());
    } else if (shape instanceof FxShape.Arc arc) {
      out.f64(arc.radius());
      out.i32(arc.points());
      out.f64(arc.yawRadians());
      out.f64(arc.spanRadians());
      out.f64(arc.yOffset());
    } else if (shape instanceof FxShape.Helix helix) {
      out.f64(helix.radius());
      out.f64(helix.height());
      out.i32(helix.points());
      out.f64(helix.phaseRadians());
    } else if (shape instanceof FxShape.Orbit orbit) {
      out.i32(orbit.arms());
      out.f64(orbit.radius());
      out.f64(orbit.angleRadians());
      out.f64(orbit.yOffset());
    } else if (shape instanceof FxShape.Line line) {
      out.f64(line.tx());
      out.f64(line.ty());
      out.f64(line.tz());
      out.i32(line.points());
    } else if (shape instanceof FxShape.Burst burst) {
      out.i32(burst.count());
      out.f64(burst.spread());
    } else if (shape instanceof FxShape.Column column) {
      out.i32(column.count());
      out.f64(column.height());
    } else if (shape instanceof FxShape.Dome dome) {
      out.f64(dome.radius());
      out.i32(dome.points());
    } else if (shape instanceof FxShape.Trail trail) {
      out.f64(trail.dirX());
      out.f64(trail.dirY());
      out.f64(trail.dirZ());
      out.f64(trail.length());
      out.i32(trail.points());
    }
  }

  private static FxShape shape(FidelityCodec.Reader in) throws ClientProtocolException {
    int code = in.u8();
    ParticleSpec particle = in.particle();
    switch (code) {
      case 1:
        return new FxShape.Point(particle, in.i32(), in.f64(), in.f64(), in.f64(), in.f64(), in.f64());
      case 2:
        return new FxShape.Ring(particle, in.f64(), in.i32(), in.f64());
      case 3:
        return new FxShape.Arc(particle, in.f64(), in.i32(), in.f64(), in.f64(), in.f64());
      case 4:
        return new FxShape.Helix(particle, in.f64(), in.f64(), in.i32(), in.f64());
      case 5:
        return new FxShape.Orbit(particle, in.i32(), in.f64(), in.f64(), in.f64());
      case 6:
        return new FxShape.Line(particle, in.f64(), in.f64(), in.f64(), in.i32());
      case 7:
        return new FxShape.Burst(particle, in.i32(), in.f64());
      case 8:
        return new FxShape.Column(particle, in.i32(), in.f64());
      case 9:
        return new FxShape.Dome(particle, in.f64(), in.i32());
      case 10:
        return new FxShape.Trail(particle, in.f64(), in.f64(), in.f64(), in.f64(), in.i32());
      default:
        throw new ClientProtocolException("unknown shape " + code);
    }
  }
}
