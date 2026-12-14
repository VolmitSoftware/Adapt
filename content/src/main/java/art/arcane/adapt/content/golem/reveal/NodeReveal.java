package art.arcane.adapt.content.golem.reveal;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Ease;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.RigTimeline;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.node.NodeKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A node icon coming into or going out of one viewer's sight. The icon entity is shared by every viewer, so the motion
 * is played on a copy only that viewer sees, handed over to the real icon where the two stand exactly alike. The copy
 * is on screen two ticks before the real icon is hidden, so no frame is empty.
 */
final class NodeReveal {
  static final int GROW = 6;
  static final int SHRINK = 4;
  static final int SWELL_UP = 2;
  static final int SWELL_BACK = 4;
  static final int MORPH = 4;
  static final int HANDOFF = 2;
  static final double SWELL = 1.25D;
  private static final double REACH = 48D;
  private static final double GONE = 0.001D;
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Map<String, RigTimeline> MOTIONS = new ConcurrentHashMap<>();

  private NodeReveal() {
  }

  /**
   * The icon grows in from nothing once the copy has reached the viewer; {@code shown} runs once it stands at full size,
   * to show the real icon. False when nothing plays.
   */
  static boolean grow(PlayerRef viewer, NodeKey key, ItemDisplayRef icon, Runnable shown) {
    Transform full = icon.transform();
    Copy copy = full == null ? null : open(viewer, key, icon, sized(full, GONE));
    if (copy == null) {
      return false;
    }
    RigTimeline motion = copy.motion();
    motion.track(copy.part()).scale(HANDOFF, scaled(full, GONE), Ease.LINEAR).scale(HANDOFF + GROW, full.scale(), Ease.OUT_BACK);
    motion.at(HANDOFF + GROW + 1, shown).length(HANDOFF + GROW + 1 + HANDOFF);
    motion.start();
    return true;
  }

  /** The icon shrinks away; {@code hide} runs once the copy covers it, to hide the real icon. False when nothing plays. */
  static boolean shrink(PlayerRef viewer, NodeKey key, ItemDisplayRef icon, Runnable hide) {
    Transform full = icon.transform();
    Copy copy = open(viewer, key, icon, full);
    if (copy == null) {
      return false;
    }
    RigTimeline motion = copy.motion();
    motion.track(copy.part()).scale(HANDOFF, full.scale(), Ease.LINEAR).scale(HANDOFF + SHRINK, scaled(full, GONE), Ease.IN_QUAD);
    motion.at(HANDOFF, hide);
    motion.start();
    return true;
  }

  /** The icon swells once and settles, as its node takes a change; the real icon hides under the copy meanwhile. */
  static void swell(PlayerRef viewer, NodeKey key, ItemDisplayRef icon, Runnable hide, Runnable show) {
    Transform full = icon.transform();
    Copy copy = open(viewer, key, icon, full);
    if (copy == null) {
      return;
    }
    RigTimeline motion = copy.motion();
    int peak = HANDOFF + SWELL_UP;
    int settled = peak + SWELL_BACK;
    motion.track(copy.part()).scale(HANDOFF, full.scale(), Ease.LINEAR).scale(peak, scaled(full, SWELL), Ease.OUT_QUAD)
        .scale(settled, full.scale(), Ease.OUT_BACK);
    motion.at(HANDOFF, hide).at(settled + 1, show).length(settled + 1 + HANDOFF);
    motion.start();
  }

  /**
   * The node's {@code from} display turns into its {@code to} display: the copy takes {@code from}'s place, which then
   * hides, and eases to {@code to}'s size and spot, where {@code to} shows. Growing overshoots a little and settles;
   * shrinking eases in and out. False when nothing plays.
   */
  static boolean morph(PlayerRef viewer, NodeKey key, ItemDisplayRef from, ItemDisplayRef to, Runnable hide, Runnable show) {
    Transform start = from.transform();
    Transform end = to.transform();
    Copy copy = end == null ? null : open(viewer, key, from, start);
    if (copy == null) {
      return false;
    }
    Ease ease = end.scale().x() > start.scale().x() ? Ease.OUT_BACK : Ease.IN_OUT_SINE;
    RigTimeline motion = copy.motion();
    motion.track(copy.part()).pose(HANDOFF, start, Ease.LINEAR).pose(HANDOFF + MORPH, end, ease);
    motion.at(HANDOFF, hide).at(HANDOFF + MORPH + 1, show).length(HANDOFF + MORPH + 1 + HANDOFF);
    motion.start();
    return true;
  }

  /** Stops whatever motion plays for this viewer and node. */
  static void stop(PlayerRef viewer, NodeKey key) {
    RigTimeline motion = MOTIONS.remove(id(viewer, key));
    if (motion != null) {
      motion.cancel();
    }
  }

  private record Copy(RigTimeline motion, ItemDisplayRef part) {
  }

  private static @Nullable Copy open(PlayerRef viewer, NodeKey key, ItemDisplayRef icon, Transform from) {
    stop(viewer, key);
    Adaptation<?> owner = GolemancyRuntime.protectionPolicy().orElse(null);
    ItemRef item = icon.isValid() ? icon.item() : null;
    if (owner == null || from == null || item == null || item.isEmpty() || !Engine.bridge().fx().displaysAllowed(FxKind.AESTHETIC)) {
      return null;
    }
    DisplayRig rig = DisplayRig.open(owner, icon.location(), REACH, GROW + SHRINK + SWELL_UP + SWELL_BACK + 20, FxKind.AESTHETIC,
        viewer, (PlayerRef player) -> player.uuid().equals(viewer.uuid()));
    ItemDisplayRef copy = rig == null ? null : rig.item(item, from, Billboard.FIXED, LIT);
    if (rig == null || copy == null) {
      if (rig != null) {
        rig.close();
      }
      return null;
    }
    if (icon.isGlowing()) {
      copy.setGlowColorOverride(icon.glowColorOverride());
      copy.setGlowing(true);
    }
    String id = id(viewer, key);
    RigTimeline motion = RigTimeline.on(rig, 1);
    MOTIONS.put(id, motion);
    motion.onFinish(() -> MOTIONS.remove(id, motion));
    return new Copy(motion, copy);
  }

  static Transform sized(Transform full, double size) {
    return new Transform(full.translation(), full.leftRotation(), scaled(full, size), full.rightRotation());
  }

  static Vec3 scaled(Transform full, double share) {
    return full.scale().multiply(share);
  }

  private static String id(PlayerRef viewer, NodeKey key) {
    return viewer.uuid() + "|" + key;
  }
}
