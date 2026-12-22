package art.arcane.adapt.content.adaptation.hunter.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToIntBiFunction;

/**
 * Predator Focus and Big Game Hunter fused: repeated hits on one target ramp your damage, large and boss mobs ramp
 * twice as fast and may give one more roll of their own drops, and the Tracker's Compass leads you to your prey.
 */
public class ApexPredator extends SkillUpgrade<ApexPredator.Config> {
  public static final Id ID = Id.adapt("hunter/upgrade/apex_predator");

  private static final Rgb APEX_RED = new Rgb(190, 40, 40);
  private static final DataKey<Byte> ROLLED_KEY = DataKey.adapt("hunter-quarry-rolled", DataCodecs.BYTE);
  private static final List<ToIntBiFunction<PlayerRef, EntityRef>> STEP_BONUSES = new CopyOnWriteArrayList<>();
  private static final List<ToIntBiFunction<PlayerRef, EntityDamageByEntityEvent>> HIT_LIMITS = new CopyOnWriteArrayList<>();
  private static final List<StackListener> STACK_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<ProjectileRule> PROJECTILE_RULES = new CopyOnWriteArrayList<>();
  private static final List<RampHook> RAMP_HOOKS = new CopyOnWriteArrayList<>();
  private static final List<RampRules> RAMP_RULES = new CopyOnWriteArrayList<>();
  private static final Map<Id, ToIntBiFunction<PlayerRef, LivingRef>> RAMP_SCALES = new ConcurrentHashMap<>();
  private static final Map<Id, RampPolicy> RESET_POLICIES = new ConcurrentHashMap<>();
  public final HunterRamp ramps = new HunterRamp(playerState());
  private final Map<UUID, Set<UUID>> quarries = playerState();
  private final TrackersCompass compass;

  public ApexPredator() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("crossbow"));
    setInterval(500);
    compass = registerTool(new TrackersCompass(this));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getPerStackBonus(level), 0), 1);
    statLore(v, getRampCap(level), 2);
    statLore(v, Math.max(1, getConfig().bigGameStacksPerHit), 3);
    statLore(v, Format.pc(getExtraRollChance(level), 0), 4);
    statLore(v, (int) getCompassRange(level), 5);
    statLore(v, getKindsRemembered(level), 6);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!HunterRamp.ramps(e)) {
      return;
    }
    AttackContext attack = resolveAttackContext(e);
    if (attack != null) {
      PlayerRef p = attack.attacker();
      EntityRef target = attack.target();
      if (attack.level() >= getConfig().quarryLevel && !(target instanceof PlayerRef) && TrackersCompass.special(target)) {
        markQuarry(p, target);
      }
      ramped(e, p, target, attack.level(), getPerStackBonus(attack.level()), getConfig().decayMillis);
    } else if (!PROJECTILE_RULES.isEmpty()) {
      projectile(e);
    }
  }

  /** A projectile hit by the player builds and uses the same ramp at the rules' share of the per-stack bonus. */
  private void projectile(EntityDamageByEntityEvent e) {
    ProjectileContext shot = resolveProjectileContext(e);
    if (shot == null) {
      return;
    }
    PlayerRef p = shot.attacker();
    double share = 0D;
    long decay = getConfig().decayMillis;
    for (ProjectileRule rule : PROJECTILE_RULES) {
      if (rule.passive(p, shot.projectile(), shot.target())) {
        return;
      }
      double ruleShare = rule.share(p, shot.projectile(), shot.level());
      if (ruleShare > 0D) {
        share = Math.max(share, ruleShare);
        decay = Math.max(decay, rule.decayMillis(p));
      }
    }
    if (share > 0D) {
      ramped(e, p, shot.target(), shot.level(), getPerStackBonus(shot.level()) * share, decay);
    }
  }

  private void ramped(EntityDamageByEntityEvent e, PlayerRef p, EntityRef target, int level, double perStackBonus,
                      long baseDecay) {
    int baseCap = getRampCap(level);
    int cap = baseCap + capBonus(p, target);
    long decay = decayMillis(p, target, baseDecay);
    long now = System.currentTimeMillis();
    int stacks = rampHit(p, target, cap, step(p, target), decay, now);
    HudStatus.duration(p.uuid(), this, now, decay, stacks, cap);
    HunterRamp.reticle(p, target, stacks, cap, decay);
    if (target instanceof LivingRef living) {
      for (StackListener listener : STACK_LISTENERS) {
        listener.stacked(p, living, stacks);
      }
    }

    double multiplier = multiplier(e, p, target, stacks, baseCap, perStackBonus);
    if (multiplier <= 1.0D) {
      return;
    }

    e.setDamage(e.damage() * multiplier);
    addStat(p, "hunter.apex-predator.ramped-hits", 1);
    xpSilentOn(p, target, getConfig().xpPerRampedHit);
    cue(p, MutationCue.FIGHT);
    if (stacks >= cap) {
      cue(target.location().add(0, target.height() * 0.5D, 0), FxCue.of(HunterFidelity.CUE_FOCUS_LOCK), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter emitter) -> emitter
          .dustBurst(APEX_RED, 10, 0.35D, 1.3F)
          .particle(Particles.CRIT, 6, 0, 0.25D, 0, 0.3D, 0.0D));
    }
  }

  /** One ramped hit, with reset policies and ramp hooks consulted when the ramp would start over on a new target. */
  private int rampHit(PlayerRef p, EntityRef target, int cap, int step, long decay, long now) {
    UUID id = p.uuid();
    boolean fresh = ramps.stacks(id, target.uuid(), decay, now) <= 0;
    if (fresh && (!RESET_POLICIES.isEmpty() || !RAMP_HOOKS.isEmpty())) {
      int kept = carried(p, target, decay, now);
      if (kept > 0) {
        ramps.set(id, target.uuid(), Math.min(cap, kept), now);
        fresh = false;
      }
    }
    int stacks = ramps.hit(id, target.uuid(), cap, step, decay, now);
    if (fresh && !RAMP_HOOKS.isEmpty() && target instanceof LivingRef living) {
      for (RampHook hook : RAMP_HOOKS) {
        stacks = Math.max(stacks, Math.min(cap, hook.start(p, living, stacks)));
      }
      ramps.set(id, target.uuid(), stacks, now);
    }
    return stacks;
  }

  /** The stacks a target change keeps from the previous target, 0 when the ramp starts over. */
  private int carried(PlayerRef p, EntityRef target, long decay, long now) {
    UUID previous = ramps.target(p.uuid(), decay, now);
    if (previous == null || previous.equals(target.uuid())) {
      return 0;
    }
    int held = ramps.stacks(p.uuid(), previous, decay, now);
    if (held <= 0) {
      return 0;
    }
    int kept = 0;
    for (RampPolicy policy : RESET_POLICIES.values()) {
      kept = Math.max(kept, Math.min(held, policy.onTargetChange(p, target, held)));
    }
    if (kept < held && target instanceof LivingRef to
        && AdaptApi.platform().host().entity(previous) instanceof LivingRef from) {
      for (RampHook hook : RAMP_HOOKS) {
        if (hook.carry(p, from, to)) {
          return held;
        }
      }
    }
    return kept;
  }

  private int step(PlayerRef p, EntityRef target) {
    int scale = 1;
    if (target instanceof LivingRef living) {
      for (ToIntBiFunction<PlayerRef, LivingRef> rampScale : RAMP_SCALES.values()) {
        scale = Math.max(scale, rampScale.applyAsInt(p, living));
      }
    }
    int step = stacksPerHit(target) * scale;
    for (ToIntBiFunction<PlayerRef, EntityRef> bonus : STEP_BONUSES) {
      step += Math.max(0, bonus.applyAsInt(p, target));
    }
    return step;
  }

  private int capBonus(PlayerRef p, EntityRef target) {
    if (target instanceof PlayerRef) {
      return 0;
    }
    int bonus = 0;
    for (RampRules rules : RAMP_RULES) {
      bonus += Math.max(0, rules.capBonus(p, target));
    }
    return bonus;
  }

  private long decayMillis(PlayerRef p, EntityRef target, long base) {
    long decay = base;
    for (RampPolicy policy : RESET_POLICIES.values()) {
      decay = Math.max(decay, policy.idleMillis(p, base));
    }
    for (RampRules rules : RAMP_RULES) {
      decay += Math.max(0L, rules.decayBonusMillis(p, target));
    }
    return decay;
  }

  /** The damage multiplier for {@code stacks}, with stacks past {@code baseCap} worth the rules' overcap share. */
  private double multiplier(EntityDamageByEntityEvent e, PlayerRef p, EntityRef target, int stacks, int baseCap,
                            double perStackBonus) {
    int used = stacks;
    for (ToIntBiFunction<PlayerRef, EntityDamageByEntityEvent> limit : HIT_LIMITS) {
      used = Math.min(used, Math.max(1, limit.applyAsInt(p, e)));
    }
    int normal = Math.min(used, baseCap);
    double share = 0D;
    for (RampRules rules : RAMP_RULES) {
      share = Math.max(share, rules.overcapShare(p, target));
    }
    return HunterRamp.damageMultiplier(normal, perStackBonus) + (used - normal) * Math.max(0D, perStackBonus) * share;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || victim instanceof PlayerRef || GolemKillCredit.isGolemKill(victim)
        || !hasActiveAdaptation(killer) || !canDamageTarget(killer, victim) || Mutations.farmed(killer, victim)) {
      return;
    }

    compass.recordKill(killer, victim.type());
    if (!HunterBigGameHunter.isLargeQuarry(victim) || victim.data().has(ROLLED_KEY)) {
      return;
    }
    victim.data().set(ROLLED_KEY, (byte) 1);
    if (ThreadLocalRandom.current().nextDouble() >= getExtraRollChance(getActiveLevel(killer))) {
      return;
    }
    List<ItemRef> roll = HunterBigGameHunter.extraRoll(victim, killer);
    if (roll.isEmpty()) {
      return;
    }
    for (ItemRef drop : roll) {
      if (drop != null && !drop.isEmpty()) {
        e.drops().add(drop.copy());
      }
    }
    addStat(killer, "hunter.apex-predator.extra-rolls", 1);
    cue(killer, MutationCue.BOON);
    cue(victim.location().add(0, victim.height() * 0.5D, 0), FxCue.of(HunterFidelity.CUE_APEX_KILL), FxPriority.COMBAT, FxKind.AESTHETIC, killer, (FxEmitter emitter) -> emitter
        .dustBurst(APEX_RED, 14, 0.6D, 1.4F)
        .particle(Particles.GLOW, 6, 0, 0.5D, 0, 0.4D, 0));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    quarries.remove(e.player().uuid());
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player == null || compass.level(player) <= 0 || !compass.held(player)) {
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> {
        int level = compass.level(player);
        if (level > 0) {
          compass.track(player, level, quarries(player));
        }
      });
    }
  }

  private Set<UUID> quarries(PlayerRef player) {
    Set<UUID> marked = quarries.get(player.uuid());
    if (marked == null) {
      return Set.of();
    }
    synchronized (marked) {
      return Set.copyOf(marked);
    }
  }

  /** The nearest prey whose blood trail the hunter can see through Stalker's Trail, or null. */
  EntityRef trailedPrey(PlayerRef hunter) {
    Skill<?> skill = getSkill();
    if (skill == null) {
      return null;
    }
    for (Adaptation<?> adaptation : skill.getUpgrades()) {
      if (adaptation instanceof StalkersTrail trail) {
        return trail.trailedPrey(hunter);
      }
    }
    return null;
  }

  void compassSet(PlayerRef player) {
    addStat(player, "hunter.apex-predator.kinds-tracked", 1);
    cue(player, MutationCue.WORK);
  }

  private void markQuarry(PlayerRef player, EntityRef target) {
    Set<UUID> marked = quarries.computeIfAbsent(player.uuid(), (UUID ignored) -> new LinkedHashSet<>());
    synchronized (marked) {
      marked.remove(target.uuid());
      marked.add(target.uuid());
      while (marked.size() > Math.max(1, getConfig().maxQuarries)) {
        marked.remove(marked.iterator().next());
      }
    }
  }

  /** Counts a pet's bite on {@code target} into its owner's ramp; the stacks it now holds, 0 without this upgrade. */
  public int petHit(PlayerRef owner, EntityRef target) {
    int level = getActiveLevel(owner);
    if (level <= 0) {
      return 0;
    }
    int stacks = ramps.hit(owner.uuid(), target.uuid(), getRampCap(level), stacksPerHit(target), getConfig().decayMillis,
        System.currentTimeMillis());
    reticle(owner, target, stacks);
    return stacks;
  }

  /** Adds {@code stacks} to the player's ramp on {@code target}, switching to it, capped; the new count, 0 without this. */
  public int grant(PlayerRef player, LivingRef target, int stacks) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return 0;
    }
    long now = System.currentTimeMillis();
    int granted = Math.min(getRampCap(level), ramps.stacks(player.uuid(), target.uuid(), getConfig().decayMillis, now)
        + Math.max(0, stacks));
    ramps.set(player.uuid(), target.uuid(), granted, now);
    reticle(player, target, granted);
    return granted;
  }

  /** Sets the player's ramp on {@code target} to {@code stacks}, up to the cap, and draws the reticle; 0 without this. */
  public int seedStacks(PlayerRef p, LivingRef target, int stacks) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return 0;
    }
    int seeded = Math.min(getRampCap(level), Math.max(0, stacks));
    ramps.set(p.uuid(), target.uuid(), seeded, System.currentTimeMillis());
    reticle(p, target, seeded);
    return seeded;
  }

  /** Puts the player's ramp on {@code target} at its top step. */
  public void setRampMax(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    if (level > 0) {
      seedStacks(player, target, getRampCap(level));
    }
  }

  /** For {@code ticks} the ramp neither lapses nor resets on the first hit on another target; adds no stacks. */
  public void hold(PlayerRef player, int ticks) {
    ramps.hold(player.uuid(), System.currentTimeMillis() + Math.max(0, ticks) * 50L);
  }

  /** The player's stacks on {@code target} do not decay before {@code untilMillis}. */
  public void holdDecay(UUID player, UUID target, long untilMillis) {
    ramps.holdDecay(player, target, untilMillis);
  }

  /** Extra stacks each ramped hit adds, summed over providers; providers return 0 for players unless a row allows it. */
  public static Subscription stepBonus(ToIntBiFunction<PlayerRef, EntityRef> extraStacks) {
    STEP_BONUSES.add(extraStacks);
    return () -> STEP_BONUSES.remove(extraStacks);
  }

  /** Caps the stacks one hit's multiplier uses; the stored stacks stay as they are. The lowest limit wins. */
  public static Subscription hitStackLimit(ToIntBiFunction<PlayerRef, EntityDamageByEntityEvent> maxStacks) {
    HIT_LIMITS.add(maxStacks);
    return () -> HIT_LIMITS.remove(maxStacks);
  }

  /** Told the ramp count after each ramped hit on a living target. */
  public static Subscription onStacks(StackListener listener) {
    STACK_LISTENERS.add(listener);
    return () -> STACK_LISTENERS.remove(listener);
  }

  /** Lets projectile hits the player shot build and use the ramp. */
  public static Subscription projectileRamp(ProjectileRule rule) {
    PROJECTILE_RULES.add(rule);
    return () -> PROJECTILE_RULES.remove(rule);
  }

  /** Per-hit cap bonus, decay bonus and overcap share; the cap bonus never applies against players. */
  public static Subscription rampRules(RampRules rules) {
    RAMP_RULES.add(rules);
    return () -> RAMP_RULES.remove(rules);
  }

  /**
   * Consulted when the ramp starts on a new target (raise the start) and when the target changes (keep the stacks).
   * One hook per class: registering a hook of the same class replaces it.
   */
  public static void ramp(RampHook hook) {
    RAMP_HOOKS.removeIf((RampHook existing) -> existing.getClass() == hook.getClass());
    RAMP_HOOKS.add(hook);
  }

  /** Multiplies the stacks a hit adds against a target by {@code step} (1 is normal); the largest factor wins. */
  public static void rampScale(Id owner, ToIntBiFunction<PlayerRef, LivingRef> step) {
    RAMP_SCALES.put(owner, step);
  }

  /** Lets a target change keep stacks and the idle reset wait longer; keyed so one owner holds one policy. */
  public static void resetPolicy(Id key, RampPolicy policy) {
    RESET_POLICIES.put(key, policy);
  }

  public interface StackListener {
    void stacked(PlayerRef owner, LivingRef target, int stacks);
  }

  public interface RampHook {
    /** The stacks a new ramp on {@code target} starts at; return {@code stacks} to leave it. */
    int start(PlayerRef p, LivingRef target, int stacks);

    /** True to keep the stacks when the ramp moves from {@code from} to {@code to}. */
    boolean carry(PlayerRef p, LivingRef from, LivingRef to);
  }

  public interface RampRules {
    int capBonus(PlayerRef p, EntityRef target);

    long decayBonusMillis(PlayerRef p, EntityRef target);

    /** What a stack past the normal cap is worth, as a share of a normal stack. */
    double overcapShare(PlayerRef p, EntityRef target);
  }

  public interface RampPolicy {
    /** The stacks kept when the ramp moves to {@code next}; 0 starts over. */
    int onTargetChange(PlayerRef p, EntityRef next, int stacks);

    /** The idle time before the ramp resets, given the {@code base} window. */
    long idleMillis(PlayerRef p, long base);
  }

  public interface ProjectileRule {
    /** Share of the melee per-stack bonus the shooter's projectile hits use; 0 when the rule does not apply. */
    double share(PlayerRef shooter, ProjectileRef projectile, int level);

    /** Decay window for the shooter's projectile hits. */
    long decayMillis(PlayerRef shooter);

    /** True for a hit that neither adds to nor resets the ramp, such as a pierce hit on another target. */
    default boolean passive(PlayerRef shooter, ProjectileRef projectile, LivingRef target) {
      return false;
    }
  }

  /** Draws the focus reticle for the player's ramp of {@code stacks} on {@code target}. */
  public void reticle(PlayerRef player, EntityRef target, int stacks) {
    HunterRamp.reticle(player, target, stacks, getRampCap(Math.max(1, getActiveLevel(player))), getConfig().decayMillis);
  }

  int stacksPerHit(EntityRef target) {
    return HunterBigGameHunter.isLargeQuarry(target) ? Math.max(1, getConfig().bigGameStacksPerHit) : 1;
  }

  public double getPerStackBonus(int level) {
    return getConfig().perStackBonusBase + (level * getConfig().perStackBonusPerLevel);
  }

  public long getDecayMillis() {
    return getConfig().decayMillis;
  }

  public int getRampCap(int level) {
    return Math.max(1, getConfig().rampCapBase + (level * getConfig().rampCapPerLevel));
  }

  double getExtraRollChance(int level) {
    return Math.min(1D, Math.max(0D, getConfig().extraRollChanceBase + (level * getConfig().extraRollChancePerLevel)));
  }

  double getCompassRange(int level) {
    return Math.max(0D, getConfig().compassRangePerLevel * level);
  }

  int getKindsRemembered(int level) {
    int[] kinds = getConfig().kindsRememberedByLevel;
    if (kinds == null || kinds.length == 0) {
      return 1;
    }
    return Math.max(1, kinds[Math.max(0, Math.min(kinds.length, level) - 1)]);
  }

  @ConfigDescription("Repeated hits on one target ramp your damage, big game rolls its drops again, and a compass tracks your prey.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "Bonus damage per ramp stack before level scaling.", impact = "Higher values make every stack hit harder.")
    double perStackBonusBase = 0.06;
    @ConfigDoc(value = "Bonus damage per ramp stack added per level.", impact = "Higher values reward higher levels more.")
    double perStackBonusPerLevel = 0.02;
    @ConfigDoc(value = "Ramp stack cap before level scaling.", impact = "Higher values let the ramp climb further.")
    int rampCapBase = 4;
    @ConfigDoc(value = "Ramp stack cap added per level.", impact = "Higher values let higher levels climb further.")
    int rampCapPerLevel = 2;
    @ConfigDoc(value = "Stacks gained per hit on large and boss mobs.", impact = "Higher values ramp faster against big game.")
    int bigGameStacksPerHit = 2;
    @ConfigDoc(value = "Milliseconds without a hit before the ramp resets.", impact = "Higher values forgive slower attacks.")
    long decayMillis = 3500;
    @ConfigDoc(value = "Silent skill XP for each ramped hit.", impact = "Higher values reward sustained focus.")
    double xpPerRampedHit = 2;
    @ConfigDoc(value = "Chance of one more roll of a large or boss mob's own drops before level scaling.", impact = "Higher values give big game extra loot more often.")
    double extraRollChanceBase = 0.1;
    @ConfigDoc(value = "Extra roll chance added per level.", impact = "Higher values reward higher levels more.")
    double extraRollChancePerLevel = 0.2;
    @ConfigDoc(value = "Tracker's Compass range per level, in blocks.", impact = "Higher values find prey farther away in loaded chunks.")
    double compassRangePerLevel = 64;
    @ConfigDoc(value = "Kinds one Tracker's Compass remembers, from level 1 upward.", impact = "Higher values let you switch between more kinds.")
    int[] kindsRememberedByLevel = {1, 3, 6};
    @ConfigDoc(value = "Level from which the compass tracks bosses and named mobs you have hit.", impact = "Lower values unlock quarry tracking sooner.")
    int quarryLevel = 3;
    @ConfigDoc(value = "Bosses and named mobs remembered per player for the compass.", impact = "Higher values keep more quarries tracked.")
    int maxQuarries = 4;
    @ConfigDoc(value = "Killed kinds a compass offers in its menu.", impact = "Higher values keep a longer list.")
    int maxKilledKinds = 18;
    @ConfigDoc(value = "Hunger points paid each time the compass is set to a kind.", impact = "Higher values make setting a kind cost more food.")
    int setHungerCost = 1;
  }
}
