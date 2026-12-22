package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The Mastery of Rift Blink, Pearl Rebound, Anti-Levitation and Rift Resistance: sneaking while a thrown pearl flies
 * lands you where it is, and every rift teleport gives a short Resistance.
 */
public final class Blinkstrider {
  public static final Id ID = Id.adapt("rift/blinkstrider");
  public static final List<Id> MEMBERS = List.of(RiftBlink.ID, RiftPearlRebound.ID, RiftDescent.ID, RiftResist.ID);
  private static final Id ENDER_PEARL = Id.minecraft("ender_pearl");
  private static final int SHARD_TICKS = 6;
  private static final double SHARD_DROP = 0.5D;
  private static final double SHARD_SCALE = 0.2D;

  private Blinkstrider() {
  }

  /** Keeps track of a plain pearl {@code p} just threw, so a sneak can arrive at it. */
  static void thrown(RiftPearlRebound rebound, PlayerRef p, ProjectileRef pearl) {
    if (rebound.mastery(p, ID)) {
      RiftPearlBounce.flying(p.uuid(), pearl);
    }
  }

  /** Lands {@code p} where their pearl in the air is now, ending its flight. */
  static void arrive(RiftPearlRebound rebound, PlayerRef p) {
    if (!rebound.mastery(p, ID)) {
      return;
    }
    EntityRef pearl = RiftPearlBounce.takeFlying(p.uuid());
    if (pearl == null || !pearl.location().sameWorld(p.location())) {
      return;
    }
    Loc arrival = pearl.location().withRotation(p.location().yaw(), p.location().pitch());
    shatter(rebound, p, p.location(), pearl.location());
    pearl.remove();
    RiftPearlBounce.arrive(p, arrival);
  }

  /** A blink slit where {@code p} stood and another behind them at the pearl, which breaks into falling shards. */
  private static void shatter(ContentComponent owner, PlayerRef p, Loc origin, Loc pearl) {
    Fx.cue(owner, origin, new FxCue(RiftCues.BLINKSTRIDER, RiftCues.path(origin, pearl)), FxPriority.TRANSITION,
        FxKind.FUNCTIONAL, p, (FxEmitter fx) -> {
          fx.particle(Particles.REVERSE_PORTAL, 6, 0D, 1.0D, 0D, 0.3D, 0.05D)
              .particle(Particles.PORTAL, 6, pearl.x() - origin.x(), pearl.y() - origin.y() + 0.5D, pearl.z() - origin.z(),
                  0.3D, 0.05D)
              .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.2F)
              .sound(Sounds.ENTITY_ENDER_EYE_DEATH, 0.4F, 1.3F);
          shardRig(owner, p, pearl);
        });
  }

  /** For viewers without cues: three small pearls drop half a block from the pearl's spot and are gone. */
  private static void shardRig(ContentComponent owner, PlayerRef p, Loc pearl) {
    DisplayRig rig = DisplayRig.open(owner, pearl, 32D, SHARD_TICKS + 10, FxKind.AESTHETIC, p, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ItemRef item = AdaptApi.platform().host().items().create(ENDER_PEARL, 1);
    List<DisplayRef> parts = new ArrayList<>();
    List<Vec3> offsets = List.of(new Vec3(0.12D, 0D, 0D), new Vec3(-0.08D, 0.05D, 0.1D), new Vec3(-0.04D, -0.04D, -0.12D));
    for (Vec3 offset : offsets) {
      DisplayRef part = rig.item(item, shard(offset), Billboard.CENTER, null);
      if (part != null) {
        parts.add(part);
      }
    }
    rig.reveal();
    rig.later(1, () -> {
      for (int index = 0; index < parts.size(); index++) {
        rig.pose(parts.get(index), shard(offsets.get(index).add(0D, -SHARD_DROP, 0D)), SHARD_TICKS);
      }
    });
    rig.later(SHARD_TICKS + 2, rig::close);
  }

  private static Transform shard(Vec3 at) {
    return new Transform(at, Quat.IDENTITY, new Vec3(SHARD_SCALE, SHARD_SCALE, SHARD_SCALE), Quat.IDENTITY);
  }
}
