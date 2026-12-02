package art.arcane.adapt.content.mutation.signature;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Display-part fallbacks for signature mutations whose cues draw on clients that play them. */
final class SignatureRigs {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final double REACH = 40D;

  private SignatureRigs() {
  }

  /** Four red corner brackets round {@code target}'s middle that close in and turn slowly while the shot is called. */
  static void reticle(ContentComponent owner, EntityRef target, int ticks, @Nullable PlayerRef cause) {
    Loc feet = target == null ? null : target.location();
    if (Declarations.registered() || feet == null || feet.world() == null) {
      return;
    }
    int life = Math.max(10, ticks);
    Loc mid = feet.add(0D, target.height() * 0.5D, 0D);
    double reach = Math.max(0.45D, target.width() * 0.5D + 0.3D);
    DisplayRig rig = DisplayRig.open(owner, mid, REACH, life + 10, FxKind.FUNCTIONAL, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Id bar = Id.minecraft("red_concrete");
    List<BlockDisplayRef> bars = new ArrayList<>(8);
    for (int index = 0; index < 8; index++) {
      BlockDisplayRef part = rig.block(bar, bracket(index, reach * 1.6D, 0D, 0.2D), LIT);
      if (part != null) {
        bars.add(part);
      }
    }
    rig.reveal();
    rig.later(2, () -> {
      for (int index = 0; index < bars.size(); index++) {
        rig.pose(bars.get(index), bracket(index, reach, Math.PI / 8D, 1D), 5);
      }
    });
    rig.later(Math.max(8, life - 5), () -> {
      for (int index = 0; index < bars.size(); index++) {
        rig.pose(bars.get(index), bracket(index, reach * 0.8D, Math.PI / 4D, 0.05D), 5);
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** Beads of blood that leave {@code from} one after another and fly into {@code to}. */
  static void bloodBeads(ContentComponent owner, Loc from, Loc to, @Nullable PlayerRef cause) {
    if (Declarations.registered() || from == null || to == null || from.world() == null) {
      return;
    }
    Vec3 span = to.position().subtract(from.position());
    double length = span.length();
    if (length < 0.2D || length > 32D) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, from, REACH + length, 24, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Id blood = Id.minecraft("redstone_block");
    for (int bead = 0; bead < 4; bead++) {
      double size = 0.11D - bead * 0.015D;
      BlockDisplayRef part = rig.block(blood, cube(Vec3.ZERO, size), null);
      if (part == null) {
        continue;
      }
      Vec3 arc = span.multiply(0.5D).add(0D, Math.min(0.6D, length * 0.15D), 0D);
      rig.later(2 + bead * 2, () -> rig.pose(part, cube(arc, size), 4));
      rig.later(6 + bead * 2, () -> rig.pose(part, cube(span, 0.01D), 4));
    }
    rig.reveal();
    rig.later(20, rig::close);
  }

  /** Puffs of ink that burst out round {@code center} and thin away as the wielder vanishes. */
  static void ink(ContentComponent owner, Loc center, double radius, int ticks, @Nullable PlayerRef cause) {
    if (Declarations.registered() || center == null || center.world() == null) {
      return;
    }
    int life = Math.max(10, ticks);
    DisplayRig rig = DisplayRig.open(owner, center, REACH, life + 10, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Id smoke = Id.minecraft("black_stained_glass");
    int puffs = 8;
    List<BlockDisplayRef> parts = new ArrayList<>(puffs);
    for (int index = 0; index < puffs; index++) {
      BlockDisplayRef part = rig.block(smoke, puff(index, puffs, 0.2D, 0.15D), null);
      if (part != null) {
        parts.add(part);
      }
    }
    rig.reveal();
    rig.later(1, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), puff(index, puffs, radius, 0.42D), 6);
      }
    });
    rig.later(7, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), puff(index, puffs, radius * 1.4D, 0.02D), Math.max(4, life - 7));
      }
    });
    rig.later(life + 2, rig::close);
  }

  /** Bar {@code index} of eight: two per corner, lying flat round the target {@code reach} out, turned by {@code spin}. */
  private static Transform bracket(int index, double reach, double spin, double size) {
    int corner = index / 2;
    double angle = spin + Math.PI / 4D + corner * Math.PI / 2D;
    Vec3 out = new Vec3(Math.cos(angle), 0D, Math.sin(angle));
    Vec3 along = new Vec3(-Math.sin(angle), 0D, Math.cos(angle));
    boolean first = index % 2 == 0;
    Vec3 leg = (first ? along : along.multiply(-1D)).add(out.multiply(-1D)).normalize();
    Vec3 at = out.multiply(reach).add(leg.multiply(0.12D * size));
    Vec3 x = leg;
    Vec3 z = x.cross(Vec3.UP).normalize();
    Quat rotation = DisplayRig.basis(x, Vec3.UP, z);
    return DisplayRig.pinned(at, rotation, new Vec3(Math.max(0.01D, 0.26D * size), 0.04D, 0.04D), CENTRE);
  }

  private static Transform cube(Vec3 at, double size) {
    return DisplayRig.pinned(at, Quat.axisAngle(0.3F, 1F, 0.2F, (float) (size * 9D)), new Vec3(size, size, size), CENTRE);
  }

  private static Transform puff(int index, int puffs, double radius, double size) {
    double angle = (Math.PI * 2D * index) / puffs;
    double rise = (index % 3) * 0.25D - 0.2D;
    Vec3 at = new Vec3(Math.cos(angle) * radius, rise, Math.sin(angle) * radius);
    return DisplayRig.pinned(at, Quat.axisAngle(0F, 1F, 0F, (float) (angle + size * 3D)), new Vec3(size, size, size), CENTRE);
  }
}
