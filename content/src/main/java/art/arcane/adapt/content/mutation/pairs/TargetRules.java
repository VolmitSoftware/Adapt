package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.taming.TamePets;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.discovery.PairGolems;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Who an ability may touch: bosses, creatures someone else has a claim on, the player's allies, creatures that may be
 * moved and targets that may be harmed. Pure reads; call where the entity may be read (its region thread on Folia).
 */
public final class TargetRules {
  public static final double DEFAULT_BOSS_HEALTH = 150D;

  private static final Set<Id> BOSSES = Set.of(Id.minecraft("warden"), Id.minecraft("elder_guardian"),
      Id.minecraft("ender_dragon"), Id.minecraft("wither"));
  private static final Set<Id> RAIDERS = Set.of(Id.minecraft("pillager"), Id.minecraft("vindicator"),
      Id.minecraft("evoker"), Id.minecraft("illusioner"), Id.minecraft("ravager"), Id.minecraft("witch"));
  private static final Set<Id> ALWAYS_CLAIMED = Set.of(Id.minecraft("villager"), Id.minecraft("wandering_trader"),
      Id.minecraft("armor_stand"), Id.minecraft("interaction"), Id.minecraft("block_display"),
      Id.minecraft("item_display"), Id.minecraft("text_display"));
  private static final Set<Id> BUILT_GOLEMS = Set.of(Id.minecraft("iron_golem"), Id.minecraft("snow_golem"));

  private TargetRules() {
  }

  /** A boss kind, a raid captain, or anything whose max health is above {@code maxHealthCap}. */
  public static boolean isBoss(LivingRef entity, double maxHealthCap) {
    return entity.has(EntityTrait.BOSS) || BOSSES.contains(entity.type()) || raidCaptain(entity)
        || entity.maxHealth() > maxHealthCap;
  }

  /** {@link #isBoss(LivingRef, double)} at {@link #DEFAULT_BOSS_HEALTH}. */
  public static boolean isBoss(LivingRef entity) {
    return isBoss(entity, DEFAULT_BOSS_HEALTH);
  }

  /**
   * A player, a tamed or owned animal, a saddled, ridden or owned mount, a player-built golem, a bound Golemancy golem,
   * a villager or trader, a name-tagged mob, an armor stand or a display or interaction entity. Every spread, steer,
   * yank, chain, raised cap and execution skips these.
   */
  public static boolean claimed(LivingRef creature) {
    return creature instanceof PlayerRef || ALWAYS_CLAIMED.contains(creature.type())
        || creature.has(EntityTrait.VILLAGER) || creature.has(EntityTrait.ARMOR_STAND)
        || creature.has(EntityTrait.DISPLAY) || owner(creature) != null || mounted(creature)
        || builtGolem(creature) || named(creature);
  }

  /** The player, a teammate, the player's own pet or the player's own bound golem. */
  public static boolean isAlly(PlayerRef player, LivingRef other) {
    if (player.uuid().equals(other.uuid())) {
      return true;
    }
    if (other instanceof PlayerRef teammate) {
      return player.isOnTeamWith(teammate);
    }
    return TamePets.isOwnedPet(other, player.uuid()) || ownGolem(player.uuid(), other);
  }

  /**
   * Not a boss, claimed by no one but the player (their own pet and golem may be moved), not riding or ridden, and the
   * player may interact with it where it stands. Call before moving a creature.
   */
  public static boolean movable(PlayerRef player, LivingRef creature) {
    if (creature instanceof PlayerRef || isBoss(creature) || creature.vehicle() != null
        || !creature.passengers().isEmpty()) {
      return false;
    }
    boolean own = TamePets.isOwnedPet(creature, player.uuid()) || ownGolem(player.uuid(), creature);
    return (own || !claimed(creature)) && ProtectionProbes.attemptEntityInteract(player, creature);
  }

  /** The owner may damage the target here (region PvP for players) and the target is not one of the player's allies. */
  public static boolean harmable(Adaptation<?> owner, PlayerRef player, LivingRef target) {
    return owner.canDamageTarget(player, target) && !isAlly(player, target);
  }

  /** Nearest visible hostiles an area effect may hurt and move. Never scans into a neighbouring region. */
  public static List<LivingRef> hostiles(PairAbility<?> owner, PlayerRef player, Loc center, double radius, int limit) {
    if (radius <= 0D || limit <= 0 || !player.location().sameWorld(center)
        || !AdaptApi.scheduler().ownsArea(center, (int) Math.ceil(radius), (int) Math.ceil(radius))) {
      return List.of();
    }
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : center.world().nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef mob && (mob.has(EntityTrait.ENEMY) || mob.has(EntityTrait.MONSTER))
          && mob.isValid() && !mob.isDead() && mob.location().distanceSquared(center) <= radius * radius
          && !claimed(mob) && !isBoss(mob) && mob.vehicle() == null && AdaptApi.scheduler().owns(mob)
          && player.hasLineOfSight(mob) && harmable(owner, player, mob) && movable(player, mob)) {
        found.add(mob);
      }
    }
    found.sort(Comparator.comparingDouble((LivingRef mob) -> mob.location().distanceSquared(center)));
    return List.copyOf(found.subList(0, Math.min(limit, found.size())));
  }

  private static boolean raidCaptain(LivingRef entity) {
    if (!RAIDERS.contains(entity.type())) {
      return false;
    }
    ItemRef head = entity.equipment(EquipmentSlot.HEAD);
    return head != null && !head.isEmpty() && head.type().path().endsWith("_banner");
  }

  private static UUID owner(LivingRef creature) {
    UUID tamer = creature.tameOwner();
    if (tamer != null && AdaptApi.platform().host().animals().isTamed(creature)) {
      return tamer;
    }
    return GolemancyRuntime.handle(creature).map(GolemHandle::owner).orElse(null);
  }

  private static boolean mounted(LivingRef creature) {
    if (!creature.passengers().isEmpty()) {
      return true;
    }
    ItemRef saddle = creature.equipment(EquipmentSlot.SADDLE);
    return saddle != null && !saddle.isEmpty();
  }

  private static boolean builtGolem(LivingRef creature) {
    return BUILT_GOLEMS.contains(creature.type()) && creature instanceof MobRef mob && mob.isPlayerCreated();
  }

  private static boolean named(EntityRef creature) {
    String name = creature.customName();
    return name != null && !name.isEmpty();
  }

  private static boolean ownGolem(UUID player, EntityRef creature) {
    GolemHandle handle = PairGolems.of(creature);
    return handle != null && player.equals(handle.owner());
  }
}
