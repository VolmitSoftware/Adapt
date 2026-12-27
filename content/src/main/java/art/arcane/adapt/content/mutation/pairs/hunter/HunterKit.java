package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.hunter.HunterAdrenaline;
import art.arcane.adapt.content.adaptation.hunter.HunterRegen;
import art.arcane.adapt.content.adaptation.hunter.HunterSpeed;
import art.arcane.adapt.content.adaptation.hunter.HunterStrength;
import art.arcane.adapt.content.adaptation.hunter.HunterStruck;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter checks the abilities Hunter leads share. Every holder has mutated Hunter, so Blood Frenzy, Apex Predator
 * and Stalker's Trail stand in for the originals they replace: Adrenaline, Strength, Speed and Regen; Predator Focus
 * and Big Game Hunter; Blood Trail, Snare Line and Trophy Skinner.
 */
public final class HunterKit {
  public static final Id REGENERATION = Id.minecraft("regeneration");
  public static final Id RESISTANCE = Id.minecraft("resistance");
  public static final Id INVISIBILITY = Id.minecraft("invisibility");
  public static final Id SPEED = Id.minecraft("speed");
  public static final Id STRENGTH = Id.minecraft("strength");
  private static final Set<Id> FRENZY_SOURCES = Set.of(HunterAdrenaline.ID, HunterStrength.ID, HunterSpeed.ID,
      HunterRegen.ID);
  private static final long READOUT_MILLIS = 2_500L;
  private static final String[] BEARINGS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

  private HunterKit() {
  }

  /**
   * The player a hit sets off Hunter's on-hit reactions for, when {@code self} is learned: a player taking damage of
   * a cause the hunter adaptations answer. Null otherwise.
   */
  public static @Nullable PlayerRef struck(SimpleAdaptation<?> self, EntityDamageEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !self.isAdaptableDamageCause(e)
        || self.getActiveLevel(player) <= 0) {
      return null;
    }
    return player;
  }

  /** The enabled adaptation {@code id}, or null. */
  private static @Nullable SimpleAdaptation<?> parent(Id id) {
    SimpleAdaptation<?> parent = PairAbility.owned(id, SimpleAdaptation.class);
    return parent == null || !parent.isEnabled() ? null : parent;
  }

  /** The highest active level the player holds among the enabled adaptations {@code ids}; 0 when none. */
  public static int level(PlayerRef player, Id... ids) {
    int best = 0;
    for (Id id : ids) {
      SimpleAdaptation<?> parent = parent(id);
      if (parent != null) {
        best = Math.max(best, parent.getActiveLevel(player));
      }
    }
    return best;
  }

  /**
   * Whether the on-hit hunter adaptation {@code id} answers a hit for the player: learned and not held by hunger.
   * Blood Frenzy answers for Adrenaline, Strength, Speed and Regen, which it stands in for.
   */
  public static boolean reacts(PlayerRef player, Id id) {
    SimpleAdaptation<?> parent = parent(FRENZY_SOURCES.contains(id) ? BloodFrenzy.ID : id);
    return parent != null && parent.getActiveLevel(player) > 0 && !HunterStruck.suppressed(parent, player);
  }

  /** Blood Frenzy's low-health boost at {@code health} (0 to 1), which stands in for Adrenaline; 0 without it. */
  public static double adrenalineBonus(PlayerRef player, double health) {
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    int frenzyLevel = frenzy == null || !frenzy.isEnabled() ? 0 : frenzy.getActiveLevel(player);
    return frenzyLevel > 0 ? HunterStruck.lowHealthBonus(frenzy.getLowHealthBoost(frenzyLevel), health) : 0D;
  }

  /** The enabled Apex Predator the player holds, which ramps in place of Predator Focus; null otherwise. */
  public static @Nullable ApexPredator apex(PlayerRef player) {
    ApexPredator apex = PairAbility.owned(ApexPredator.ID, ApexPredator.class);
    return apex == null || !apex.isEnabled() || apex.getActiveLevel(player) <= 0 ? null : apex;
  }

  /**
   * Makes the entity's running {@code effect} {@code extraLevels} stronger and {@code durationFactor} times as long,
   * plus {@code extraTicks}. Returns false when the effect is not running.
   */
  public static boolean boost(LivingRef entity, Id effect, int extraLevels, double durationFactor, int extraTicks) {
    EffectInstance current = entity.effect(effect);
    if (current == null || current.durationTicks() == EffectInstance.INFINITE) {
      return false;
    }
    int ticks = (int) Math.round(current.durationTicks() * Math.max(0D, durationFactor)) + extraTicks;
    if (ticks <= current.durationTicks() && extraLevels <= 0) {
      return false;
    }
    entity.removeEffect(effect);
    return entity.addEffect(EffectInstance.of(effect, Math.max(1, ticks), current.amplifier() + Math.max(0, extraLevels)).withParticles(current.particles()));
  }

  /** The enabled Stalker's Trail the player holds, which draws blood trails, sets snares and skins trophies; or null. */
  public static @Nullable StalkersTrail stalkers(PlayerRef player) {
    StalkersTrail stalkers = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    return stalkers == null || !stalkers.isEnabled() || stalkers.getActiveLevel(player) <= 0 ? null : stalkers;
  }

  /** Whether {@code prey} carries a live blood trail Stalker's Trail drew for {@code hunter}. */
  public static boolean trailed(PlayerRef hunter, @Nullable EntityRef prey) {
    StalkersTrail stalkers = stalkers(hunter);
    return prey != null && stalkers != null && stalkers.wounds.trails(hunter.uuid(), prey.uuid());
  }

  /** The nearest prey on the hunter's blood trail, or null. */
  public static @Nullable EntityRef nearestTrailed(PlayerRef hunter) {
    StalkersTrail stalkers = stalkers(hunter);
    return stalkers == null ? null : stalkers.trailedPrey(hunter);
  }

  /**
   * Puts the ability's {@code readout} line on the player's Omniscience readout: the target's kind, its distance in
   * blocks and its compass bearing.
   */
  public static void readout(PairAbility<?> ability, PlayerRef player, EntityRef target) {
    Omniscience omniscience = PairAbility.owned(Omniscience.ID, Omniscience.class);
    if (omniscience == null) {
      return;
    }
    Loc from = player.location();
    Loc to = target.location();
    omniscience.note(player, Text.key(PairMessages.signatureKey(ability.getSlot()) + ".readout")
        .with("name", Format.capitalizeWords(target.type().path().replace('_', ' ')).trim())
        .with("distance", (int) Math.round(from.distance(to)))
        .with("bearing", bearing(from, to)), READOUT_MILLIS);
  }

  /** The eight-point compass bearing from {@code from} to {@code to}, north first. */
  private static String bearing(Loc from, Loc to) {
    double degrees = Math.toDegrees(Math.atan2(to.x() - from.x(), from.z() - to.z()));
    int index = (int) Math.round((((degrees % 360D) + 360D) % 360D) / 45D) % 8;
    return BEARINGS[index];
  }

  /** Every enchantment on the living entity's worn and held gear, by id and highest level. */
  public static Map<Id, Integer> gearEnchantments(LivingRef living) {
    Map<Id, Integer> found = new LinkedHashMap<>();
    for (EquipmentSlot slot : EquipmentSlot.values()) {
      ItemRef item = living.equipment(slot);
      if (item != null && !item.isEmpty()) {
        item.enchantments().forEach((Id enchantment, Integer level) -> found.merge(enchantment, level, Math::max));
      }
    }
    return found;
  }

  /** The player's awake golems within {@code radius}, nearest first. */
  public static List<GolemHandle> golems(PlayerRef player, double radius) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return List.of();
    }
    Loc at = player.location();
    List<GolemHandle> near = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(player.uuid())) {
      MobRef golem = handle.entity();
      if (!handle.isRetired() && !handle.isDormant() && golem != null && golem.isValid() && !golem.isDead()
          && golem.location().sameWorld(at) && golem.location().distanceSquared(at) <= radius * radius) {
        near.add(handle);
      }
    }
    near.sort(Comparator.comparingDouble((GolemHandle handle) -> handle.entity().location().distanceSquared(at)));
    return near;
  }

  /** The player's living tamed pets within {@code radius}. */
  public static List<LivingRef> pets(PlayerRef player, double radius) {
    List<LivingRef> pets = new ArrayList<>();
    UUID owner = player.uuid();
    for (EntityRef entity : player.nearbyEntities(radius, radius, radius)) {
      if (entity instanceof LivingRef pet && !(entity instanceof PlayerRef) && owner.equals(pet.tameOwner())
          && pet.isValid() && !pet.isDead()) {
        pets.add(pet);
      }
    }
    return pets;
  }

  /**
   * Whether the kill is a clean trophy kill: the killer holds Stalker's Trail, which skins trophies in place of
   * Trophy Skinner, and sneaked or shot from its range. Farmed kills and player victims never are.
   */
  public static boolean cleanKill(EntityDeathEvent e, PlayerRef killer) {
    LivingRef victim = e.entity();
    StalkersTrail stalkers = stalkers(killer);
    if (stalkers == null || victim instanceof PlayerRef || Mutations.farmed(killer, victim)) {
      return false;
    }
    return HunterTrophies.precision(e, killer, stalkers.getMinimumRange(stalkers.getActiveLevel(killer))).precise();
  }

  /**
   * One trophy roll for a kill that is not clean on its own, at {@code share} of Stalker's Trail's trophy chance and
   * {@code headMultiplier} times its head chance; the drops go into the event. Returns whether anything dropped.
   */
  public static boolean trophyRoll(EntityDeathEvent e, PlayerRef killer, double share, double headMultiplier) {
    StalkersTrail stalkers = stalkers(killer);
    LivingRef victim = e.entity();
    if (stalkers == null || victim instanceof PlayerRef) {
      return false;
    }
    int level = stalkers.getActiveLevel(killer);
    ThreadLocalRandom random = ThreadLocalRandom.current();
    HunterTrophies.DropOutcome outcome = HunterTrophies.decideDrops(random.nextDouble(), random.nextDouble(),
        stalkers.getTrophyChance(level) * share, Math.min(1D, stalkers.getHeadChance(level) * headMultiplier));
    boolean dropped = false;
    if (outcome.trophy()) {
      e.drops().add(HunterTrophies.trophyDrop(victim.type(), stalkers.getTrophyAmount(level)));
      dropped = true;
    }
    if (outcome.head()) {
      ItemRef head = HunterTrophies.headDrop(victim.type(), !Mutations.farmed(killer, victim));
      if (head != null) {
        e.drops().add(head);
        dropped = true;
      }
    }
    return dropped;
  }
}
