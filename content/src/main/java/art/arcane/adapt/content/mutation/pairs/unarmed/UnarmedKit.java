package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedSuckerPunch;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.SeismicThrow;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Checks the Unarmed abilities share. A mutated Unarmed player no longer holds the fused originals, so their actions
 * are read from the upgrades that took them in: Seismic Throw's grab for Grapple and Unbroken Combo's stacks for Combo
 * Chain. Meditation is kept, so its own session is read.
 */
final class UnarmedKit {
  static final int MAX_CREATURES = 16;

  private UnarmedKit() {
  }

  /** {@link Mutations#workingLevel} of the registered adaptation {@code id}; 0 when it is missing. */
  static int learned(Id id, PlayerRef player) {
    return Mutations.workingLevel(PairAbility.owned(id, Adaptation.class), player);
  }

  /** No tool or weapon in either hand, so a hit is a bare-hand hit. */
  static boolean bareHanded(PlayerRef player) {
    return !ItemKinds.isTool(player.inventory().mainHand()) && !ItemKinds.isTool(player.inventory().offHand());
  }

  /** Nothing at all in either hand. */
  static boolean emptyHanded(PlayerRef player) {
    return !ItemKinds.isItem(player.inventory().mainHand()) && !ItemKinds.isItem(player.inventory().offHand());
  }

  /** A sprinting bare-hand hit with nothing in the main hand: Sucker Punch's and Battering Charge's punch. */
  static boolean sprintPunch(PlayerRef player) {
    return UnarmedSuckerPunch.isSuckerPunch(player) && player.vehicle() == null && bareHanded(player);
  }

  /** Meditation when the player has it, else null. */
  static @Nullable UnarmedMeditation meditation(PlayerRef player) {
    UnarmedMeditation meditation = PairAbility.owned(UnarmedMeditation.ID, UnarmedMeditation.class);
    return meditation != null && meditation.isEnabled() && meditation.getActiveLevel(player) > 0 ? meditation : null;
  }

  /** Whether the player sits in a settled Meditation session now. */
  static boolean meditating(PlayerRef player) {
    UnarmedMeditation meditation = meditation(player);
    return meditation != null && Boolean.TRUE.equals(meditation.medState.get(player.uuid()));
  }

  /** Meditation's absorption cap for the player; 0 without Meditation. */
  static double meditationCap(PlayerRef player) {
    UnarmedMeditation meditation = meditation(player);
    return meditation == null ? 0D : meditation.getAbsorptionCap(meditation.getActiveLevel(player));
  }

  /** Adds up to {@code amount} absorption without passing {@code cap}; the absorption actually added. */
  static double absorb(LivingRef living, double amount, double cap) {
    double absorption = living.absorption();
    double gained = Math.max(0D, Math.min(amount, cap - absorption));
    if (gained > 0D) {
      living.setAbsorption(absorption + gained);
    }
    return gained;
  }

  /** Unbroken Combo when the player holds it, else null. */
  static @Nullable UnbrokenCombo combo(PlayerRef player) {
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    return combo != null && combo.isEnabled() && combo.getActiveLevel(player) > 0 ? combo : null;
  }

  /** The player's live combo stacks; 0 without Unbroken Combo or a combo. */
  static int stacks(PlayerRef player) {
    UnbrokenCombo combo = combo(player);
    return combo == null ? 0
        : combo.combo.stacks(player, combo.getComboWindowMillis(combo.getActiveLevel(player)), System.currentTimeMillis());
  }

  /** The most stacks the player's combo holds; 0 without Unbroken Combo. */
  static int maxStacks(PlayerRef player) {
    UnbrokenCombo combo = combo(player);
    return combo == null ? 0 : combo.getMaxStacks(combo.getActiveLevel(player));
  }

  /** Restarts the window of the player's live combo; false without one. */
  static boolean holdCombo(PlayerRef player) {
    UnbrokenCombo combo = combo(player);
    if (combo == null || stacks(player) <= 0) {
      return false;
    }
    int level = combo.getActiveLevel(player);
    combo.combo.hold(player, combo.getMaxStacks(level), combo.getComboWindowMillis(level), System.currentTimeMillis());
    return true;
  }

  /** Adds one combo stack; false without Unbroken Combo. */
  static boolean buildCombo(PlayerRef player) {
    UnbrokenCombo combo = combo(player);
    if (combo == null) {
      return false;
    }
    int level = combo.getActiveLevel(player);
    combo.combo.build(player, combo.getMaxStacks(level), combo.getComboWindowMillis(level), System.currentTimeMillis());
    return true;
  }

  /** Seismic Throw when the player holds it, else null. */
  static @Nullable SeismicThrow grapple(PlayerRef player) {
    SeismicThrow grapple = PairAbility.owned(SeismicThrow.ID, SeismicThrow.class);
    return grapple != null && grapple.isEnabled() && grapple.getActiveLevel(player) > 0 ? grapple : null;
  }

  /** The creature the player holds in Seismic Throw's grab while the grab is fresh, else null. */
  static @Nullable LivingRef held(PlayerRef player) {
    SeismicThrow grapple = grapple(player);
    return grapple == null ? null : grapple.held(player.uuid());
  }

  /** The player's facing on the ground plane, normalized; zero when looking straight up or down. */
  static Vec3 flatLook(PlayerRef player) {
    Vec3 look = player.location().direction();
    Vec3 flat = new Vec3(look.x(), 0D, look.z());
    return flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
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

  /** A monster or enemy creature nobody tamed; players, animals, villagers and pets never are. */
  static boolean hostile(LivingRef living) {
    return !(living instanceof PlayerRef) && living.tameOwner() == null
        && (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY));
  }

  /**
   * {@link #foes} limited to hostile creatures, creatures already targeting the player, and players the PvP rules let
   * the player hurt. Neutral animals, villagers and pets never count.
   */
  static List<LivingRef> hostileFoes(Adaptation<?> owner, PlayerRef player, Loc center, double radius, int cap) {
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef living : foes(owner, player, center, radius, Integer.MAX_VALUE)) {
      if (living instanceof PlayerRef || hostile(living) || targeting(living, player)) {
        found.add(living);
        if (found.size() >= cap) {
          break;
        }
      }
    }
    return found;
  }

  private static boolean targeting(LivingRef living, PlayerRef player) {
    return living instanceof MobRef mob && mob.target() != null && mob.target().uuid().equals(player.uuid());
  }

  /** {@link #foes} in front of the player: inside the cone whose look dot is at least {@code coneDot}. */
  static List<LivingRef> cone(Adaptation<?> owner, PlayerRef player, double range, double coneDot, int cap) {
    Loc origin = player.location();
    Vec3 look = origin.direction().normalize();
    List<LivingRef> found = new ArrayList<>();
    for (LivingRef living : foes(owner, player, origin, range, MAX_CREATURES)) {
      Vec3 to = living.location().position().subtract(origin.position());
      if (to.lengthSquared() > 1.0E-4D && look.dot(to.normalize()) >= coneDot) {
        found.add(living);
        if (found.size() >= cap) {
          break;
        }
      }
    }
    return found;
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
}
