package art.arcane.adapt.content.adaptation.tragoul.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBlood;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDrain;
import art.arcane.adapt.content.adaptation.tragoul.TragoulPreferences;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReactiveDamage;
import art.arcane.adapt.content.adaptation.tragoul.TragoulReflection;
import art.arcane.adapt.content.adaptation.tragoul.TragoulSiphon;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.ObjDoubleConsumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;

/**
 * Soul Siphon, Will of Pain and Thorns fused: every damage source attributed to you heals you, and whoever strikes you
 * is drained into your health and takes thorns damage back. Siphoned healing past full health, from natural mobs and
 * players only, fills a blood reservoir that other parts of the skill spend before your health; it drains while you are
 * out of combat.
 */
public class CrimsonTide extends SkillUpgrade<CrimsonTide.Config> implements TragoulBlood.Reservoir {
  public static final Id ID = Id.adapt("tragoul/upgrade/crimson_tide");
  /** The HUD key of the reservoir meter; anything else that moves the reservoir sends under it too. */
  public static final String RESERVOIR_KEY = "tragoul/reservoir";
  private static final double MAX_SIPHON_FACTOR = 2D;
  private static final Map<Id, ToDoubleBiFunction<PlayerRef, LivingRef>> SIPHON_FACTORS = new ConcurrentHashMap<>();
  private static final Map<Id, ToDoubleBiFunction<PlayerRef, LivingRef>> DRAIN_FACTORS = new ConcurrentHashMap<>();
  private static final List<HealScale> HEAL_SCALES = new CopyOnWriteArrayList<>();
  private static final List<Predicate<PlayerRef>> DRAIN_HOLDS = new CopyOnWriteArrayList<>();
  private static final Map<Id, ObjDoubleConsumer<PlayerRef>> OVERFLOWS = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> THORNS_LISTENERS = new ConcurrentHashMap<>();
  private static final List<ToDoubleFunction<PlayerRef>> THORNS_SCALES = new CopyOnWriteArrayList<>();

  private final Cooldowns reflectCooldowns = cooldowns();
  private final Map<UUID, Pool> pools = playerState();
  private final Map<UUID, Double> meters = playerState();
  private final TragoulSiphon siphon = new TragoulSiphon(this, playerState(), this::getHealPercent,
      this::getHealCapPerSecond, (PlayerRef player, double healed) -> {
        addStat(player, "tragoul.crimson-tide.health-siphoned", healed);
        cue(player, MutationCue.FIGHT);
        fought(player);
      }, this::overflow, (PlayerRef ignored) -> true, CrimsonTide::hitScale);
  private final TragoulDrain drain = new TragoulDrain(this, this::getDrainDamage, (PlayerRef player, double healed) -> {
    addStat(player, "tragoul.crimson-tide.health-drained", healed);
    cue(player, MutationCue.FIGHT);
  });

  public CrimsonTide() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("redstone_block"));
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, TragoulPreferences.PASSIVE);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getHealPercent(level), 0), 1);
    statLore(v, Format.f(getDrainDamage(level), 1), 2);
    statLore(v, Format.f(getReflectDamage(level), 1), 3);
    statLore(v, Format.f(getReservoirHealth(level) / 2D, 0), 4);
  }

  @Override
  public double draw(PlayerRef player, double amount) {
    Pool pool = pools.get(player.uuid());
    if (pool == null || !(amount > 0D)) {
      return 0D;
    }
    synchronized (pool) {
      settle(player, pool, System.currentTimeMillis());
      double taken = Math.min(pool.blood, amount);
      pool.blood -= taken;
      pool.held = Math.min(pool.held, pool.blood);
      showReservoir(player, pool);
      return taken;
    }
  }

  @Override
  public double blood(PlayerRef player) {
    Pool pool = pools.get(player.uuid());
    if (pool == null) {
      return 0D;
    }
    synchronized (pool) {
      settle(player, pool, System.currentTimeMillis());
      return pool.blood;
    }
  }

  @Override
  public double fill(PlayerRef player, double amount) {
    return store(player, amount, false);
  }

  /** As {@link #fill}, the blood stored kept out of the out-of-combat drain, and the player not marked in combat. */
  public double fillUndrained(PlayerRef player, double amount) {
    return store(player, amount, true);
  }

  private double store(PlayerRef player, double amount, boolean undrained) {
    int level = getActiveLevel(player);
    double capacity = getReservoirHealth(level);
    if (level <= 0 || capacity <= 0D || !(amount > 0D)) {
      return 0D;
    }
    long now = System.currentTimeMillis();
    Pool pool = pools.computeIfAbsent(player.uuid(), (UUID ignored) -> new Pool());
    synchronized (pool) {
      settle(player, pool, now);
      if (!undrained) {
        pool.lastCombat = now;
      }
      double before = pool.blood;
      pool.blood = Math.min(capacity, pool.blood + amount);
      double stored = pool.blood - before;
      if (undrained) {
        pool.held += stored;
      }
      if (stored > 0D) {
        addStat(player, "tragoul.crimson-tide.blood-stored", stored);
        showReservoir(player, pool);
      }
      return stored;
    }
  }

  /**
   * The reservoir as a blood-red meter beside the owner's hotbar, sent only to the owner, easing from the share last
   * shown to the share now stored. An empty reservoir takes the meter down.
   */
  private void showReservoir(PlayerRef player, Pool pool) {
    double capacity = getReservoirHealth(getActiveLevel(player));
    double share = capacity <= 0D ? 0D : Math.max(0D, Math.min(1D, pool.blood / capacity));
    Double shown = meters.get(player.uuid());
    if (shown != null && Math.abs(shown - share) < 1.0E-6D) {
      return;
    }
    ScreenPort screen = ScreenPort.current();
    if (share <= 0D) {
      meters.remove(player.uuid());
      if (shown != null) {
        screen.hud(player, HudWidgets.METER, meter(shown, 0D, 1));
      }
      return;
    }
    if (screen.hud(player, HudWidgets.METER, meter(shown == null ? share : shown, share, 0))) {
      meters.put(player.uuid(), share);
    }
  }

  private static FxArgs meter(double from, double value, int ticks) {
    return FxArgs.builder()
        .text(HudWidgets.KEY, RESERVOIR_KEY)
        .number(HudWidgets.FROM, from)
        .number(HudWidgets.VALUE, value)
        .color(HudWidgets.COLOR, SkillMaterial.TRAGOUL_BLOOD)
        .integer(HudWidgets.TICKS, ticks)
        .build();
  }

  /** Settles each stored pool out of combat and moves the meter down with it. */
  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    for (Map.Entry<UUID, Pool> entry : pools.entrySet()) {
      PlayerRef player = AdaptApi.platform().host().player(entry.getKey());
      if (player == null) {
        continue;
      }
      Pool pool = entry.getValue();
      synchronized (pool) {
        settle(player, pool, now);
        showReservoir(player, pool);
      }
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !meters.isEmpty();
  }

  private void fought(PlayerRef player) {
    Pool pool = pools.get(player.uuid());
    if (pool == null) {
      return;
    }
    long now = System.currentTimeMillis();
    synchronized (pool) {
      settle(player, pool, now);
      pool.lastCombat = now;
    }
  }

  private void settle(PlayerRef player, Pool pool, long now) {
    long interval = Math.max(1L, getConfig().bloodDrainIntervalMillis);
    long from = Math.max(pool.lastCombat + Math.max(0L, getConfig().combatWindowMillis), pool.drainedTo);
    if (now <= from) {
      return;
    }
    if (drainHeld(player)) {
      pool.drainedTo = now;
      return;
    }
    long steps = (now - from) / interval;
    if (steps > 0L) {
      pool.blood = Math.max(pool.held, pool.blood - (steps * Math.max(0D, getConfig().bloodDrainPerInterval)));
      pool.drainedTo = from + (steps * interval);
    }
  }

  private static boolean drainHeld(PlayerRef player) {
    for (Predicate<PlayerRef> hold : DRAIN_HOLDS) {
      if (hold.test(player)) {
        return true;
      }
    }
    return false;
  }

  /** Siphon overflow fills the reservoir; what neither health nor the reservoir could hold goes to the overflow listeners. */
  private void overflow(PlayerRef player, double amount) {
    double lost = amount - fill(player, amount);
    if (lost > 1.0E-9D) {
      for (ObjDoubleConsumer<PlayerRef> listener : OVERFLOWS.values()) {
        listener.accept(player, lost);
      }
    }
  }

  private static TragoulSiphon.HitScale hitScale(PlayerRef attacker, LivingRef victim, boolean farmed) {
    if (farmed) {
      return TragoulSiphon.HitScale.ONE;
    }
    double factor = 1D;
    for (ToDoubleBiFunction<PlayerRef, LivingRef> source : SIPHON_FACTORS.values()) {
      factor *= Math.max(0D, source.applyAsDouble(attacker, victim));
    }
    factor = Math.min(MAX_SIPHON_FACTOR, factor);
    double share = factor;
    double cap = factor;
    for (HealScale scale : HEAL_SCALES) {
      share *= Math.max(0D, scale.share().applyAsDouble(attacker));
      cap *= Math.max(0D, scale.cap().applyAsDouble(attacker));
    }
    return new TragoulSiphon.HitScale(share, cap);
  }

  /**
   * Heals {@code player} by up to {@code amount} inside Crimson Tide's per-second siphon cap and stores the rest of
   * what fits the cap in the reservoir. A farmed source pays nothing. Call on the player's thread; returns the health
   * restored.
   */
  public double siphon(PlayerRef player, double amount, boolean farmed) {
    return farmed ? 0D : siphon.grant(player, amount, false, true);
  }

  /** Keeps Crimson Tide from siphoning a hit a pair already healed from. */
  public static void skipSiphon(EntityDamageByEntityEvent e) {
    TragoulSiphon.skip(e);
  }

  /** Heals {@code player} by up to {@code amount} inside Crimson Tide's per-second siphon cap; nothing reaches the reservoir. */
  public double heal(PlayerRef player, double amount) {
    return siphon.grant(player, amount, false, false);
  }

  /** As {@link #heal}, named for callers that must stay inside the cap; returns the health restored. */
  public double healCapped(PlayerRef player, double amount) {
    return heal(player, amount);
  }

  /** True on this thread while Crimson Tide's siphon is setting a player's health. */
  public static boolean healing() {
    CrimsonTide tide = AdaptApi.content().adaptation(ID).filter(CrimsonTide.class::isInstance)
        .map(CrimsonTide.class::cast).orElse(null);
    return tide != null && tide.siphon.healing();
  }

  /** Multiplies the siphon share and per-second cap of a hit on a non-farmed mob; all factors together stop at 2. */
  public static Subscription siphonMultiplier(Id source, ToDoubleBiFunction<PlayerRef, LivingRef> factor) {
    SIPHON_FACTORS.put(source, factor);
    return () -> SIPHON_FACTORS.remove(source, factor);
  }

  /** Multiplies Crimson Tide's drain against a non-farmed attacker. */
  public static Subscription drainMultiplier(Id source, ToDoubleBiFunction<PlayerRef, LivingRef> factor) {
    DRAIN_FACTORS.put(source, factor);
    return () -> DRAIN_FACTORS.remove(source, factor);
  }

  /** Per-player multipliers on the siphon share and per-second cap; never applied to a farmed target. */
  public static Subscription healScale(ToDoubleFunction<PlayerRef> share, ToDoubleFunction<PlayerRef> cap) {
    HealScale scale = new HealScale(share, cap);
    HEAL_SCALES.add(scale);
    return () -> HEAL_SCALES.remove(scale);
  }

  /** The reservoir does not drain out of combat while {@code hold} is true for the player. */
  public static Subscription holdDrain(Predicate<PlayerRef> hold) {
    DRAIN_HOLDS.add(hold);
    return () -> DRAIN_HOLDS.remove(hold);
  }

  /** Told the siphoned healing that passed both full health and a full reservoir. */
  public static Subscription onOverflow(Id source, ObjDoubleConsumer<PlayerRef> overflow) {
    OVERFLOWS.put(source, overflow);
    return () -> OVERFLOWS.remove(source, overflow);
  }

  /** Told, on the owner's thread, each time Crimson Tide's thorns struck an attacker. */
  public static Subscription onThorns(Id source, BiConsumer<PlayerRef, LivingRef> struck) {
    THORNS_LISTENERS.put(source, struck);
    return () -> THORNS_LISTENERS.remove(source, struck);
  }

  /** Per-player multiplier on Crimson Tide's thorns damage. */
  public static Subscription thornsScale(ToDoubleFunction<PlayerRef> scale) {
    THORNS_SCALES.add(scale);
    return () -> THORNS_SCALES.remove(scale);
  }

  /**
   * Runs Crimson Tide's thorns and drain against {@code attacker} as if it had struck {@code owner}, under the same
   * reflection cooldown.
   */
  public void thornsFor(PlayerRef owner, LivingRef attacker) {
    int level = getActiveLevel(owner);
    if (level <= 0 || owner.uuid().equals(attacker.uuid())) {
      return;
    }
    fought(owner);
    reflect(owner, attacker, level);
    drain.drain(owner, attacker, drainDamage(owner, attacker, level));
  }

  private void reflect(PlayerRef p, LivingRef attacker, int level) {
    long cooldownMillis = (long) getConfig().reflectCooldownMillis;
    if (!reflectCooldowns.isReady(p.uuid(), cooldownMillis)) {
      return;
    }
    reflectCooldowns.mark(p.uuid(), cooldownMillis);
    double damage = getReflectDamage(level);
    for (ToDoubleFunction<PlayerRef> scale : THORNS_SCALES) {
      damage *= Math.max(0D, scale.applyAsDouble(p));
    }
    new TragoulReflection(this, (PlayerRef player, double dealt, boolean killed) -> {
      addStat(player, "tragoul.crimson-tide.damage-reflected", dealt);
      for (BiConsumer<PlayerRef, LivingRef> listener : THORNS_LISTENERS.values()) {
        listener.accept(player, attacker);
      }
    }).reflect(p, attacker, damage, getConfig().ignorePassiveMobs || preferenceEnabled(p, TragoulPreferences.PASSIVE));
  }

  private double drainDamage(PlayerRef defender, LivingRef attacker, int level) {
    double damage = getDrainDamage(level);
    if (DRAIN_FACTORS.isEmpty() || Mutations.farmed(defender, attacker)) {
      return damage;
    }
    for (ToDoubleBiFunction<PlayerRef, LivingRef> factor : DRAIN_FACTORS.values()) {
      damage *= Math.max(0D, factor.applyAsDouble(defender, attacker));
    }
    return damage;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    siphon.capture(e);
    if (DRAIN_FACTORS.isEmpty()) {
      drain.capture(e);
      return;
    }
    if (TragoulReactiveDamage.isActive() || e.finalDamage() <= 0D || !(e.entity() instanceof PlayerRef defender)) {
      return;
    }
    LivingRef attacker = TragoulDrain.resolveAttacker(e);
    int level = getActiveLevel(defender);
    if (attacker != null && level > 0 && !defender.uuid().equals(attacker.uuid())) {
      drain.drain(defender, attacker, drainDamage(defender, attacker, level));
    }
  }

  @Handle
  public void on(EntityDamageByEntityEvent e) {
    if (TragoulReactiveDamage.isActive() || !(e.entity() instanceof PlayerRef p)) {
      return;
    }
    fought(p);
    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      LivingRef attacker = TragoulReflection.attacker(e.damager());
      if (level > 0 && attacker != null) {
        reflect(p, attacker, level);
      }
    });
  }

  @Override
  public void unregister() {
    siphon.stop();
    drain.stop();
    for (UUID uuid : meters.keySet()) {
      PlayerRef player = AdaptApi.platform().host().player(uuid);
      if (player != null) {
        ScreenPort.current().hud(player, HudWidgets.METER, meter(0D, 0D, 1));
      }
    }
    meters.clear();
    pools.clear();
    super.unregister();
  }

  public double getHealPercent(int level) {
    return Math.max(0D, getConfig().healPercentBase + (level * getConfig().healPercentPerLevel));
  }

  public double getHealCapPerSecond(int level) {
    return Math.max(0.5D, getConfig().healCapPerSecondBase + (level * getConfig().healCapPerSecondPerLevel));
  }

  public double getDrainDamage(int level) {
    return Math.max(0D, getConfig().drainDamageBase + (level * getConfig().drainDamagePerLevel));
  }

  public double getReflectDamage(int level) {
    return Math.max(0D, getConfig().reflectDamageBase + (level * getConfig().reflectDamagePerLevel));
  }

  public double getReservoirHealth(int level) {
    return level <= 0 ? 0D : Math.max(0D, getConfig().reservoirHeartsBase + (level * getConfig().reservoirHeartsPerLevel)) * 2D;
  }

  private record HealScale(ToDoubleFunction<PlayerRef> share, ToDoubleFunction<PlayerRef> cap) {
  }

  private static final class Pool {
    private double blood;
    /** The part of {@link #blood} the out-of-combat drain leaves alone. */
    private double held;
    private long lastCombat;
    private long drainedTo;
  }

  @ConfigDescription("Damage you deal heals you, and attackers are drained into your health and take thorns damage.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Fraction of attributed damage returned as healing before level scaling.", impact = "Higher values heal more from every hit you deal.")
    double healPercentBase = 0.15;
    @ConfigDoc(value = "Healing fraction added per level.", impact = "Higher values reward higher levels more.")
    double healPercentPerLevel = 0.10;
    @ConfigDoc(value = "Most health siphoned per second before level scaling.", impact = "Lower values limit healing from rapid or multi-target damage.")
    double healCapPerSecondBase = 3.0;
    @ConfigDoc(value = "Siphon cap per second added per level.", impact = "Higher values let higher levels sustain more healing.")
    double healCapPerSecondPerLevel = 2.0;
    @ConfigDoc(value = "Life drained from each attacker before level scaling.", impact = "Higher values punish and heal more on every hit you take.")
    double drainDamageBase = 0.5;
    @ConfigDoc(value = "Drained life added per level.", impact = "Higher values reward higher levels more.")
    double drainDamagePerLevel = 0.5;
    @ConfigDoc(value = "Thorns damage reflected before level scaling.", impact = "Higher values hurt attackers more.")
    double reflectDamageBase = 1.5;
    @ConfigDoc(value = "Thorns damage added per level.", impact = "Higher values reward higher levels more.")
    double reflectDamagePerLevel = 1.5;
    @ConfigDoc(value = "Time between two thorns reflections, in milliseconds.", impact = "Lower values reflect more often against fast attackers.")
    double reflectCooldownMillis = 1000;
    @ConfigDoc(value = "Exclude passive and neutral mobs from reflected damage.", impact = "When enabled, neutral species are never hurt by the thorns.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Blood reservoir size in hearts before level scaling.", impact = "Higher values store more overflow healing.")
    double reservoirHeartsBase = 1;
    @ConfigDoc(value = "Blood reservoir hearts added per level.", impact = "Higher values reward higher levels more.")
    double reservoirHeartsPerLevel = 3;
    @ConfigDoc(value = "Time after your last hit dealt or taken before blood starts to drain, in milliseconds.", impact = "Higher values keep blood longer between fights.")
    long combatWindowMillis = 10000;
    @ConfigDoc(value = "Time between two drains of blood out of combat, in milliseconds.", impact = "Lower values drain the reservoir faster.")
    long bloodDrainIntervalMillis = 10000;
    @ConfigDoc(value = "Blood lost at each drain out of combat, in health points; 2 is one heart.", impact = "Higher values empty the reservoir faster.")
    double bloodDrainPerInterval = 2;
  }
}
