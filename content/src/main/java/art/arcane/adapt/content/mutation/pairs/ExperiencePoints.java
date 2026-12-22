package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Experience points on the vanilla level curve, taken from or given to a player. */
public final class ExperiencePoints {
  private static final Id MENDING = Id.minecraft("mending");
  private static final List<EquipmentSlot> MENDING_SLOTS = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND,
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private static final int DURABILITY_PER_POINT = 2;

  private ExperiencePoints() {
  }

  /** Takes up to {@code points} from the player's level and bar; returns the points actually taken. */
  public static int take(PlayerRef player, int points) {
    if (player == null || points <= 0) {
      return 0;
    }
    int held = held(player);
    int taken = Math.min(points, held);
    if (taken > 0) {
      set(player, held - taken);
    }
    return taken;
  }

  /**
   * Repairs damaged Mending items the player holds or wears the way an orb does, 2 durability per point, then gives
   * what is left as experience. Returns the points left after repairs.
   */
  public static int giveMending(PlayerRef player, int points) {
    if (player == null || points <= 0) {
      return 0;
    }
    int left = points;
    for (EquipmentSlot slot : MENDING_SLOTS) {
      if (left <= 0) {
        break;
      }
      ItemRef item = player.equipment(slot);
      if (item == null || item.isEmpty() || item.damage() <= 0 || item.enchantmentLevel(MENDING) <= 0) {
        continue;
      }
      int repaired = Math.min(item.damage(), left * DURABILITY_PER_POINT);
      item.setDamage(item.damage() - repaired);
      player.setEquipment(slot, item);
      left -= (repaired + DURABILITY_PER_POINT - 1) / DURABILITY_PER_POINT;
    }
    if (left > 0) {
      player.giveExp(left);
    }
    return left;
  }

  /** Points needed to go from {@code level} to the next one. */
  public static int pointsToNext(int level) {
    if (level >= 30) {
      return 112 + (level - 30) * 9;
    }
    if (level >= 15) {
      return 37 + (level - 15) * 5;
    }
    return 7 + level * 2;
  }

  /** Points from zero to the start of {@code level}. */
  public static int pointsAt(int level) {
    long total = 0L;
    for (int step = 0; step < Math.max(0, level); step++) {
      total += pointsToNext(step);
    }
    return (int) Math.min(Integer.MAX_VALUE, total);
  }

  private static int held(PlayerRef player) {
    int level = Math.max(0, player.level());
    float progress = Math.max(0.0F, Math.min(1.0F, player.expProgress()));
    return pointsAt(level) + Math.round(progress * pointsToNext(level));
  }

  private static void set(PlayerRef player, int total) {
    int level = 0;
    int remaining = Math.max(0, total);
    while (remaining >= pointsToNext(level)) {
      remaining -= pointsToNext(level);
      level++;
    }
    player.setLevel(level);
    player.setExpProgress((float) remaining / pointsToNext(level));
  }
}
