package art.arcane.adapt.api.fx;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.asset.Icon;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The display-entity forms of the progression cues, for clients that do not draw them. */
final class ProgressDisplays {
  private static final Brightness LIT = new Brightness(15, 15);
  private static final Id FALLBACK_ICON = Id.minecraft("enchanted_book");
  private static final double REACH = 48D;

  private static final int RING_ITEMS = 7;
  private static final int RING_TICKS = 24;
  private static final int RING_STEP = 2;
  private static final double RING_TURN = Math.toRadians(32D);
  private static final double RING_RADIUS = 0.8D;
  private static final double RING_ITEM = 0.38D;

  private static final int LEARN_STEP = 2;
  private static final int LEARN_TURN_STEPS = 8;
  private static final double LEARN_ITEM = 0.6D;

  private static final int DISCOVER_STEP = 5;
  private static final int DISCOVER_HOLD_STEPS = 5;
  private static final double DISCOVER_ITEM = 0.7D;

  private ProgressDisplays() {
  }

  /** Seven copies of the skill's icon in a ring at the feet that spins up past the head and shrinks away. */
  static void levelUp(ContentComponent owner, PlayerRef player) {
    Loc feet = player.location();
    DisplayRig rig = feet == null ? null : DisplayRig.open(owner, feet, REACH, RING_TICKS + 20, FxKind.AESTHETIC,
        player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ItemRef icon = icon(owner);
    List<ItemDisplayRef> ring = new ArrayList<>(RING_ITEMS);
    for (int index = 0; index < RING_ITEMS; index++) {
      ItemDisplayRef part = rig.item(icon, ringPose(index, 0D, 0.05D), Billboard.FIXED, LIT);
      if (part != null) {
        ring.add(part);
      }
    }
    rig.reveal();
    for (int tick = RING_STEP; tick <= RING_TICKS; tick += RING_STEP) {
      double progress = tick / (double) RING_TICKS;
      double size = progress < 0.2D ? RING_ITEM * (progress / 0.2D)
          : progress > 0.7D ? RING_ITEM * Math.max(0.02D, (1D - progress) / 0.3D) : RING_ITEM;
      rig.later(tick, () -> {
        for (int index = 0; index < ring.size(); index++) {
          rig.pose(ring.get(index), ringPose(index, progress, size), RING_STEP);
        }
      });
    }
    rig.later(RING_TICKS + RING_STEP + 1, rig::close);
  }

  /** The adaptation's icon rising in front of the player, turning once and scaling out. */
  static void learn(ContentComponent owner, PlayerRef player) {
    Loc feet = player.location();
    if (feet == null) {
      return;
    }
    Vec3 facing = feet.direction().withY(0D);
    facing = facing.lengthSquared() < 1.0E-4D ? new Vec3(0D, 0D, 1D) : facing.normalize();
    Loc front = feet.add(facing.x() * 1.7D, 0.9D, facing.z() * 1.7D);
    int total = (LEARN_TURN_STEPS + 3) * LEARN_STEP;
    DisplayRig rig = DisplayRig.open(owner, front, REACH, total + 20, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    float yaw = (float) Math.atan2(-facing.x(), -facing.z());
    ItemDisplayRef shown = rig.item(icon(owner), spin(Vec3.ZERO, yaw, 0.02D), Billboard.FIXED, LIT);
    if (shown == null) {
      rig.close();
      return;
    }
    rig.reveal();
    for (int step = 1; step <= LEARN_TURN_STEPS; step++) {
      double turn = (Math.PI * 2D * step) / LEARN_TURN_STEPS;
      double lift = 0.4D * Math.min(1D, step / 4D);
      double size = step == 1 ? LEARN_ITEM * 0.6D : LEARN_ITEM;
      rig.later(step * LEARN_STEP, () -> rig.pose(shown, spin(new Vec3(0D, lift, 0D), (float) (yaw + turn), size), LEARN_STEP));
    }
    int out = (LEARN_TURN_STEPS + 1) * LEARN_STEP;
    rig.later(out, () -> rig.pose(shown, spin(new Vec3(0D, 0.55D, 0D), yaw, 0.02D), LEARN_STEP * 2));
    rig.later(out + (LEARN_STEP * 2) + 1, rig::close);
  }

  /** The found thing floating at {@code at}, turning slowly, then shrinking away. */
  static void discover(ContentComponent owner, PlayerRef player, Loc at, @Nullable ItemRef found) {
    if (found == null || found.isEmpty()) {
      return;
    }
    int total = (DISCOVER_HOLD_STEPS + 2) * DISCOVER_STEP;
    DisplayRig rig = DisplayRig.open(owner, at, REACH, total + 20, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    ItemDisplayRef shown = rig.item(found, spin(Vec3.ZERO, 0F, 0.02D), Billboard.FIXED, LIT);
    if (shown == null) {
      rig.close();
      return;
    }
    rig.reveal();
    for (int step = 1; step <= DISCOVER_HOLD_STEPS; step++) {
      float turn = (float) Math.toRadians(40D * step);
      double lift = 0.12D * step;
      rig.later(step * DISCOVER_STEP, () -> rig.pose(shown, spin(new Vec3(0D, lift, 0D), turn, DISCOVER_ITEM), DISCOVER_STEP));
    }
    int out = (DISCOVER_HOLD_STEPS + 1) * DISCOVER_STEP;
    rig.later(out, () -> rig.pose(shown, spin(new Vec3(0D, 0.12D * (DISCOVER_HOLD_STEPS + 1), 0D),
        (float) Math.toRadians(40D * (DISCOVER_HOLD_STEPS + 1)), 0.02D), DISCOVER_STEP));
    rig.later(out + DISCOVER_STEP + 1, rig::close);
  }

  /** Ring slot {@code index} at {@code progress} of the rise: higher, tighter and further round as it goes. */
  private static Transform ringPose(int index, double progress, double size) {
    double eased = 1D - Math.pow(1D - progress, 2D);
    double angle = ((Math.PI * 2D * index) / RING_ITEMS) + (RING_TURN * (progress * RING_TICKS / RING_STEP));
    double radius = RING_RADIUS * (1D - (0.45D * progress));
    Vec3 at = new Vec3(Math.cos(angle) * radius, 0.15D + (2.2D * eased), Math.sin(angle) * radius);
    return spin(at, (float) (-angle + (Math.PI / 2D)), size);
  }

  private static Transform spin(Vec3 at, float yaw, double size) {
    return new Transform(at, Quat.axisAngle(0F, 1F, 0F, yaw), new Vec3(size, size, size), Quat.IDENTITY);
  }

  private static ItemRef icon(ContentComponent owner) {
    Icon icon = owner instanceof Adaptation<?> adaptation ? adaptation.getIcon()
        : owner instanceof Skill<?> skill ? skill.getIcon() : null;
    Id type = icon == null || icon.item() == null ? FALLBACK_ICON : icon.item();
    ItemRef item = create(type);
    if (item == null) {
      item = create(FALLBACK_ICON);
    }
    if (item != null && icon != null) {
      icon.itemModel().ifPresent(item::setItemModel);
    }
    return item;
  }

  static @Nullable ItemRef create(Id type) {
    try {
      ItemRef item = AdaptApi.platform().host().items().create(type, 1);
      return item == null || item.isEmpty() ? null : item;
    } catch (RuntimeException error) {
      return null;
    }
  }
}
