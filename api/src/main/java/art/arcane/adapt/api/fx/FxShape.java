package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.fx.ParticleSpec;
import org.jetbrains.annotations.ApiStatus;

/**
 * One {@link FxEmitter} shape as a value, so it reaches a capable client as a single frame and is expanded there.
 * Offsets are relative to the emitter's anchor. {@link #code()} is the wire code and never changes for a shape.
 */
@ApiStatus.Experimental
public sealed interface FxShape {
  ParticleSpec particle();

  int code();

  record Point(ParticleSpec particle, int count, double ox, double oy, double oz, double spread, double speed)
      implements FxShape {
    @Override
    public int code() {
      return 1;
    }
  }

  record Ring(ParticleSpec particle, double radius, int points, double yOffset) implements FxShape {
    @Override
    public int code() {
      return 2;
    }
  }

  record Arc(ParticleSpec particle, double radius, int points, double yawRadians, double spanRadians, double yOffset)
      implements FxShape {
    @Override
    public int code() {
      return 3;
    }
  }

  record Helix(ParticleSpec particle, double radius, double height, int points, double phaseRadians)
      implements FxShape {
    @Override
    public int code() {
      return 4;
    }
  }

  record Orbit(ParticleSpec particle, int arms, double radius, double angleRadians, double yOffset)
      implements FxShape {
    @Override
    public int code() {
      return 5;
    }
  }

  record Line(ParticleSpec particle, double tx, double ty, double tz, int points) implements FxShape {
    @Override
    public int code() {
      return 6;
    }
  }

  record Burst(ParticleSpec particle, int count, double spread) implements FxShape {
    @Override
    public int code() {
      return 7;
    }
  }

  record Column(ParticleSpec particle, int count, double height) implements FxShape {
    @Override
    public int code() {
      return 8;
    }
  }

  record Dome(ParticleSpec particle, double radius, int points) implements FxShape {
    @Override
    public int code() {
      return 9;
    }
  }

  record Trail(ParticleSpec particle, double dirX, double dirY, double dirZ, double length, int points)
      implements FxShape {
    @Override
    public int code() {
      return 10;
    }
  }
}
