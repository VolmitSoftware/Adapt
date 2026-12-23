package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.addon.ContentRegistrar;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.internal.Engine;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Vanilla mace smash math and forced smash heights. A forced height lifts the fall distance for the player's next
 * attack from {@link PrePlayerAttackEntityEvent} (Paper and the mod loaders), so vanilla scores the smash and posts its
 * smash attempt, and drops it to 0 once the hit resolves so no fall damage follows. Where no pre-attack event is
 * posted (Spigot), the next mace hit gets the missing bonus added to its damage at HIGH instead.
 */
public final class MaceSmash {
  /** The mace's own attack damage. */
  public static final double MACE_DAMAGE = 6D;
  /** Fall distance from which vanilla counts a mace hit as a smash. */
  public static final double SMASH_FALL = 1.5D;
  /** How long a forced height waits for the player's next attack. */
  public static final long REQUEST_MILLIS = 5_000L;

  private static final Map<UUID, Request> REQUESTS = new ConcurrentHashMap<>();

  private MaceSmash() {
  }

  /** Vanilla smash bonus: 4 per block for the first 3, 2 per block for the next 5, 1 per block after, plus Density. */
  public static double bonus(double fallBlocks, int densityLevel) {
    double blocks = Math.max(0D, fallBlocks);
    double first = Math.min(3D, blocks);
    double second = Math.min(5D, Math.max(0D, blocks - 3D));
    double rest = Math.max(0D, blocks - 8D);
    return (first * 4D) + (second * 2D) + rest + EnchantBoost.densityBonus(densityLevel, blocks);
  }

  /** A mace smash from {@code fallBlocks}: the mace's 6 plus {@link #bonus}, with Density read from {@code weapon}. */
  public static double damage(double fallBlocks, @Nullable ItemRef weapon) {
    return MACE_DAMAGE + bonus(fallBlocks, level(weapon, EnchantBoost.DENSITY));
  }

  /**
   * {@link #damage} raised so that, after the target's armor, it lands as if Breach on {@code mace} had ignored its
   * share of that armor.
   */
  public static double damageFor(ItemRef mace, double fallBlocks, LivingRef target) {
    double raw = damage(fallBlocks, mace);
    double breach = EnchantBoost.breachShare(level(mace, EnchantBoost.BREACH));
    double armor = target.attributeValue(Attributes.ARMOR);
    if (breach <= 0D || !(armor > 0D)) {
      return raw;
    }
    double toughnessValue = target.attributeValue(Attributes.ARMOR_TOUGHNESS);
    double toughness = Double.isFinite(toughnessValue) ? Math.max(0D, toughnessValue) : 0D;
    double wanted = CombatMath.armorReduced(raw, armor * (1D - breach), toughness);
    // Armor takes at most 80%, so five times the damage always lands at least the wanted amount.
    double low = raw;
    double high = raw * 5D;
    for (int i = 0; i < 40; i++) {
      double middle = (low + high) / 2D;
      if (CombatMath.armorReduced(middle, armor, toughness) < wanted) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return high;
  }

  /** Posts a synthetic smash attempt by {@code attacker} on {@code target} so smash listeners run; returns it. */
  public static EntityAttemptSmashAttackEvent post(PlayerRef attacker, LivingRef target, ItemRef weapon) {
    EntityAttemptSmashAttackEvent event = new EntityAttemptSmashAttackEvent(attacker, target, weapon, true,
        UseResult.DEFAULT);
    Engine.bridge().combat().postSmash(event);
    return event;
  }

  /**
   * Counts the player's next attack as a smash from at least {@code blocks}; the highest request waiting wins. False
   * while the player glides or swims, when nothing is requested.
   */
  public static boolean forceHeight(PlayerRef player, double blocks) {
    if (player.isGliding() || player.isInWater() || !(blocks > 0D)) {
      return false;
    }
    long until = AdaptApi.clock().millis() + REQUEST_MILLIS;
    REQUESTS.merge(player.uuid(), new Request(blocks, until, false),
        (Request old, Request fresh) -> old.until() >= AdaptApi.clock().millis() && old.blocks() >= blocks
            ? new Request(old.blocks(), until, old.raised()) : fresh);
    return true;
  }

  public static void register(ContentRegistrar registrar) {
    registrar.listener(new Watch());
    registrar.listener(new PairStateCleanup(REQUESTS::remove, REQUESTS::clear));
  }

  private static int level(@Nullable ItemRef item, Id enchantment) {
    return item == null || item.isEmpty() ? 0 : item.enchantmentLevel(enchantment);
  }

  private static @Nullable Request live(UUID player) {
    Request request = REQUESTS.get(player);
    if (request != null && request.until() < AdaptApi.clock().millis()) {
      REQUESTS.remove(player, request);
      return null;
    }
    return request;
  }

  private static void settle(PlayerRef player, Request request) {
    if (REQUESTS.remove(player.uuid(), request)) {
      player.setFallDistance(0F);
    }
  }

  private record Request(double blocks, long until, boolean raised) {
  }

  /** Applies forced heights; registered once through {@link #register}. */
  public static final class Watch {
    @Handle(priority = EventPriority.HIGHEST)
    public void on(PrePlayerAttackEntityEvent e) {
      PlayerRef player = e.player();
      Request request = live(player.uuid());
      if (request == null) {
        return;
      }
      if (!e.willAttack() || !(e.attacked() instanceof LivingRef) || player.isGliding() || player.isInWater()) {
        REQUESTS.remove(player.uuid(), request);
        return;
      }
      Request raised = new Request(request.blocks(), request.until(), true);
      REQUESTS.put(player.uuid(), raised);
      player.setFallDistance((float) Math.max(player.fallDistance(), request.blocks()));
      // A hit that never reaches the damage event still must not leave the raised fall behind.
      AdaptApi.scheduler().runEntity(player, () -> settle(player, raised), 1L);
    }

    @Handle(priority = EventPriority.HIGH)
    public void on(EntityDamageByEntityEvent e) {
      if (!(e.damager() instanceof PlayerRef player) || e.cause() != DamageCause.ENTITY_ATTACK) {
        return;
      }
      Request request = live(player.uuid());
      if (request == null || request.raised()) {
        return;
      }
      REQUESTS.remove(player.uuid(), request);
      ItemRef hand = player.inventory().mainHand();
      if (!ItemKinds.isMace(hand)) {
        return;
      }
      int density = level(hand, EnchantBoost.DENSITY);
      double fall = player.fallDistance();
      double scored = fall > SMASH_FALL ? bonus(fall, density) : 0D;
      e.setDamage(e.damage() + Math.max(0D, bonus(Math.max(fall, request.blocks()), density) - scored));
    }

    /** A mace hit that lands keeps the height: vanilla reads it once more for the smash itself, then resets it. */
    @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void after(EntityDamageByEntityEvent e) {
      if (e.damager() instanceof PlayerRef player) {
        Request request = REQUESTS.get(player.uuid());
        if (request != null && request.raised()
            && (e.isCancelled() || !ItemKinds.isMace(player.inventory().mainHand()))) {
          settle(player, request);
        }
      }
    }
  }
}
