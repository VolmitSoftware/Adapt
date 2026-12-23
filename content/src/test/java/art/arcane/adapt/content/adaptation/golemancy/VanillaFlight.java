package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.platform.value.Vec3;

/** A body in flight as the game moves it: the whole velocity first, then gravity and drag. */
public record VanillaFlight(Vec3 position, Vec3 velocity, boolean onGround) {
  private static final double GROUND_FRICTION = 0.6D;

  /** One server tick over flat ground at {@code floor}. */
  public VanillaFlight tick(double floor) {
    double drag = 0.91D * (onGround ? GROUND_FRICTION : 1D);
    Vec3 moved = position.add(velocity);
    boolean lands = velocity.y() <= 0D && moved.y() <= floor;
    double fall = lands ? 0D : velocity.y();
    return new VanillaFlight(lands ? moved.withY(floor) : moved,
        new Vec3(velocity.x() * drag, (fall - 0.08D) * 0.98D, velocity.z() * drag), lands);
  }

  /** Flies until the body stands on the ground at {@code floor}. */
  public VanillaFlight land(double floor) {
    VanillaFlight flight = tick(floor);
    for (int tick = 0; tick < 200 && !flight.onGround(); tick++) {
      flight = flight.tick(floor);
    }
    return flight;
  }
}
