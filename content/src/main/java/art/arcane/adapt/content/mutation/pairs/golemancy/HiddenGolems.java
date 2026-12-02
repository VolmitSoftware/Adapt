package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;

/**
 * The invisible and silent flags golem pairs put on golems. The entity saves both flags, so each hidden golem carries a
 * stamp, and a golem that loads still stamped (saved by a crash or an unclean stop) is shown again.
 */
final class HiddenGolems {
  static final byte INVISIBLE = 1;
  static final byte SILENT = 2;
  private static final DataKey<Byte> STAMP = DataKey.adapt("golem_hidden", DataCodecs.BYTE);

  private HiddenGolems() {
  }

  static void hide(LivingRef body, byte flags) {
    Byte had = body.data().get(STAMP);
    body.data().set(STAMP, (byte) ((had == null ? 0 : had) | flags));
    if ((flags & INVISIBLE) != 0) {
      body.setInvisible(true);
    }
    if ((flags & SILENT) != 0) {
      body.setSilent(true);
    }
  }

  static void show(EntityRef body, byte flags) {
    Byte had = body.data().get(STAMP);
    int left = (had == null ? 0 : had) & ~flags;
    if (left == 0) {
      body.data().remove(STAMP);
    } else {
      body.data().set(STAMP, (byte) left);
    }
    if ((flags & INVISIBLE) != 0 && body instanceof LivingRef living) {
      living.setInvisible(false);
    }
    if ((flags & SILENT) != 0) {
      body.setSilent(false);
    }
  }

  /** Shows a golem that was saved while hidden. */
  static void restore(EntityRef entity) {
    Byte had = entity.data().get(STAMP);
    if (had != null) {
      show(entity, had);
    }
  }
}
