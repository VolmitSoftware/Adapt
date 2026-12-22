package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;

/** The instant a creature stops. Coordinates are tenths of a block across, above and along the hit. */
@ApiStatus.Experimental
public enum ChronosBind {
  // A loose thread catches under the heel and whips upright.
  TOUCH(8, 0xCEBAF6, Sounds.BLOCK_TRIPWIRE_ATTACH, .78F, .38F,
      -10,1,-3, -6,2,-5, -4,1,-6, -5,5,-5, -7,6,-3, -6,8,0),
  // The jab runs down the flank and pins the last inch of the stride to the ground.
  LONG_TOUCH(5, 0xFFDA83, Sounds.BLOCK_LODESTONE_PLACE, 1.34F, .38F,
      3,10,-18, 5,7,-10, 6,4,-5, 6,1,-1, 8,2,1),
  // A burr springs from the ground and folds back over the hock.
  ROOTED_PREY(9, SkillMaterial.CHRONOS_BRASS.packed(), Sounds.BLOCK_BONE_BLOCK_PLACE, .8F, .5F,
      8,0,3, 7,4,2, 9,6,-1, 8,8,-4, 5,6,-6, 4,3,-6),
  // After the fall, a low splash of displaced time slides out to one side.
  ROOTED_LAUNCH(7, 0xE9C4A1, Sounds.BLOCK_SAND_BREAK, .73F, .38F,
      1,11,-5, 1,3,-6, 3,1,-7, 7,1,-6, 11,4,-5, 15,2,-2),
  // A taut line plucks sideways, recoils and goes slack at the point of impact.
  SLOWING_PIN(6, 0x95E2F3, Sounds.BLOCK_TRIPWIRE_DETACH, 1.45F, .38F,
      -8,6,-14, -4,7,-7, -3,7,-6, -7,6,-9, -6,3,-7, -4,3,-6),
  // The deflected blow skips off the guard and drags down the attacker's arm.
  SLOWED_PARRY(7, 0xE1E8FF, Sounds.BLOCK_AMETHYST_CLUSTER_HIT, .64F, .38F,
      9,10,-9, 3,12,-6, -5,11,-6, -7,7,-4, -6,4,-1),
  // A second, sunken stroke follows the shade's strike.
  ECHO(8, 0x957BAB, Sounds.BLOCK_SOUL_SAND_STEP, .68F, .38F,
      -8,14,-2, -6,12,-5, 1,8,-6, 7,7,-5, 8,5,-2, 5,2,2),
  // Sand pours up from the feet, hesitates, then runs back down.
  BOTTLE(10, 0xFFDB90, Sounds.BLOCK_SAND_STEP, 1.42F, .38F,
      1,1,-6, 5,4,-6, 6,10,-4, 4,13,-5, 2,11,-6, 3,6,-7, 1,3,-8);

  private final ProgressMagic.Flight flight;
  public final int tint;
  public final Id sound;
  public final float pitch;
  public final float volume;

  ChronosBind(int ticks, int tint, Id sound, float pitch, float volume, int... knots) {
    var path = new ArrayList<Vec3>();
    for (int i = 0; i < knots.length; i += 3) {
      path.add(new Vec3(knots[i], knots[i + 1], knots[i + 2]).multiply(.1));
    }
    this.flight = new ProgressMagic.Flight(0, ticks, .075, false, path);
    this.tint = tint;
    this.sound = sound;
    this.pitch = pitch;
    this.volume = volume;
  }

  public static ChronosBind read(FxArgs args) {
    String name = args.text("bind", "");
    for (ChronosBind bind : values()) {
      if (bind.name().equals(name)) {
        return bind;
      }
    }
    return TOUCH;
  }

  public int ticks() {
    return flight.end();
  }

  /** Keep the thread just outside the body, even when a mob is wider than a player. */
  public Vec3 point(Vec3 forward, double width, double tick) {
    Vec3 v = flight.point(tick);
    double scale = Math.min(2.6, Math.max(.68, width + .24));
    return new Vec3(-forward.z() * v.x() + forward.x() * v.z(), v.y(),
        forward.x() * v.x() + forward.z() * v.z()).multiply(scale);
  }
}
