package art.arcane.adapt.api.item;

import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.internal.EngineBridge;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ArmorStats;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Whether an item stack is armor, which slot it is for, and how armored an entity is, the same on every platform.
 * Adaptations that ask about armor and {@link ItemKinds} ask here.
 *
 * <p>An item is armor when the first of these rules answers: the operator's excluded list, the operator's extra list
 * (the main config's {@code armor} section), the vanilla and mod loader armor tags ({@link #slotTags}; the slotless
 * {@link #hintTags} count while the item's own equipment rule wears it in an armor slot), being worn in an armor slot
 * by its own equipment rule while adding armor or toughness there, adding armor or toughness in an armor slot through
 * its attribute modifiers, and last the vanilla helmets, chestplates, leggings and boots. Elytra, carved pumpkins and
 * heads, which add no armor, are not armor.
 *
 * <p>How armored an entity is ({@link #points(LivingRef)}) is the armor its four worn stacks add through their
 * attribute modifiers, so armor from any mod counts while potion effects, beacons and Adapt's own armor bonuses on the
 * entity do not. Armor worn in accessory slots that a mod keeps outside the four armor slots is not counted.
 *
 * <p>Without a running core only the vanilla rule answers and worn stacks add no points.
 */
@ApiStatus.Experimental
public final class Armor {
  private static final Object LOCK = new Object();
  private static volatile @Nullable Bound current;

  private Armor() {
  }

  /** Which rule makes the stack armor, or {@link ArmorMatch#NONE} or {@link ArmorMatch#EXCLUDED}. */
  public static ArmorMatch match(@Nullable ItemRef item) {
    ArmorResolver active = resolver();
    if (active == null) {
      return item != null && !item.isEmpty() && ArmorResolver.vanillaSlot(item.type()) != null ? ArmorMatch.VANILLA
          : ArmorMatch.NONE;
    }
    return active.match(item);
  }

  /** True when the stack counts as armor. */
  public static boolean is(@Nullable ItemRef item) {
    return match(item).matches();
  }

  /** The head, chest, legs or feet slot the armor stack is for; null when it is not armor. */
  public static @Nullable EquipmentSlot slotOf(@Nullable ItemRef item) {
    ArmorResolver active = resolver();
    if (active == null) {
      return item == null || item.isEmpty() ? null : ArmorResolver.vanillaSlot(item.type());
    }
    return active.slotOf(item);
  }

  /**
   * True when the stack worn in {@code slot} counts as worn armor: it is not excluded, and it adds armor or toughness
   * there or is armor by the rules above.
   */
  public static boolean isWorn(@Nullable ItemRef item, EquipmentSlot slot) {
    ArmorResolver active = resolver();
    if (active == null) {
      return slot.isArmor() && is(item);
    }
    return active.isWorn(item, slot);
  }

  /** True when any of the entity's four armor slots holds worn armor. */
  public static boolean isArmored(@Nullable LivingRef entity) {
    ArmorResolver active = resolver();
    if (active == null) {
      if (entity == null) {
        return false;
      }
      for (EquipmentSlot slot : ArmorResolver.SLOTS) {
        if (is(entity.equipment(slot))) {
          return true;
        }
      }
      return false;
    }
    return active.isArmored(entity);
  }

  /** Armor points the stack adds while worn in {@code slot}; 0 for excluded stacks. */
  public static double points(@Nullable ItemRef item, EquipmentSlot slot) {
    ArmorResolver active = resolver();
    return active == null ? 0D : active.points(item, slot);
  }

  /** Armor points the entity's four worn stacks add; 0 for a bare entity whatever its effects and bonuses. */
  public static double points(@Nullable LivingRef entity) {
    ArmorResolver active = resolver();
    return active == null ? 0D : active.points(entity);
  }

  /** The vanilla and mod loader item tags that make an item armor for {@code slot}. */
  public static Set<Id> slotTags(EquipmentSlot slot) {
    return ArmorResolver.slotTags(slot);
  }

  /** Slotless armor tags; they count while the item's own equipment rule wears it in an armor slot. */
  public static Set<Id> hintTags() {
    return ArmorResolver.hintTags();
  }

  private static @Nullable ArmorResolver resolver() {
    EngineBridge bridge;
    try {
      bridge = Engine.isRunning() ? Engine.bridge() : null;
    } catch (IllegalStateException stopped) {
      bridge = null;
    }
    if (bridge == null) {
      return null;
    }
    Bound bound = current;
    if (bound != null && bound.bridge() == bridge) {
      return bound.resolver();
    }
    synchronized (LOCK) {
      bound = current;
      if (bound == null || bound.bridge() != bridge) {
        bound = new Bound(bridge, new ArmorResolver(new HostPort(bridge)));
        current = bound;
      }
      return bound.resolver();
    }
  }

  private record Bound(EngineBridge bridge, ArmorResolver resolver) {
  }

  private record HostPort(EngineBridge bridge) implements ArmorResolver.Port {
    @Override
    public RegistryLookup registries() {
      return host().registries();
    }

    @Override
    public ArmorRules rules() {
      return bridge.settings().armorRules();
    }

    @Override
    public @Nullable EquipmentSlot armorSlot(ItemRef item) {
      return host().items().armorSlot(item);
    }

    @Override
    public ArmorStats armorStats(ItemRef item, EquipmentSlot slot) {
      return host().items().armorStats(item, slot);
    }

    private PlatformHost host() {
      return bridge.platform().host();
    }
  }
}
