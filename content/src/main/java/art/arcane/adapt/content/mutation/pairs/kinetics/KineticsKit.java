package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.KineticsHeavyFrame;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.adaptation.kinetics.KineticsQuakeGuard;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Small checks the Kinetics abilities share: smashes, braces, forms, pins, runs and nearby creatures. */
final class KineticsKit {
  static final int MAX_CREATURES = 16;
  static final double PIN_NEAR = 3.0D;
  static final double SCALE_EPSILON = 0.01D;

  private KineticsKit() {
  }

  /** The player whose mace smash {@code e} lands, else null. */
  static @Nullable PlayerRef smasher(EntityAttemptSmashAttackEvent e) {
    return e.entity() instanceof PlayerRef player && KineticsWindburst.smashLands(e.originalResult(), e.result())
        ? player : null;
  }

  /**
   * The level the player works the adaptation {@code id} at: its own active level, or, once its skill is mutated and
   * an upgrade took it in, that upgrade's level. 0 when it is missing, off or unlearned.
   */
  static int learned(Id id, PlayerRef player) {
    Adaptation<?> adaptation = PairAbility.owned(id, Adaptation.class);
    if (adaptation == null || !adaptation.isEnabled()) {
      return 0;
    }
    int own = adaptation.getActiveLevel(player);
    if (own > 0 || adaptation.getSkill() == null) {
      return own;
    }
    for (Adaptation<?> upgrade : adaptation.getSkill().getUpgrades()) {
      if (upgrade instanceof SkillUpgrade<?> source && source.isSource(adaptation) && source.isEnabled()) {
        own = Math.max(own, source.getActiveLevel(player));
      }
    }
    return own;
  }

  /** Whether Heavy Frame's planted stance is on the player now. */
  static boolean braced(PlayerRef player) {
    return hasModifier(player, KineticsHeavyFrame.ID, "plant-kb", Attributes.KNOCKBACK_RESISTANCE);
  }

  /** Whether Quake Guard's brace after a smash is on the player now. */
  static boolean quakeBraced(PlayerRef player) {
    return hasModifier(player, KineticsQuakeGuard.ID, "quake-kb", Attributes.KNOCKBACK_RESISTANCE);
  }

  private static boolean hasModifier(PlayerRef player, Id adaptation, String slot, Id attribute) {
    Id key = AdaptAttributeService.get().modifierKey(adaptation.toString(), slot);
    return player.hasAttribute(attribute) && player.modifier(attribute, key) != null;
  }

  /** Whether the player is in a Pocket (small) form: Mass Shift's or Comet's, read from the player's scale. */
  static boolean pocket(PlayerRef player) {
    return player.hasAttribute(Attributes.SCALE) && player.attributeValue(Attributes.SCALE) < 1D - SCALE_EPSILON;
  }

  /** Whether the player is in a Titan (large) form: Mass Shift's or Comet's, read from the player's scale. */
  static boolean titan(PlayerRef player) {
    return player.hasAttribute(Attributes.SCALE) && player.attributeValue(Attributes.SCALE) > 1D + SCALE_EPSILON;
  }

  static boolean holdsMaceOrSpear(PlayerRef player) {
    return ItemKinds.isMace(player.inventory().mainHand()) || ItemKinds.isSpear(player.inventory().mainHand());
  }

  /** Whether {@code type} is Excavation's soft ground. */
  static boolean soft(Id type) {
    return ExcavationSoftFall.isSoftGround(type);
  }

  /** The block the player stands on: the block at the feet when it is solid, else the one below. */
  static BlockRef ground(EntityRef entity) {
    BlockRef feet = entity.world().blockAt(entity.location());
    return feet.isSolid() ? feet : feet.relative(BlockFace.DOWN);
  }

  /** Whether a spear hit from {@code player} on {@code target} falls inside Impale Pin's band, with it learned. */
  static boolean pins(PlayerRef player, LivingRef target) {
    KineticsImpalePin pin = PairAbility.owned(KineticsImpalePin.ID, KineticsImpalePin.class);
    int level = pin == null ? 0 : learned(KineticsImpalePin.ID, player);
    if (pin == null || level <= 0) {
      return false;
    }
    Loc eye = player.eyeLocation();
    double distance = distanceToBounds(eye, target.boundingBox());
    return Double.isFinite(distance) && distance >= PIN_NEAR && distance <= pin.getSweetMax(level);
  }

  static double distanceToBounds(Loc point, @Nullable Box bounds) {
    if (bounds == null) {
      return Double.NaN;
    }
    double dx = axis(point.x(), bounds.minX(), bounds.maxX());
    double dy = axis(point.y(), bounds.minY(), bounds.maxY());
    double dz = axis(point.z(), bounds.minZ(), bounds.maxZ());
    return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
  }

  private static double axis(double value, double min, double max) {
    return value < min ? min - value : value > max ? value - max : 0D;
  }

  /**
   * Creatures the player may hurt near {@code center}, nearest first, at most {@code cap}: not the player, not its
   * pets, not protected.
   */
  static List<LivingRef> foes(Adaptation<?> owner, PlayerRef player, Loc center, double radius, int cap) {
    List<LivingRef> found = new ArrayList<>();
    double radiusSquared = radius * radius;
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      if (living.uuid().equals(player.uuid()) || !living.isValid() || living.isDead()
          || player.uuid().equals(living.tameOwner()) || living.location().distanceSquared(center) > radiusSquared
          || !owner.canDamageTarget(player, living)) {
        continue;
      }
      found.add(living);
    }
    found.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(center)));
    return found.size() > cap ? new ArrayList<>(found.subList(0, cap)) : found;
  }

  /** The player's own tamed creatures near {@code center}, nearest first, at most {@code cap}. */
  static List<LivingRef> pets(PlayerRef player, Loc center, double radius, int cap) {
    List<LivingRef> found = new ArrayList<>();
    double radiusSquared = radius * radius;
    for (EntityRef entity : center.world().entitiesIn(Box.around(center.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && player.uuid().equals(candidate.tameOwner()))) {
      LivingRef living = (LivingRef) entity;
      if (living.isValid() && !living.isDead() && living.location().distanceSquared(center) <= radiusSquared) {
        found.add(living);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef living) -> living.location().distanceSquared(center)));
    return found.size() > cap ? new ArrayList<>(found.subList(0, cap)) : found;
  }

  /** The nearest of {@code creatures} to {@code at} other than {@code except}, else null. */
  static @Nullable LivingRef nearest(List<LivingRef> creatures, Loc at, @Nullable EntityRef except) {
    LivingRef best = null;
    double bestDistance = Double.MAX_VALUE;
    for (LivingRef living : creatures) {
      if (except != null && living.uuid().equals(except.uuid())) {
        continue;
      }
      double distance = living.location().distanceSquared(at);
      if (distance < bestDistance) {
        best = living;
        bestDistance = distance;
      }
    }
    return best;
  }

  /** Records a move for a running spear hit, the way Charge Lance samples speed. */
  static void track(Map<UUID, Run> runs, PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!e.changedPosition()) {
      return;
    }
    int tick = player.ticksLived();
    double x = e.to().x() - e.from().x();
    double z = e.to().z() - e.from().z();
    Run previous = runs.get(player.uuid());
    if (previous != null && previous.tick() == tick) {
      x += previous.x();
      z += previous.z();
    }
    runs.put(player.uuid(), new Run(tick, x, z));
  }

  /** Blocks per tick the player moved on the latest fresh sample in {@code runs}, 0 without one. */
  static double speed(Map<UUID, Run> runs, PlayerRef player) {
    Run sample = runs.get(player.uuid());
    int age = sample == null ? -1 : player.ticksLived() - sample.tick();
    return age >= 0 && age <= 1 ? KineticsChargeLance.horizontalSpeed(sample.x(), sample.z()) : 0D;
  }

  /** A named cue of a Kinetics pair ability; the ability id lets pair palettes apply. */
  static FxCue cue(Id cue, Adaptation<?> ability) {
    return new FxCue(cue, args(ability).build());
  }

  /** Cue arguments that start with the ability id. */
  static FxArgs.Builder args(Adaptation<?> ability) {
    return FxArgs.builder().id("ability", ability.getId());
  }

  /** Private outlines on {@code creatures} for the player, where marks draw; false when none were drawn. */
  static boolean outline(Adaptation<?> ability, PlayerRef viewer, List<? extends EntityRef> creatures, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    if (!marks.renders(viewer)) {
      return false;
    }
    for (EntityRef creature : creatures) {
      marks.entity(ability.getId().toString(), creature.uuid().toString(), viewer, creature, MarkStyle.outline(color), ticks);
    }
    return true;
  }

  /** One movement sample: the tick and the horizontal distance moved in it. */
  record Run(int tick, double x, double z) {
  }
}
