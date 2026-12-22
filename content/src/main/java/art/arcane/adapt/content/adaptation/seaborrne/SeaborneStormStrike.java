package art.arcane.adapt.content.adaptation.seaborrne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.MobOrigin;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.DoubleConsumer;

/**
 * Melee and trident hits call lightning while the attacker is wet: the first hit on each target and every few hits
 * after it. The bolt is drawn with particles and sounds and its damage rides on the hit itself, so it starts no fire,
 * charges no creeper, converts no mob, powers no lightning rod and passes every protection and PvP check the hit
 * already passed. Any mob the hit can damage is struck; armor stands, minions and the attacker's own pets never are,
 * and only natural hostile mobs pay XP.
 */
public class SeaborneStormStrike extends SimpleAdaptation<SeaborneStormStrike.Config> {
  public static final Id ID = Id.adapt("seaborne/storm_strike");
  private static final int MAX_REMEMBERED_TARGETS = 32;
  private static final List<StrikeListener> STRIKE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, BiPredicate<PlayerRef, LivingRef>> WET_OVERRIDES = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> LIGHTNING_LISTENERS = new ConcurrentHashMap<>();
  /** Targets soaked for one player's strikes, by target. */
  private static final Map<UUID, Soak> SOAKED_BY = new ConcurrentHashMap<>();

  private final Map<UUID, Tally> tallies = playerState();
  private final ThreadLocal<int[]> posting = ThreadLocal.withInitial(() -> new int[1]);

  public SeaborneStormStrike() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.seaborn.storm_strike");
    setIcon(Id.minecraft("lightning_rod"));
  }


  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getDamage(level, false), 1), 1);
    statLore(v, getStrikeEvery(level, false), 2);
    statLore(v, Format.f(getDamage(level, true), 1), 3);
    statLore(v, getStrikeEvery(level, true), 4);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.LOWEST, ignoreCancelled = false)
  public void opened(EntityDamageByEntityEvent e) {
    posting.get()[0]++;
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void closed(EntityDamageByEntityEvent e) {
    int[] depth = posting.get();
    depth[0] = Math.max(0, depth[0] - 1);
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    Strike strike = resolve(e);
    if (strike == null) {
      return;
    }
    land(strike.attacker(), strike.target(), strike.level(), posting.get()[0] > 1, strike.weapon(),
        (double damage) -> e.setDamage(e.damage() + damage));
  }

  /**
   * Runs Storm Strike for a hit its own handler cannot see, at the attacker's level: wet gate, cadence, damage,
   * protection and player rules, capstone and masterwork arc. True when a bolt landed.
   */
  public boolean strikeAt(PlayerRef attacker, LivingRef target) {
    int level = getActiveLevel(attacker);
    if (level <= 0 || attacker.uuid().equals(target.uuid()) || target.isDead() || !canDamageTarget(attacker, target)) {
      return false;
    }
    return land(attacker, target, level, false, null, (double damage) -> AdaptApi.scheduler().runEntity(target,
        () -> AbilityDamage.deal(target, damage, attacker)));
  }

  /**
   * Storm Strike's effect-only bolt on {@code target} at the attacker's level, {@code damageFactor} times its damage,
   * with no wet gate and no cadence. False when the attacker lacks Storm Strike, the target is the attacker, their pet,
   * a minion or one Storm Strike never strikes, protection refuses, or a flag asks for something the bolt never does.
   */
  public boolean strike(PlayerRef attacker, LivingRef target, double damageFactor, Flags flags) {
    int level = getActiveLevel(attacker);
    if (level <= 0 || flags.fire() || flags.chargeCreepers() || flags.convert() || target.isDead()
        || attacker.uuid().equals(target.uuid()) || attacker.uuid().equals(target.tameOwner()) || Minions.isMinion(target)
        || !strikes(target) || !canDamageTarget(attacker, target)) {
      return false;
    }
    boolean thunder = SeaborneWet.isInThunderstorm(attacker);
    double damage = getDamage(level, thunder) * Math.max(0D, damageFactor);
    bolt(attacker, target, thunder);
    if (damage > 0D) {
      AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, attacker));
    }
    return true;
  }

  /** Calls {@code listener} after each bolt Storm Strike lands on a hit, the lent Maelstrom strike included. */
  public static Subscription onStrike(StrikeListener listener) {
    STRIKE_LISTENERS.add(listener);
    return () -> STRIKE_LISTENERS.remove(listener);
  }

  /** Also lets the wet gate pass for an attacker and target when {@code wet} holds; one per source, cancel to remove. */
  public static Subscription wetOverride(Id source, BiPredicate<PlayerRef, LivingRef> wet) {
    WET_OVERRIDES.put(source, wet);
    return () -> WET_OVERRIDES.remove(source, wet);
  }

  /** Calls {@code listener} for every bolt Storm Strike calls on a creature, arcs included; same key replaces. */
  public static void onLightning(Id key, BiConsumer<PlayerRef, LivingRef> listener) {
    LIGHTNING_LISTENERS.put(key, listener);
  }

  /** Lets {@code player}'s Storm Strike treat {@code target} as wet until {@code until}, epoch millis. */
  public static void soakedBy(UUID target, UUID player, long until) {
    long now = System.currentTimeMillis();
    SOAKED_BY.values().removeIf((Soak soak) -> soak.until() <= now);
    SOAKED_BY.put(target, new Soak(player, until));
  }

  private static boolean soakedFor(PlayerRef attacker, LivingRef target) {
    Soak soak = SOAKED_BY.get(target.uuid());
    return soak != null && soak.player().equals(attacker.uuid()) && System.currentTimeMillis() < soak.until();
  }

  private static boolean overridden(PlayerRef attacker, LivingRef target) {
    for (BiPredicate<PlayerRef, LivingRef> wet : WET_OVERRIDES.values()) {
      if (wet.test(attacker, target)) {
        return true;
      }
    }
    return false;
  }

  private boolean land(PlayerRef attacker, LivingRef target, int level, boolean chained, @Nullable ItemRef weapon,
                       DoubleConsumer applyDamage) {
    boolean reallyWet = SeaborneWet.isWet(attacker) || Stormlord.soaked(this, attacker, target);
    boolean overridden = !reallyWet && (soakedFor(attacker, target) || overridden(attacker, target));
    if ((!reallyWet && !overridden) || attacker.uuid().equals(target.tameOwner()) || Minions.isMinion(target)
        || !strikes(target)) {
      return false;
    }

    boolean thunder = SeaborneWet.isInThunderstorm(attacker);
    long now = System.currentTimeMillis();
    Tally tally = tallies.computeIfAbsent(attacker.uuid(), (UUID ignored) -> new Tally());
    if (!tally.hit(target.uuid(), now, getStrikeEvery(level, thunder), getConfig(), chained)) {
      return false;
    }

    double damage = getDamage(level, thunder);
    applyDamage.accept(damage);
    bolt(attacker, target, thunder);
    lightning(attacker, target);
    if (capstone(attacker)) {
      SeaborneWet.thunder(attacker.uuid());
    }
    if (masterworked(attacker)) {
      arc(attacker, target, damage, thunder);
    }
    addStat(attacker, "seaborne.storm-strike.strikes", 1);
    if (target.has(EntityTrait.ENEMY) && MobOrigin.paysKillReward(getSkill(), attacker, target)) {
      xp(attacker, target.location(), getConfig().xpPerStrike);
    }
    for (StrikeListener listener : STRIKE_LISTENERS) {
      listener.struck(attacker, target, damage, overridden, weapon);
    }
    return true;
  }

  private static void lightning(PlayerRef attacker, LivingRef target) {
    for (BiConsumer<PlayerRef, LivingRef> listener : LIGHTNING_LISTENERS.values()) {
      listener.accept(attacker, target);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tallies.remove(e.player().uuid());
  }

  /** A direct melee hit or a thrown trident's hit on a living target the attacker may damage; null otherwise. */
  private Strike resolve(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef target) || AbilityDamage.dealing() || AbilityDamage.fixed(e)) {
      return null;
    }
    PlayerRef attacker;
    ItemRef weapon;
    if (e.cause() == DamageCause.ENTITY_ATTACK && e.damager() instanceof PlayerRef melee) {
      attacker = melee;
      weapon = melee.inventory().mainHand();
    } else if (e.damager() instanceof ProjectileRef thrown && SeaborneTridents.TRIDENT.equals(thrown.type())
        && thrown.shooter() instanceof PlayerRef thrower && !RangedProjectiles.isCopy(thrown)) {
      attacker = thrower;
      weapon = thrown.item();
    } else {
      return null;
    }
    int level = getActiveLevel(attacker);
    if (level <= 0 || attacker.uuid().equals(target.uuid()) || !canDamageTarget(attacker, target)) {
      return null;
    }
    return new Strike(attacker, target, level, weapon);
  }

  private boolean strikes(LivingRef target) {
    if (target instanceof PlayerRef) {
      return getConfig().strikePlayers;
    }
    return !target.has(EntityTrait.ARMOR_STAND);
  }

  /** A lightning bolt that deals no damage of its own on the target, with sparks and a crack at its feet. */
  private void bolt(PlayerRef attacker, LivingRef target, boolean thunder) {
    Loc ground = target.location();
    target.world().strikeLightningEffect(ground.position());
    FxCue cue = new FxCue(SeaborneDeclarations.Cues.STORM, FxArgs.builder()
        .entity("from", attacker.uuid())
        .entity("to", target.uuid())
        .flag("thunder", thunder)
        .build());
    cue(ground.add(0D, 1D, 0D), cue, FxPriority.COMBAT, FxKind.AESTHETIC, attacker, (FxEmitter fx) -> fx
        .particle(Particles.FLASH, 1, 0D, 0D, 0D, 0D, 0D)
        .burst(Particles.ELECTRIC_SPARK, thunder ? 16 : 10, 0.4D)
        .chord(Sounds.ENTITY_LIGHTNING_BOLT_IMPACT, 0.7F, 1.4F, Sounds.ITEM_TRIDENT_THUNDER, thunder ? 0.5F : 0.3F, 1.6F));
  }

  /** Sends a second bolt from {@code target} to the nearest other hostile the attacker may hurt, for {@code damage}. */
  private void arc(PlayerRef attacker, LivingRef target, double damage, boolean thunder) {
    double radius = Math.max(0D, getConfig().masterworkArcRadius);
    Loc from = target.location();
    LivingRef nearest = null;
    double best = Double.MAX_VALUE;
    for (EntityRef entity : target.world().entitiesIn(Box.around(from.position(), radius, radius, radius),
        (EntityRef candidate) -> candidate instanceof LivingRef && candidate.has(EntityTrait.ENEMY))) {
      if (!(entity instanceof LivingRef living) || living.uuid().equals(target.uuid()) || !living.isValid() || living.isDead()
          || attacker.uuid().equals(living.tameOwner()) || Minions.isMinion(living) || !canDamageTarget(attacker, living)) {
        continue;
      }
      double distance = living.location().position().distanceSquared(from.position());
      if (distance <= radius * radius && distance < best) {
        best = distance;
        nearest = living;
      }
    }
    if (nearest == null) {
      return;
    }
    LivingRef struck = nearest;
    AdaptApi.scheduler().runEntity(struck, () -> {
      if (struck.isValid() && !struck.isDead()) {
        AbilityDamage.deal(struck, damage, attacker);
        bolt(attacker, struck, thunder);
        lightning(attacker, struck);
      }
    });
  }

  public double getDamage(int level, boolean thunder) {
    double damage = getConfig().damageAtLevelOne + (progress(level) * (getConfig().damageAtTopLevel - getConfig().damageAtLevelOne));
    return Math.max(0D, damage * (thunder ? Math.max(1D, getConfig().thunderDamageMultiplier) : 1D));
  }

  int getStrikeEvery(int level, boolean thunder) {
    double every = getConfig().strikeEveryAtLevelOne
        + (progress(level) * (getConfig().strikeEveryAtTopLevel - getConfig().strikeEveryAtLevelOne));
    int rounded = (int) Math.round(every) - (thunder ? Math.max(0, getConfig().thunderStrikeEveryReduction) : 0);
    return Math.max(Math.max(2, getConfig().minimumStrikeEvery), rounded);
  }

  private double progress(int level) {
    int max = getMaxLevel();
    return max <= 1 ? 1D : Math.max(0D, Math.min(1D, (level - 1D) / (max - 1D)));
  }

  private record Strike(PlayerRef attacker, LivingRef target, int level, @Nullable ItemRef weapon) {
  }

  private record Soak(UUID player, long until) {
  }

  /** What a pair bolt may do beyond its damage; Storm Strike's bolt does none of these, so only {@link #NONE} lands. */
  public record Flags(boolean fire, boolean chargeCreepers, boolean convert) {
    public static final Flags NONE = new Flags(false, false, false);
  }

  /** One landed Storm Strike bolt; {@code overridden} when only a soak or wet override let it through. */
  @FunctionalInterface
  public interface StrikeListener {
    void struck(PlayerRef attacker, LivingRef target, double damage, boolean overridden, @Nullable ItemRef weapon);
  }

  /**
   * One attacker's hit counts per target, forgetting a target after a quiet spell. A chained hit, one posted while
   * another damage event is still being posted on the same thread (a Globe of Pain share), keeps its own strike gap,
   * so it never takes the strike of the hit that set it off, whichever handler runs first.
   */
  static final class Tally {
    private final Map<UUID, Count> targets = new LinkedHashMap<>();
    private long lastStrikeAt;
    private long lastChainedStrikeAt;

    /** Counts a hit on {@code target} at {@code now}; true when it calls a strike. */
    synchronized boolean hit(UUID target, long now, int every, Config config, boolean chained) {
      forget(now, Math.max(1000L, config.targetMemoryMillis));
      Count count = targets.remove(target);
      if (count == null) {
        count = new Count();
      }
      targets.put(target, count);
      while (targets.size() > MAX_REMEMBERED_TARGETS) {
        Iterator<UUID> oldest = targets.keySet().iterator();
        oldest.next();
        oldest.remove();
      }
      count.lastHitAt = now;
      count.sinceStrike++;
      boolean due = count.struckAt == 0L || count.sinceStrike >= every;
      long lastOfKind = chained ? lastChainedStrikeAt : lastStrikeAt;
      if (!due || now - count.struckAt < Math.max(0L, config.targetStrikeGapMillis)
          || now - lastOfKind < Math.max(0L, config.strikeGapMillis)) {
        return false;
      }
      count.sinceStrike = 0;
      count.struckAt = now;
      if (chained) {
        lastChainedStrikeAt = now;
      } else {
        lastStrikeAt = now;
      }
      return true;
    }

    private void forget(long now, long memory) {
      targets.values().removeIf((Count count) -> now - count.lastHitAt > memory);
    }
  }

  private static final class Count {
    private int sinceStrike;
    private long lastHitAt;
    private long struckAt;
  }

  @ConfigDescription("While rain falls on you or you are in water, your melee and trident hits call lightning on the first hit against each target and every few hits after it; thunderstorms strike harder and more often.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Lightning damage added to the hit at level 1.", impact = "Higher values make every strike hit harder.")
    double damageAtLevelOne = 3;
    @ConfigDoc(value = "Lightning damage added to the hit at the top level.", impact = "Higher values reward higher levels more.")
    double damageAtTopLevel = 7;
    @ConfigDoc(value = "Damage multiplier while you stand in a thunderstorm's rain.", impact = "Higher values make thunderstorms more dangerous for your targets.")
    double thunderDamageMultiplier = 1.5;
    @ConfigDoc(value = "Hits on one target from one strike to the next at level 1; the first hit always strikes.", impact = "Lower values strike more often.")
    int strikeEveryAtLevelOne = 3;
    @ConfigDoc(value = "Hits on one target from one strike to the next at the top level.", impact = "Lower values strike more often at the top level.")
    int strikeEveryAtTopLevel = 2;
    @ConfigDoc(value = "Hits removed from the count in a thunderstorm.", impact = "Higher values make thunderstorms strike more often.")
    int thunderStrikeEveryReduction = 1;
    @ConfigDoc(value = "Fewest hits from one strike to the next; never below 2.", impact = "Higher values keep strikes from landing on back-to-back hits.")
    int minimumStrikeEvery = 2;
    @ConfigDoc(value = "Shortest time between two strikes on the same target, in milliseconds.", impact = "Higher values limit strikes on one target.")
    long targetStrikeGapMillis = 1500;
    @ConfigDoc(value = "Shortest time between two of your strikes, in milliseconds; strikes on hits your hits set off, such as Globe of Pain shares, keep their own count.", impact = "Higher values limit strikes against crowds.")
    long strikeGapMillis = 600;
    @ConfigDoc(value = "Time a target is remembered after your last hit on it, in milliseconds; after that the next hit counts as the first again.", impact = "Lower values let returning to a target strike again sooner.")
    long targetMemoryMillis = 20000;
    @ConfigDoc(value = "Seaborne XP for each strike on a natural hostile mob; strikes on other mobs and players pay none.", impact = "Higher values level Seaborne faster in storms.")
    double xpPerStrike = 4;
    @ConfigDoc(value = "Whether strikes land on other players where PvP is allowed.", impact = "True lets lightning hit players.")
    boolean strikePlayers = false;
    @ConfigDoc(value = "With Seaborne masterworked, how far a strike arcs to a second hostile, in blocks.", impact = "Higher values let the arc reach hostiles farther from the target.")
    double masterworkArcRadius = 4;

    public Config() {
      baseCost = 5;
      initialCost = 3;
      costFactor = 0.6;
      maxLevel = 5;
    }
  }
}
