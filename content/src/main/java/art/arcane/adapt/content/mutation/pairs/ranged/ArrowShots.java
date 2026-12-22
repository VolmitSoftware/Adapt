package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedHeartseeker;
import art.arcane.adapt.content.adaptation.ranged.RangedHeavyDraw;
import art.arcane.adapt.content.adaptation.ranged.RangedPinningShot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/** The bow shots, arrow hits and held items the Ranged pair abilities read. */
final class ArrowShots {
  static final Id BOW = Id.minecraft("bow");
  static final Id CROSSBOW = Id.minecraft("crossbow");
  static final Id ARROW = RangedProjectiles.ARROW;
  static final Id SHIELD = Id.minecraft("shield");
  static final float FULL_DRAW = 0.95F;
  private static final Set<String> STONES = Set.of("stone", "deepslate", "cobblestone", "cobbled_deepslate", "granite",
      "diorite", "andesite", "tuff", "calcite", "smooth_stone");

  private ArrowShots() {
  }

  /**
   * The player loosing a listed projectile from a listed launcher in this event, or null for anything else. A
   * crossbow's multishot fires this once per projectile, so each projectile is handled once.
   */
  static @Nullable PlayerRef archer(EntityShootBowEvent e, List<String> launchers, List<String> projectiles) {
    if (e.isCancelled() || !(e.shooter() instanceof PlayerRef player) || !ShotFilter.launcher(launchers, e.bow())
        || !(e.projectile() instanceof ProjectileRef arrow) || !ShotFilter.projectile(projectiles, arrow)
        || RangedHeartseeker.isSeekingProjectile(arrow)) {
      return null;
    }
    return player;
  }

  /** The arrow of a bow shot event; only call after {@link #archer} returned a player. */
  static ProjectileRef arrow(EntityShootBowEvent e) {
    return (ProjectileRef) e.projectile();
  }

  static boolean fullDraw(EntityShootBowEvent e) {
    return e.force() >= FULL_DRAW;
  }

  /** The player whose listed projectile is {@code entity}, or null when it is not one a player loosed. */
  static @Nullable PlayerRef owner(@Nullable EntityRef entity, List<String> projectiles) {
    if (!(entity instanceof ProjectileRef arrow) || !ShotFilter.projectile(projectiles, arrow)
        || RangedHeartseeker.isSeekingProjectile(arrow) || !(arrow.shooter() instanceof PlayerRef player)) {
      return null;
    }
    return player;
  }

  /** The player whose listed projectile hurt a living creature other than that player in this event, or null. */
  static @Nullable PlayerRef archer(EntityDamageByEntityEvent e, List<String> projectiles) {
    PlayerRef player = e.isCancelled() ? null : owner(e.damager(), projectiles);
    if (player == null || !(e.entity() instanceof LivingRef victim) || victim.uuid().equals(player.uuid())) {
      return null;
    }
    return player;
  }

  /** The player whose listed projectile struck a block in this event, or null. */
  static @Nullable PlayerRef blockArcher(ProjectileHitEvent e, List<String> projectiles) {
    return e.isCancelled() || e.hitBlock() == null ? null : owner(e.projectile(), projectiles);
  }

  /**
   * Whether {@code projectile} may be removed, copied or flown somewhere new: never a trident, whose loyalty return,
   * pickup and channeling belong to vanilla.
   */
  static boolean movable(ProjectileRef projectile) {
    return !RangedProjectiles.TRIDENT.equals(projectile.type());
  }

  /** Whether the player holds the registered adaptation {@code id} at an active level. */
  static boolean active(Id id, Class<? extends SimpleAdaptation<?>> type, PlayerRef player) {
    SimpleAdaptation<?> adaptation = PairAbility.owned(id, type);
    return adaptation != null && adaptation.isEnabled() && adaptation.getActiveLevel(player) > 0;
  }

  /** Whether a pin of Pinning Shot, or of Hunter's Web that stands in for it, is on the creature right now. */
  static boolean pinned(LivingRef target) {
    AdaptAttributeService attributes = AdaptAttributeService.get();
    return target.modifier(Attributes.MOVEMENT_SPEED, attributes.modifierKey(RangedPinningShot.ID.toString(), "pin")) != null
        || target.modifier(Attributes.MOVEMENT_SPEED, attributes.modifierKey(HuntersWeb.ID.toString(), "pin")) != null;
  }

  /**
   * Heavy Draw's damage bonus as {@code player} works with it: Stormshot's, which stands in for it once Ranged is
   * mutated, when held; else Heavy Draw's at the player's level, at least level 1.
   */
  static double heavyBonus(PlayerRef player) {
    Stormshot storm = PairAbility.owned(Stormshot.ID, Stormshot.class);
    int stormLevel = storm == null || !storm.isEnabled() ? 0 : storm.getActiveLevel(player);
    if (stormLevel > 0) {
      return storm.getDamageBonus(stormLevel);
    }
    RangedHeavyDraw heavy = PairAbility.owned(RangedHeavyDraw.ID, RangedHeavyDraw.class);
    return heavy == null || !heavy.isEnabled() ? 0D : heavy.getDamageBonus(Math.max(1, heavy.getActiveLevel(player)));
  }

  /** The heavy damage bonus the arrow carries from Heavy Draw or Stormshot; 0 for a light arrow. */
  static double heavyBonus(ProjectileRef arrow) {
    int heavyLevel = RangedHeavyDraw.readHeavyLevel(arrow);
    RangedHeavyDraw heavy = heavyLevel > 0 ? PairAbility.owned(RangedHeavyDraw.ID, RangedHeavyDraw.class) : null;
    if (heavy != null) {
      return heavy.getDamageBonus(heavyLevel);
    }
    int stormLevel = Stormshot.STORM_LEVEL.getOrDefault(arrow, 0);
    Stormshot storm = stormLevel > 0 ? PairAbility.owned(Stormshot.ID, Stormshot.class) : null;
    return storm == null ? 0D : storm.getDamageBonus(stormLevel);
  }

  /** Stone, deepslate and their kin, and every ore. */
  static boolean stony(Id block) {
    String path = block.path();
    return path.endsWith("_ore") || STONES.contains(path);
  }

  static boolean holds(@Nullable ItemRef item, Id type) {
    return item != null && !item.isEmpty() && type.equals(item.type());
  }

  /** Draws {@code item} flying from {@code from} into the player before it lands in the inventory. */
  static boolean flyHome(@Nullable ItemRef item, Loc from, PlayerRef player) {
    return RangedFidelity.flyTo(item, from, player, RangedFidelity.RETURN_FLIGHT);
  }

  /** Draws {@code item} flying from {@code from} to the point {@code to}; false where no client draws it. */
  static boolean flyTo(@Nullable ItemRef item, Loc from, Loc to) {
    FlyInPort port = FlyInPort.current();
    return item != null && !item.isEmpty() && port.available() && port.fly(item, from, to, RangedFidelity.RETURN_FLIGHT);
  }

  /** Shows {@code item} riding the arrow's tip; false where layers do not exist and the caller keeps its particles. */
  static boolean tip(ProjectileRef arrow, @Nullable ItemRef item) {
    LayerPort layers = LayerPort.current();
    if (item == null || item.isEmpty() || !layers.available()) {
      return false;
    }
    return layers.show(arrow, LayerSpec.of(RangedFidelity.LAYER_TIP_ITEM).item(item.copyWithAmount(1)));
  }

  /** Shows {@code layer} on the creature for {@code ticks}, at {@code value}; false where layers do not exist. */
  static boolean layer(LivingRef target, Id layer, int value, int ticks) {
    LayerPort layers = LayerPort.current();
    return layers.available() && layers.show(target, LayerSpec.of(layer).value(value).forTicks(ticks));
  }

  /** Whether the bow is being drawn right now. */
  static boolean drawing(PlayerRef player) {
    return holds(player.activeItem(), BOW);
  }

  /** Whether a bow is being drawn or a crossbow loaded right now. */
  static boolean drawingLauncher(PlayerRef player) {
    ItemRef active = player.activeItem();
    return holds(active, BOW) || holds(active, CROSSBOW);
  }

  /**
   * Speeds a launched arrow up to {@code fullDrawSpeed} along its flight, never slowing a faster one, and makes it
   * critical when {@code critical} is set.
   */
  static void raiseToFullDraw(ProjectileRef arrow, double fullDrawSpeed, boolean critical) {
    Vec3 velocity = arrow.velocity();
    double speed = velocity.length();
    if (speed > 1.0E-3D && speed < fullDrawSpeed) {
      arrow.setVelocity(velocity.multiply(fullDrawSpeed / speed));
    }
    if (critical) {
      arrow.setCritical(true);
    }
  }
}
