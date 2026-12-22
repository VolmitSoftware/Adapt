package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** Plain-tier shapes and block-face masks shared by the Architect pair abilities. */
final class ArchitectPlain {
  /** Faces in the order of a cue's {@code faces} bit mask: up, down, north, south, east, west. */
  static final BlockFace[] FACES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST};
  /** Most braced blocks one brace_set cue carries: three arguments each, inside the cue's 32. */
  static final int MAX_BRACED = 8;
  private static final double PACK_REACH = 48D;
  private static final double GOLDEN = Math.PI * (3.0D - Math.sqrt(5.0D));

  private ArchitectPlain() {
  }

  /**
   * {@code count} particles laid flat in the plane facing {@code normal} round {@code centre} (from the anchor), spread
   * evenly between radius {@code inner} and {@code outer} and never off the plane.
   */
  static FxEmitter flat(FxEmitter fx, ParticleSpec spec, int count, Vec3 centre, Vec3 normal, double inner, double outer) {
    Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
    Vec3 a = Math.abs(n.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP;
    Vec3 u = n.cross(a).normalize();
    Vec3 v = n.cross(u).normalize();
    for (int i = 0; i < count; i++) {
      double radius = inner + ((outer - inner) * Math.sqrt((i + 0.5D) / count));
      double turn = i * GOLDEN;
      Vec3 at = centre.add(u.multiply(Math.cos(turn) * radius)).add(v.multiply(Math.sin(turn) * radius));
      fx.particle(spec, 1, at.x(), at.y(), at.z(), 0.0D, 0.0D);
    }
    return fx;
  }

  /**
   * Eight particles on the square of half-width {@code half} round {@code centre} in the plane facing {@code normal}:
   * its four corners and the middle of each side.
   */
  static FxEmitter square(FxEmitter fx, ParticleSpec spec, Vec3 centre, Vec3 normal, double half) {
    Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
    Vec3 a = Math.abs(n.y()) > 0.9D ? new Vec3(1.0D, 0.0D, 0.0D) : Vec3.UP;
    Vec3 u = n.cross(a).normalize();
    Vec3 v = n.cross(u).normalize();
    for (int du = -1; du <= 1; du++) {
      for (int dv = -1; dv <= 1; dv++) {
        if (du == 0 && dv == 0) {
          continue;
        }
        Vec3 at = centre.add(u.multiply(du * half)).add(v.multiply(dv * half));
        fx.particle(spec, 1, at.x(), at.y(), at.z(), 0.0D, 0.0D);
      }
    }
    return fx;
  }

  /** The axis-aligned unit vector nearest {@code direction}, or its reverse when {@code against}. */
  static Vec3 dominant(Vec3 direction, boolean against) {
    double ax = Math.abs(direction.x());
    double ay = Math.abs(direction.y());
    double az = Math.abs(direction.z());
    double flip = against ? -1D : 1D;
    if (ay >= ax && ay >= az) {
      return new Vec3(0D, direction.y() < 0D ? -flip : flip, 0D);
    }
    return ax >= az ? new Vec3(direction.x() < 0D ? -flip : flip, 0D, 0D) : new Vec3(0D, 0D, direction.z() < 0D ? -flip : flip);
  }

  /**
   * For pack viewers without cues: one baked {@code look} {@code size} blocks across at {@code at}, turned by
   * {@code tilt}, held {@code ticks} and faded out.
   */
  static void packCard(ContentComponent owner, Loc at, @Nullable PlayerRef cause, PackLook look, @Nullable Rgb tint,
                       double size, Quat tilt, int ticks) {
    if (!PackScene.viewerNear(at, PACK_REACH)) {
      return;
    }
    PackScene scene = PackScene.open(owner, at, PACK_REACH, ticks + 12, FxKind.AESTHETIC, cause, 1D);
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), tilt, 0D);
    scene.show();
    scene.later(Math.max(1, ticks), () -> scene.end(4, 1D));
  }

  /** The turn that lays an upright pack card, whose face looks along +z, flat against a surface facing {@code normal}. */
  static Quat cardFacing(Vec3 normal) {
    return facing(new Vec3(0D, 0D, 1D), normal);
  }

  /** The shortest turn that brings the unit direction {@code from} onto {@code normal}. */
  static Quat facing(Vec3 from, Vec3 normal) {
    Vec3 n = normal.lengthSquared() < 1.0E-6D ? Vec3.UP : normal.normalize();
    double dot = Math.max(-1D, Math.min(1D, from.dot(n)));
    if (dot > 0.9999D) {
      return Quat.IDENTITY;
    }
    if (dot < -0.9999D) {
      Vec3 side = Math.abs(from.y()) > 0.9D ? new Vec3(1D, 0D, 0D) : Vec3.UP;
      Vec3 axis = from.cross(side).normalize();
      return Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) Math.PI);
    }
    Vec3 axis = from.cross(n).normalize();
    return Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) Math.acos(dot));
  }

  /** The unit vector of {@code face}. */
  static Vec3 unit(BlockFace face) {
    return new Vec3(face.dx(), face.dy(), face.dz());
  }

  /** Bit mask, in {@link #FACES} order, of the faces of {@code block} that open onto a passable block. */
  static int openFaces(BlockRef block) {
    int mask = 0;
    for (int bit = 0; bit < FACES.length; bit++) {
      if (block.relative(FACES[bit]).isPassable()) {
        mask |= 1 << bit;
      }
    }
    return mask;
  }
}
