package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.content.adaptation.stealth.DecoyActor;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowmeld;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** What the Stealth abilities borrow from the Stealth skill: its detection rules, its decoys, crouched kills, pets and drops. */
final class StealthKit {
  static final Id STEALTH = Id.adapt("stealth");
  private static final String GHOST_ARMOR_SLOT = "armor";

  private StealthKit() {
  }

  /** The Stealth skill when it is registered and enabled. */
  static @Nullable Skill<?> skill() {
    return AdaptApi.content().skill(STEALTH).filter(Skill::isEnabled).orElse(null);
  }

  /** Silent Step, which owns the detection rules; null without the Stealth skill. */
  static @Nullable StealthCore core() {
    Skill<?> stealth = skill();
    return stealth == null ? null : StealthCore.of(stealth);
  }

  /** Stealth's detection rules for {@code observer} looking for {@code player}; false without the Stealth skill. */
  static boolean unseenBy(PlayerRef player, @Nullable LivingRef observer) {
    StealthCore core = core();
    return core != null && observer != null && core.unseenBy(player, observer);
  }

  /** The registered adaptation {@code id} as a {@code type}, when it is enabled. */
  static <T extends Adaptation<?>> @Nullable T enabled(Id id, Class<T> type) {
    T found = PairAbility.owned(id, type);
    return found != null && found.isEnabled() ? found : null;
  }

  /** Shadow Decoy, which keeps every decoy; null without the Stealth skill. */
  static @Nullable StealthShadowDecoy decoys() {
    Skill<?> stealth = skill();
    return stealth == null ? null : StealthShadowDecoy.of(stealth);
  }

  /** The player's standing decoy, or null. */
  static @Nullable EntityRef decoy(PlayerRef player) {
    StealthShadowDecoy decoys = decoys();
    return decoys == null ? null : decoys.activeDecoyAnchor(player.uuid());
  }

  /** Who left this decoy, or null when it is not a decoy. */
  static @Nullable UUID decoyOwner(@Nullable EntityRef entity) {
    return entity != null && StealthShadowDecoy.isDecoy(entity) ? StealthShadowDecoy.MINION_KIND.ownerOf(entity) : null;
  }

  /** Whether {@code decoy} is a registered decoy entity rather than the Bukkit stand. */
  static boolean registeredDecoy(EntityRef decoy) {
    StealthShadowDecoy decoys = decoys();
    return decoys != null && decoys.registeredDecoy(decoy) != null;
  }

  static @Nullable DecoyActor actor(EntityRef decoy) {
    StealthShadowDecoy decoys = decoys();
    return decoys == null ? null : decoys.actor(decoy);
  }

  static void swingBack(DecoyHit hit, Hand hand) {
    DecoyActor actor = actor(hit.decoy());
    if (actor != null) {
      actor.aim(hit.attacker().eyeLocation(), 5);
      actor.swing(hand);
    }
  }

  static void pose(EntityRef decoy, DecoySpec.Pose pose) {
    DecoyActor actor = actor(decoy);
    if (actor != null) {
      actor.pose(pose);
    }
  }

  /** The registered decoy that {@code decoy} is, or null for the Bukkit stand. */
  static @Nullable Decoy registered(@Nullable EntityRef decoy) {
    StealthShadowDecoy decoys = decoys();
    return decoys == null || decoy == null ? null : decoys.registeredDecoy(decoy);
  }

  /** The online player with this id, or null. */
  static @Nullable PlayerRef online(@Nullable UUID id) {
    if (id == null) {
      return null;
    }
    PlayerRef player = AdaptApi.platform().host().player(id);
    return player != null && player.isOnline() ? player : null;
  }

  /** A living creature striking an online player's standing decoy, read before Shadow Decoy cancels the hit. */
  static @Nullable DecoyHit decoyHit(EntityDamageEvent e) {
    if (!(e instanceof EntityDamageByEntityEvent hit) || !(hit.damager() instanceof LivingRef attacker)
        || attacker instanceof PlayerRef) {
      return null;
    }
    PlayerRef owner = online(decoyOwner(e.entity()));
    if (owner == null || attacker.isDead()) {
      return null;
    }
    EntityRef standing = decoy(owner);
    return standing != null && standing.uuid().equals(e.entity().uuid()) ? new DecoyHit(owner, e.entity(), attacker, hit) : null;
  }

  /** The killer of a kill Umbral Recovery pays for: a player crouched as the mob died, not a golem's kill. */
  static @Nullable PlayerRef crouchedKiller(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (e.platformCancelled() || killer == null || !killer.isSneaking() || GolemKillCredit.isGolemKill(e.entity())) {
      return null;
    }
    return killer;
  }

  /** The player's tamed pets within {@code radius}, nearest scan order, at most {@code limit}. */
  static List<LivingRef> pets(PlayerRef player, double radius, int limit) {
    List<LivingRef> pets = new ArrayList<>();
    UUID owner = player.uuid();
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
        (EntityRef candidate) -> candidate instanceof LivingRef && !(candidate instanceof PlayerRef)
            && owner.equals(candidate.tameOwner()))) {
      if (entity instanceof LivingRef pet && !pet.isDead() && AdaptApi.platform().host().animals().isTamed(pet)) {
        pets.add(pet);
        if (pets.size() >= limit) {
          break;
        }
      }
    }
    return pets;
  }

  /** Cancels a mob taking the player as its target and makes it drop any aggression it already had. */
  static void refuseTarget(EntityTargetEvent e, PlayerRef player) {
    e.setCancelled(true);
    if (e.entity() instanceof MobRef mob) {
      LivingRef current = mob.target();
      if (current != null && current.uuid().equals(player.uuid())) {
        StealthSmoke.clearAggroOwned(mob, player);
      }
    }
  }

  /** Mobs within {@code radius} hunting the player that stand farther than {@code beyond} drop the hunt. */
  static void shakeOffBeyond(PlayerRef player, double beyond, double radius) {
    double beyondSquared = beyond * beyond;
    for (EntityRef entity : StealthCore.nearbyEntities(player.location(), radius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      AdaptApi.scheduler().runEntity(mob, () -> {
        LivingRef current = mob.target();
        if (current != null && current.uuid().equals(player.uuid())
            && mob.location().distanceSquared(player.location()) > beyondSquared) {
          StealthSmoke.clearAggroOwned(mob, player);
        }
      });
    }
  }

  /**
   * Dropped items within {@code range} of the player that {@code accept} takes, nearest scan order, at most
   * {@code limit} of at most {@code limit * 4} inspected entities; none when a Folia region does not own the area.
   */
  static List<ItemEntityRef> drops(PlayerRef player, double range, int limit, Predicate<ItemEntityRef> accept) {
    List<ItemEntityRef> found = new ArrayList<>();
    Loc at = player.location();
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(at, range, range)) {
      return found;
    }
    int inspected = 0;
    double rangeSquared = range * range;
    for (EntityRef entity : player.world().entitiesIn(Box.around(at.position(), range, range / 1.5D, range),
        (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      if (++inspected > limit * 4 || found.size() >= limit) {
        break;
      }
      if (entity instanceof ItemEntityRef item && item.isValid() && !item.item().isEmpty()
          && item.location().distanceSquared(at) < rangeSquared && accept.test(item)) {
        found.add(item);
      }
    }
    return found;
  }

  /**
   * Whether Shadowmeld hides the player: Umbral Form's veil (sneaking and invisible while Umbral Form is learned), or
   * Shadowmeld's own meld.
   */
  static boolean melded(PlayerRef player) {
    if (StealthShadowmeld.isMelded(player)) {
      return true;
    }
    UmbralForm umbral = enabled(UmbralForm.ID, UmbralForm.class);
    return umbral != null && player.isSneaking() && StealthFx.veiled(player) && umbral.getActiveLevel(player) > 0;
  }

  /** Umbral Form's level for the player, or 0 without it. */
  static int umbralLevel(PlayerRef player) {
    UmbralForm umbral = enabled(UmbralForm.ID, UmbralForm.class);
    return umbral == null ? 0 : umbral.getActiveLevel(player);
  }

  /** The armor points Ghost's Armor, in Umbral Form, holds on the player now. */
  static double ghostArmor(PlayerRef player) {
    AttributeMod layer = player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(UmbralForm.ID.toString(), GHOST_ARMOR_SLOT));
    return layer == null ? 0D : layer.amount();
  }

  /** A hit on {@code owner}'s decoy {@code decoy} by {@code attacker}, carried by {@code event}. */
  record DecoyHit(PlayerRef owner, EntityRef decoy, LivingRef attacker, EntityDamageByEntityEvent event) {
  }
}
