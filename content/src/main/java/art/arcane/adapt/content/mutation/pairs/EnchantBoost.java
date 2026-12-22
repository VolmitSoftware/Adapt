package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Vanilla Java enchantment math on levels computed per hit. Nothing is written to items: an ability that raises a
 * level past the item's own works out the bonus here for the one hit.
 */
public final class EnchantBoost {
  /** Past-cap levels never apply against or for other players. */
  public static final int PLAYER_EXTRA_CAP = 0;

  public static final Id SHARPNESS = Id.minecraft("sharpness");
  public static final Id SMITE = Id.minecraft("smite");
  public static final Id BANE_OF_ARTHROPODS = Id.minecraft("bane_of_arthropods");
  public static final Id IMPALING = Id.minecraft("impaling");
  public static final Id POWER = Id.minecraft("power");
  public static final Id DENSITY = Id.minecraft("density");
  public static final Id BREACH = Id.minecraft("breach");
  public static final Id PROTECTION = Id.minecraft("protection");
  public static final Id FIRE_PROTECTION = Id.minecraft("fire_protection");
  public static final Id BLAST_PROTECTION = Id.minecraft("blast_protection");
  public static final Id PROJECTILE_PROTECTION = Id.minecraft("projectile_protection");
  public static final Id FEATHER_FALLING = Id.minecraft("feather_falling");

  private static final double EPF_STEP = 0.04D;
  private static final int EPF_CAP = 20;
  private static final Set<Id> NOT_BOOSTED = Set.of(Id.minecraft("fortune"), Id.minecraft("looting"),
      Id.minecraft("luck_of_the_sea"), Id.minecraft("silk_touch"), Id.minecraft("mending"), Id.minecraft("unbreaking"),
      Id.minecraft("binding_curse"), Id.minecraft("vanishing_curse"));
  private static final Set<Id> ARTHROPODS = Set.of(Id.minecraft("spider"), Id.minecraft("cave_spider"),
      Id.minecraft("bee"), Id.minecraft("silverfish"), Id.minecraft("endermite"));
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET);
  private static final Set<DamageCause> UNPROTECTED = EnumSet.of(DamageCause.KILL, DamageCause.VOID,
      DamageCause.STARVATION, DamageCause.SUICIDE, DamageCause.WORLD_BORDER, DamageCause.SONIC_BOOM);
  private static final Set<DamageCause> FIRE = EnumSet.of(DamageCause.FIRE, DamageCause.FIRE_TICK, DamageCause.LAVA,
      DamageCause.HOT_FLOOR, DamageCause.CAMPFIRE);
  private static final Set<DamageCause> BLAST = EnumSet.of(DamageCause.BLOCK_EXPLOSION, DamageCause.ENTITY_EXPLOSION);

  private EnchantBoost() {
  }

  /**
   * The item's level of {@code enchantment} raised by {@code delta} and held at {@code cap}; 0 when the item does not
   * have it. Never below the item's own level.
   */
  public static int virtualLevel(ItemRef item, Id enchantment, int delta, int cap) {
    if (item == null || item.isEmpty() || enchantment == null) {
      return 0;
    }
    return boosted(item.enchantmentLevel(enchantment), delta, cap);
  }

  /**
   * Every combat enchantment of the item, and of {@code book}'s stored enchantments where the book's level is higher,
   * each raised by {@code delta} and held at {@code cap}. Loot, repair and curse enchantments are left out.
   */
  public static Map<Id, Integer> virtualLevels(ItemRef item, int delta, int cap, @Nullable ItemRef book) {
    Map<Id, Integer> base = new HashMap<>();
    if (item != null && !item.isEmpty()) {
      base.putAll(item.enchantments());
    }
    if (book != null && !book.isEmpty()) {
      for (Map.Entry<Id, Integer> stored : book.storedEnchantments().entrySet()) {
        base.merge(stored.getKey(), stored.getValue(), Math::max);
      }
    }
    Map<Id, Integer> levels = new HashMap<>();
    for (Map.Entry<Id, Integer> entry : base.entrySet()) {
      if (NOT_BOOSTED.contains(entry.getKey())) {
        continue;
      }
      int level = boosted(entry.getValue(), delta, cap);
      if (level > 0) {
        levels.put(entry.getKey(), level);
      }
    }
    return Map.copyOf(levels);
  }

  /**
   * Extra damage the levels deal to {@code target}: Sharpness 0.5L + 0.5, Smite 2.5L on undead, Bane of Arthropods
   * 2.5L on arthropods, Impaling 2.5L on aquatic or wet targets, Power 25% of the arrow's damage per level. Against a
   * player only the single highest of these counts. Density and Breach need the fall and the armor: see
   * {@link #densityBonus} and {@link #breachShare}.
   */
  public static double damageBonus(Map<Id, Integer> levels, LivingRef target, @Nullable ProjectileRef arrow,
                                   boolean againstPlayer) {
    if (levels == null || levels.isEmpty() || target == null) {
      return 0.0D;
    }
    double[] parts = {
        sharpness(level(levels, SHARPNESS)),
        target.has(EntityTrait.UNDEAD) ? 2.5D * level(levels, SMITE) : 0.0D,
        arthropod(target) ? 2.5D * level(levels, BANE_OF_ARTHROPODS) : 0.0D,
        aquatic(target) ? 2.5D * level(levels, IMPALING) : 0.0D,
        arrow == null ? 0.0D : arrow.damage() * 0.25D * level(levels, POWER)
    };
    double total = 0.0D;
    double highest = 0.0D;
    for (double part : parts) {
      total += part;
      highest = Math.max(highest, part);
    }
    return againstPlayer ? highest : total;
  }

  /** The weapon's own enchantments against {@code target}; a player target takes the highest one only. */
  public static double damageBonus(ItemRef weapon, LivingRef target) {
    if (weapon == null || weapon.isEmpty()) {
      return 0.0D;
    }
    return damageBonus(weapon.enchantments(), target, null, target instanceof PlayerRef);
  }

  /** Density's extra mace damage: 0.5 per level per block fallen. */
  public static double densityBonus(int level, double fallenBlocks) {
    return level <= 0 || fallenBlocks <= 0.0D ? 0.0D : 0.5D * level * fallenBlocks;
  }

  /** Share of the target's armor Breach ignores: 15% per level, at most all of it. */
  public static double breachShare(int level) {
    return level <= 0 ? 0.0D : Math.min(1.0D, 0.15D * level);
  }

  /**
   * Factor for the hit's base damage when the wearer's armor had {@code extraLevels} more protection enchantments:
   * {@code (1 - min(20, epf + extra) x 0.04) / (1 - min(20, epf) x 0.04)}, counting only the protection types this
   * hit's cause meets and holding the extra EPF at {@code maxExtraEpf} (2 against player attackers). 1 when nothing
   * applies.
   */
  public static double protectionScale(PlayerRef wearer, Map<Id, Integer> extraLevels, EntityDamageEvent e,
                                       int maxExtraEpf) {
    if (wearer == null || e == null || UNPROTECTED.contains(e.cause())) {
      return 1.0D;
    }
    int epf = 0;
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = wearer.equipment(slot);
      if (piece != null && !piece.isEmpty()) {
        epf += epf(piece.enchantments(), e.cause());
      }
    }
    int extra = extraLevels == null ? 0 : Math.min(Math.max(0, maxExtraEpf), epf(extraLevels, e.cause()));
    if (extra <= 0) {
      return 1.0D;
    }
    double before = 1.0D - Math.min(EPF_CAP, epf) * EPF_STEP;
    double after = 1.0D - Math.min(EPF_CAP, epf + extra) * EPF_STEP;
    return before <= 0.0D ? 1.0D : after / before;
  }

  private static int epf(Map<Id, Integer> levels, DamageCause cause) {
    int epf = level(levels, PROTECTION);
    if (FIRE.contains(cause)) {
      epf += 2 * level(levels, FIRE_PROTECTION);
    }
    if (BLAST.contains(cause)) {
      epf += 2 * level(levels, BLAST_PROTECTION);
    }
    if (cause == DamageCause.PROJECTILE) {
      epf += 2 * level(levels, PROJECTILE_PROTECTION);
    }
    if (cause == DamageCause.FALL) {
      epf += 3 * level(levels, FEATHER_FALLING);
    }
    return epf;
  }

  private static int boosted(int level, int delta, int cap) {
    if (level <= 0) {
      return 0;
    }
    return Math.max(level, Math.min(cap, level + Math.max(0, delta)));
  }

  private static int level(Map<Id, Integer> levels, Id enchantment) {
    Integer level = levels.get(enchantment);
    return level == null ? 0 : Math.max(0, level);
  }

  private static double sharpness(int level) {
    return level <= 0 ? 0.0D : 0.5D * level + 0.5D;
  }

  private static boolean arthropod(LivingRef target) {
    return target.has(EntityTrait.SPIDER) || ARTHROPODS.contains(target.type());
  }

  private static boolean aquatic(LivingRef target) {
    return target.has(EntityTrait.WATER_MOB) || target.has(EntityTrait.FISH) || target.isInWater();
  }
}
