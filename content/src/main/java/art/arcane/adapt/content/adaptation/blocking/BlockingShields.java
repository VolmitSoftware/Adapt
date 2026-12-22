package art.arcane.adapt.content.adaptation.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.blocking.ShieldAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Shield checks and wear shared by the blocking adaptations. */
public final class BlockingShields {
  public static final Id SHIELD = Id.minecraft("shield");
  private static final Set<DamageCause> BLOCKABLE = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  /** The hit each player last stopped through {@link #virtualGuard}, so {@link #blocker} reports it. */
  private static final Map<UUID, Long> VIRTUAL_BLOCKS = new ConcurrentHashMap<>();

  private BlockingShields() {
  }

  /** A shield stack: a vanilla shield, or the registered Field or Netherite Shield on modded servers. */
  public static boolean isShield(ItemRef stack) {
    if (!ItemKinds.isItem(stack)) {
      return false;
    }
    Id type = stack.type();
    return SHIELD.equals(type) || AdaptIds.Items.FIELD_SHIELD.equals(type) || AdaptIds.Items.NETHERITE_SHIELD.equals(type);
  }

  /** True when either hand holds a shield. */
  public static boolean held(Adaptation<?> owner, PlayerRef p) {
    ItemRef main = p.inventory().mainHand();
    ItemRef off = p.inventory().offHand();
    return isShield(main) || isShield(off);
  }

  /** The player whose raised shield, or {@link #virtualGuard}, took part of this hit, or null. */
  public static PlayerRef blocker(Adaptation<?> owner, EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return null;
    }
    Long virtual = VIRTUAL_BLOCKS.get(p.uuid());
    if (virtual != null && virtual == e.dispatchId()) {
      return p;
    }
    if (!p.isBlocking() || !held(owner, p) || e.blockedDamage() <= 0D) {
      return null;
    }
    return p;
  }

  /**
   * The vanilla shield's front arc: true when {@code source}, a melee attacker or a projectile, stands in the half
   * space the defender faces, judged level as the game does.
   */
  public static boolean inFront(PlayerRef defender, EntityRef source) {
    return inCone(defender, source, 180D);
  }

  /**
   * Blocks a melee or projectile hit from within {@code coneDegrees} of the player's facing as a raised shield would,
   * without the player raising one: the hit's damage goes to 0, the held shield wears a point per point of it, and
   * {@link #blocker} reports the player for this hit so block reactions run. Refused while an axe has the shield on
   * cooldown or the shield is on its last durability point.
   */
  public static boolean virtualGuard(Adaptation<?> owner, PlayerRef player, EntityDamageByEntityEvent e, double coneDegrees) {
    if (!player.uuid().equals(e.entity().uuid()) || e.isCancelled() || e.damage() <= 0D || !BLOCKABLE.contains(e.cause())) {
      return false;
    }
    ItemRef shield = preferred(player);
    if (!isShield(shield) || player.hasCooldown(SHIELD) || player.hasCooldown(shield.type()) || lastPoint(shield)
        || !inCone(player, e.damager(), coneDegrees)) {
      return false;
    }
    int cost = Math.max(1, (int) Math.ceil(e.damage()));
    VIRTUAL_BLOCKS.put(player.uuid(), e.dispatchId());
    e.setDamage(0D);
    MirrorGuard.notifyBlocked(player, e);
    wear(owner, player, cost);
    return true;
  }

  /**
   * Runs the raised-shield chain for a hit another held item stopped: cancels it, wears {@code shield} a point per
   * point of the hit, plays the block sound, then Perfect Guard timed from {@code raisedAtMillis}, a Counter Guard
   * stack, Mirror Guard's return (or Mirror Block's for a shot), and the block listeners. Only natural mobs and players
   * feed stacks and the pair abilities' block reactions. False when the hit was already cancelled or is not on the
   * defender.
   */
  public static boolean blockAs(Adaptation<?> owner, PlayerRef defender, EntityDamageByEntityEvent hit, ItemRef shield,
                                long raisedAtMillis) {
    if (hit.isCancelled() || !defender.uuid().equals(hit.entity().uuid())) {
      return false;
    }
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    boolean natural = attacker != null && !Mutations.farmed(defender, attacker);
    double damage = hit.damage();
    hit.setCancelled(true);
    wearHeld(defender, shield, Math.max(1, (int) Math.ceil(damage)));
    Fx.now(owner, defender, FxPriority.COMBAT, FxKind.FUNCTIONAL, defender).sound(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.0F);

    BlockingPerfectGuard perfect = live(BlockingPerfectGuard.ID, BlockingPerfectGuard.class);
    if (perfect != null) {
      perfect.guardFrom(defender, hit, raisedAtMillis);
    }
    BlockingCounterGuard counter = live(BlockingCounterGuard.ID, BlockingCounterGuard.class);
    if (counter != null && natural) {
      counter.addStack(defender);
    }
    MirrorGuard mirrorGuard = live(MirrorGuard.ID, MirrorGuard.class);
    BlockingMirrorBlock mirrorBlock = live(BlockingMirrorBlock.ID, BlockingMirrorBlock.class);
    if (mirrorGuard != null && mirrorGuard.getActiveLevel(defender) > 0) {
      mirrorGuard.blocked(defender, hit);
    } else if (mirrorBlock != null && hit.damager() instanceof ProjectileRef projectile
        && mirrorBlock.getActiveLevel(defender) > 0) {
      BlockingMirrorBlock.reflect(owner, defender, projectile, mirrorBlock.getActiveLevel(defender));
    }
    MirrorGuard.notifyBlocked(defender, hit);
    if (natural) {
      ShieldAbility.creditBlock(defender, attacker, hit);
    }
    return true;
  }

  /** The held shield, off hand first, or the main-hand item when the off hand holds none. */
  public static ItemRef preferred(PlayerRef p) {
    ItemRef shield = p.inventory().offHand();
    return isShield(shield) ? shield : p.inventory().mainHand();
  }

  /** Wears {@code cost} durability off the held shield without ever breaking it. */
  public static void wear(Adaptation<?> owner, PlayerRef p, int cost) {
    PlayerInventoryRef inventory = p.inventory();
    ItemRef shield = inventory.offHand();
    boolean offHand = isShield(shield);
    if (!offHand) {
      shield = inventory.mainHand();
      if (!isShield(shield)) {
        return;
      }
    }

    if (!worn(shield, cost)) {
      return;
    }
    if (offHand) {
      inventory.setOffHand(shield);
    } else {
      inventory.setMainHand(shield);
    }
  }

  private static void wearHeld(PlayerRef p, ItemRef item, int cost) {
    if (!ItemKinds.isItem(item) || item.isUnbreakable() || !worn(item, cost)) {
      return;
    }
    PlayerInventoryRef inventory = p.inventory();
    if (item.type().equals(inventory.mainHand().type())) {
      inventory.setMainHand(item);
    } else if (item.type().equals(inventory.offHand().type())) {
      inventory.setOffHand(item);
    }
  }

  /** Adds {@code cost} damage to {@code item}, never its last point; true when it changed. */
  private static boolean worn(ItemRef item, int cost) {
    int maxDurability = item.maxDamage();
    if (maxDurability <= 1) {
      return false;
    }
    int newDamage = Math.min(maxDurability - 1, item.damage() + cost);
    if (newDamage <= item.damage()) {
      return false;
    }
    item.setDamage(newDamage);
    return true;
  }

  private static boolean lastPoint(ItemRef shield) {
    return !shield.isUnbreakable() && shield.maxDamage() - shield.damage() <= 1;
  }

  private static boolean inCone(PlayerRef defender, EntityRef source, double coneDegrees) {
    Vec3 look = defender.location().direction().withY(0);
    Vec3 toSource = source.location().position().subtract(defender.location().position()).withY(0);
    if (look.lengthSquared() < 1.0E-6 || toSource.lengthSquared() < 1.0E-6) {
      return false;
    }
    double half = Math.toRadians(Math.max(0D, Math.min(360D, coneDegrees)) / 2D);
    return coneDegrees >= 360D || look.normalize().dot(toSource.normalize()) > Math.cos(half);
  }

  private static <T> T live(Id id, Class<T> type) {
    return AdaptApi.content().adaptation(id).filter(type::isInstance).map(type::cast).orElse(null);
  }
}
