package art.arcane.adapt.content.adaptation.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** The display stand-ins Discovery's cues show plain viewers, hidden from clients that draw the cue themselves. */
public final class DiscoveryRigs {
  private static final double REACH = 32D;
  private static final Vec3 CENTRE = new Vec3(0.5D, 0.5D, 0.5D);

  private DiscoveryRigs() {
  }

  /**
   * Small slips of {@code block} at {@code scale} that fly from each of {@code starts} to the matching {@code ends}
   * over {@code flight} ticks, hold {@code hold} ticks and are gone. Points are offsets from {@code anchor}.
   */
  public static void fly(ContentComponent owner, Loc anchor, Id block, Vec3 scale, List<Vec3> starts, List<Vec3> ends,
                         int flight, int hold, @Nullable PlayerRef cause) {
    if (Declarations.registered() || anchor == null || anchor.world() == null || starts.size() != ends.size()) {
      return;
    }
    int life = flight + hold + 2;
    DisplayRig rig = DisplayRig.open(owner, anchor, REACH, life + 2, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    for (int index = 0; index < starts.size(); index++) {
      Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) (index * 1.3D));
      BlockDisplayRef part = rig.block(block, DisplayRig.pinned(starts.get(index), turn, scale, CENTRE), null);
      if (part == null) {
        continue;
      }
      Transform end = DisplayRig.pinned(ends.get(index), turn, scale, CENTRE);
      rig.later(1, () -> rig.pose(part, end, flight));
    }
    rig.reveal();
    rig.later(life, rig::close);
  }

  /** {@code item} at {@code at}, an offset from {@code anchor}, turned to {@code to} over {@code turn} ticks and gone after {@code life}. */
  public static void tip(ContentComponent owner, Loc anchor, ItemRef item, Vec3 at, double size, Quat from, Quat to,
                         int turn, int life, @Nullable PlayerRef cause) {
    if (Declarations.registered() || anchor == null || anchor.world() == null) {
      return;
    }
    DisplayRig rig = DisplayRig.open(owner, anchor, REACH, life + 2, FxKind.AESTHETIC, cause, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    Vec3 scale = new Vec3(size, size, size);
    ItemDisplayRef part = rig.item(item, new Transform(at, from, scale, Quat.IDENTITY), Billboard.FIXED, null);
    rig.reveal();
    if (part != null) {
      rig.later(1, () -> rig.pose(part, new Transform(at, to, scale, Quat.IDENTITY), turn));
    }
    rig.later(life, rig::close);
  }

  /** {@code count} fragments of {@code block} at {@code (x, y, z)} from the emitter's anchor; none for an unknown block. */
  public static void crack(FxEmitter emitter, Id block, int count, double x, double y, double z, double spread) {
    BlockStateRef state = block == null ? null : AdaptApi.platform().host().items().blockState(block);
    if (state != null) {
      emitter.particle(Particles.blockCrack(state), count, x, y, z, spread, 0D);
    }
  }

  /** The block's own sound of {@code kind} (place, hit), named after its break sound; stone's when it has none. */
  public static Id blockSound(Id block, String kind) {
    BlockStateRef state = AdaptApi.platform().host().items().blockState(block);
    Id broken = state == null ? null : state.breakSound();
    if (broken == null || !broken.path().endsWith(".break")) {
      return Id.minecraft("block.stone." + kind);
    }
    String path = broken.path();
    return new Id(broken.namespace(), path.substring(0, path.length() - "break".length()) + kind);
  }
}
