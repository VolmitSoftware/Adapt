package art.arcane.adapt.content.adaptation.axe.upgraded;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeShred;
import art.arcane.adapt.content.adaptation.axe.AxeSunder;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

/**
 * Sunder and Cleave fused: every axe swing strikes everything in a wide frontal arc, and the struck target and every
 * target the arc hits take a stack of armor shred.
 */
public class SunderingCleave extends SkillUpgrade<SunderingCleave.Config> {
  public static final Id ID = Id.adapt("axes/upgrade/sundering_cleave");

  /** Most shreds one swing draws; the other targets show only the arc. */
  static final int SHREDS_PER_SWING = 3;
  private static final Id AXE_SCRAPE = Id.minecraft("item.axe.scrape");
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> getConfig().ignorePassiveMobs);
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.of("adapt", "upgraded-axes-sundering-cleave"),
      (LivingRef target) -> { },
      (PlayerRef attacker) -> addStat(attacker, "axes.sundering-cleave.stacks-applied", 1));
  private static final List<BiConsumer<PlayerRef, Cleave>> CLEAVE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<ShredListener> SHRED_LISTENERS = new CopyOnWriteArrayList<>();
  private final Map<UUID, Long> suppressedArcs = new ConcurrentHashMap<>();

  public SunderingCleave() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("netherite_axe"));
    setInterval(9973);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, AxePreferences.IGNORE_PASSIVE, AxePreferences.PLAYERS);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, (int) Math.round(getHalfArcDegrees(level) * 2D) + "°", 1);
    statLore(v, Format.pc(getDamageShare(level), 0), 2);
    statLore(v, Format.f(getShredPerStack(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    long now = System.currentTimeMillis();
    if (arc.isCleaving(e.entity().uuid(), now)) {
      return;
    }

    MeleeContext combat = resolveMeleeContext(e,
        (ItemRef item) -> e.damager() instanceof PlayerRef attacker && AxesKit.countsAsAxe(attacker, item));
    if (combat == null) {
      return;
    }

    PlayerRef p = combat.attacker();
    LivingRef primary = combat.target();
    int level = combat.level();
    AtomicInteger budget = new AtomicInteger(SHREDS_PER_SWING);
    shredded(p, primary, mark(p, primary, level, 1, getConfig().shredDurationTicks), budget);
    cue(p, MutationCue.FIGHT);

    double secondary = e.damage() * getDamageShare(level);
    List<LivingRef> targets = secondary <= 0D || suppressed(p) ? List.of() : AxesKit.cleaveTargets(arc, p, primary);
    publish(p, new Cleave(e, primary, targets, secondary, level));
    strikeArc(p, primary, targets, secondary, level, (LivingRef struck) -> 1, budget, true);
  }

  /**
   * Strikes {@code targets} for {@code damage} each, shredding every one by {@code stacks} (players by at most one), and
   * draws the swing band when anything was struck.
   */
  private void strikeArc(PlayerRef p, LivingRef primary, List<LivingRef> targets, double damage, int level,
                         ToIntFunction<LivingRef> stacks, AtomicInteger budget, boolean wearAxe) {
    if (targets.isEmpty() || damage <= 0D) {
      return;
    }
    long now = System.currentTimeMillis();
    for (LivingRef target : targets) {
      arc.strike(target, p, damage, now, (LivingRef struck) -> {
        int added = struck instanceof PlayerRef ? Math.min(1, stacks.applyAsInt(struck)) : stacks.applyAsInt(struck);
        if (added > 0) {
          shredded(p, struck, mark(p, struck, level, added, getConfig().shredDurationTicks), budget);
        }
      });
    }

    int total = targets.size();
    AdaptApi.scheduler().runEntity(p, () -> {
      if (wearAxe) {
        damageHand(p, getConfig().durabilityCost);
      }
      addStat(p, "axes.sundering-cleave.targets-hit", total);
      xpOnMobs(p, targets, getConfig().xpPerTarget);
    });
    Loc feet = p.location();
    Vec3 look = p.eyeLocation().direction();
    double reach = AxeCleaveArc.reach(feet, primary, targets);
    double halfArc = getHalfArcDegrees(level);
    cue(feet, AxeCleaveArc.cue(AxesDeclarations.CUE_SUNDERING_ARC, look, p.leftHanded(), reach, halfArc, total),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> {
          AxeCleaveArc.fallbackArc(fallback, Particles.SCRAPE, look, reach, halfArc, 10);
          fallback.chord(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.7F, 0.8F, AXE_SCRAPE, 0.4F, 0.9F);
        });
  }

  /** Applies one shred stack at the attacker's level of this upgrade; false when they do not hold it. */
  public boolean shred(PlayerRef attacker, LivingRef target) {
    return shred(attacker, target, 1);
  }

  /**
   * Applies {@code added} shred stacks at once at the attacker's level of this upgrade, drawn as one flake burst;
   * false when they do not hold it.
   */
  public boolean shred(PlayerRef attacker, LivingRef target, int added) {
    int level = getActiveLevel(attacker);
    if (level <= 0) {
      return false;
    }
    int gained = mark(attacker, target, level, added, getConfig().shredDurationTicks);
    AxeShred.cue(this, AxesDeclarations.CUE_SUNDERING_SHRED, attacker, target, gained, false);
    return true;
  }

  /**
   * Adds {@code added} stacks to this upgrade's marks at the attacker's level, or at {@code fallbackArmorPerStack} and
   * {@code fallbackMaxStacks} when they do not hold it; true when a stack took hold.
   */
  public boolean shredAt(PlayerRef attacker, LivingRef target, int added, double fallbackArmorPerStack,
                         int fallbackMaxStacks) {
    int level = getActiveLevel(attacker);
    int gained = level > 0 ? mark(attacker, target, level, added, getConfig().shredDurationTicks)
        : mark(attacker, target, Math.max(1, fallbackMaxStacks), fallbackArmorPerStack, added, getConfig().shredDurationTicks);
    AxeShred.cue(this, AxesDeclarations.CUE_SUNDERING_SHRED, attacker, target, gained, false);
    return gained > 0;
  }

  /**
   * Brings the target up to {@code stacks} shred stacks lasting {@code durationTicks}, capped at the attacker's level of
   * this upgrade, or at their Sunder level (at least 1) without it. A target already at or above the count only has
   * its decay restarted. False when neither applies or nothing is held afterwards.
   */
  public boolean applyStacks(PlayerRef attacker, LivingRef target, int stacks, long durationTicks) {
    int duration = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, durationTicks));
    int level = getActiveLevel(attacker);
    int cap;
    double shred;
    if (level > 0) {
      cap = getMaxStacks(level);
      shred = getShredPerStack(level);
    } else {
      AxeSunder sunder = AxeSunder.of(getSkill());
      if (sunder == null) {
        return false;
      }
      int sunderLevel = Math.max(1, sunder.getActiveLevel(attacker));
      cap = sunder.getMaxStacks(sunderLevel);
      shred = sunder.getShredPerStack(sunderLevel);
    }
    int added = Math.min(stacks, cap) - marks.stacks(target);
    if (added > 0) {
      AxeShred.cue(this, AxesDeclarations.CUE_SUNDERING_SHRED, attacker, target,
          mark(attacker, target, cap, shred, added, duration), false);
    } else {
      marks.refresh(target, duration);
    }
    return marks.stacks(target) > 0;
  }

  /** Shred stacks {@code target} carries from this upgrade, whoever put them there. */
  public int stacks(PlayerRef attacker, LivingRef target) {
    return marks.stacks(target);
  }

  /** Restarts the decay of the target's shred without adding a stack. */
  public void refresh(PlayerRef attacker, LivingRef target) {
    marks.refresh(target, getConfig().shredDurationTicks);
  }

  /** Lifts every shred stack from {@code target} and its armor modifier. */
  public void reset(LivingRef target) {
    marks.reset(target);
  }

  /** Skips this upgrade's arc for the player's swings this tick, so a pair can strike its own. */
  public void suppressArc(PlayerRef player) {
    suppressedArcs.put(player.uuid(), AdaptApi.platform().host().currentTick());
  }

  private boolean suppressed(PlayerRef player) {
    Long tick = suppressedArcs.get(player.uuid());
    if (tick == null) {
      return false;
    }
    if (tick == AdaptApi.platform().host().currentTick()) {
      return true;
    }
    suppressedArcs.remove(player.uuid(), tick);
    return false;
  }

  /**
   * Runs this upgrade's arc for a hit not made with an axe: shreds {@code target}, then strikes up to {@code cap} others
   * in the arc of {@code level} for {@code damage} times {@code share}, under the same target, PvP and protection rules
   * as an axe swing. Returns the creatures struck.
   */
  public int cleave(PlayerRef attacker, LivingRef target, double damage, int level, double share, int cap) {
    int working = Math.max(1, level);
    AtomicInteger budget = new AtomicInteger(SHREDS_PER_SWING);
    shredded(attacker, target, mark(attacker, target, working, 1, getConfig().shredDurationTicks), budget);
    List<LivingRef> targets = arc.targets(attacker, target, getConfig().radius, getHalfArcDegrees(working),
        Math.min(Math.max(0, cap), getConfig().maxTargets), preferenceEnabled(attacker, AxePreferences.PLAYERS),
        ignoresPassive(attacker));
    strikeArc(attacker, target, targets, damage * share, working, (LivingRef struck) -> 1, budget, false);
    return targets.size();
  }

  /**
   * Strikes the creatures around {@code primary} inside an arc of {@code radius} and {@code halfArcDegrees} (180 for a
   * full turn), at most this upgrade's target cap, for {@code damage} times {@code damageShare} each, shredding each by
   * {@code shredStacks} (players by at most one). Returns the creatures struck; 0 without this upgrade.
   */
  public int sweep(PlayerRef attacker, LivingRef primary, double damage, double radius, double halfArcDegrees,
                   double damageShare, ToIntFunction<LivingRef> shredStacks) {
    int level = getActiveLevel(attacker);
    if (level <= 0) {
      return 0;
    }
    List<LivingRef> targets = arc.targets(attacker, primary, radius, Math.min(180D, halfArcDegrees),
        getConfig().maxTargets, preferenceEnabled(attacker, AxePreferences.PLAYERS), ignoresPassive(attacker));
    strikeArc(attacker, primary, targets, damage * damageShare, level, shredStacks,
        new AtomicInteger(SHREDS_PER_SWING), false);
    return targets.size();
  }

  /** Whether the arc skips passive and neutral mobs for the player, by config or by their preference. */
  public boolean ignoresPassive(PlayerRef player) {
    return getConfig().ignorePassiveMobs || preferenceEnabled(player, AxePreferences.IGNORE_PASSIVE);
  }

  /**
   * Calls {@code listener} once for every axe swing this upgrade handles, after the arc targets are found and before
   * the arc strikes them. The targets already passed the PvP, protection and passive rules; the list may be empty.
   */
  public static Subscription onCleave(BiConsumer<PlayerRef, Cleave> listener) {
    CLEAVE_LISTENERS.add(listener);
    return () -> CLEAVE_LISTENERS.remove(listener);
  }

  /** Calls {@code listener} each time this upgrade's marks gain stacks, from a swing, its arc or a hook. */
  public static Subscription onShred(ShredListener listener) {
    SHRED_LISTENERS.add(listener);
    return () -> SHRED_LISTENERS.remove(listener);
  }

  private static void publish(PlayerRef attacker, Cleave cleave) {
    for (BiConsumer<PlayerRef, Cleave> listener : CLEAVE_LISTENERS) {
      try {
        listener.accept(attacker, cleave);
      } catch (Throwable error) {
        AdaptApi.log().error("Sundering Cleave listener failed", error);
      }
    }
  }

  private int mark(PlayerRef attacker, LivingRef target, int level, int added, int durationTicks) {
    return mark(attacker, target, getMaxStacks(level), getShredPerStack(level), added, durationTicks);
  }

  private int mark(PlayerRef attacker, LivingRef target, int cap, double shred, int added, int durationTicks) {
    int before = marks.stacks(target);
    int gained = marks.apply(attacker, target, cap, shred, getConfig().toughnessShredPerStackRatio, durationTicks, added);
    if (gained > 0) {
      for (ShredListener listener : SHRED_LISTENERS) {
        try {
          listener.shredded(attacker, target, before, before + gained, cap, gained * shred);
        } catch (Throwable error) {
          AdaptApi.log().error("Sundering Cleave shred listener failed", error);
        }
      }
    }
    return gained;
  }

  /** Draws a swing's shred on {@code target} while the swing's budget lasts. */
  private void shredded(PlayerRef attacker, LivingRef target, int gained, AtomicInteger budget) {
    if (gained > 0 && budget.getAndDecrement() > 0) {
      AxeShred.cue(this, AxesDeclarations.CUE_SUNDERING_SHRED, attacker, target, gained, false);
    }
  }

  /** One swing: its hit, the struck target, the arc targets and the damage each arc target takes. */
  public record Cleave(EntityDamageByEntityEvent hit, LivingRef primary, List<LivingRef> arcTargets, double arcDamage,
                       int level) {
  }

  /** Hears shred stacks land: the count before and after, the cap they were capped at and the armor removed. */
  @FunctionalInterface
  public interface ShredListener {
    void shredded(PlayerRef attacker, LivingRef target, int before, int after, int cap, double armorRemoved);
  }

  @Override
  public void onTick() {
    arc.prune(System.currentTimeMillis());
  }

  @Override
  public void unregister() {
    arc.clear();
    marks.clear();
    suppressedArcs.clear();
    super.unregister();
  }

  public double getRadius() {
    return getConfig().radius;
  }

  public int getMaxTargets() {
    return getConfig().maxTargets;
  }

  public double getHalfArcDegrees(int level) {
    return getConfig().halfArcDegreesBase + (level * getConfig().halfArcDegreesPerLevel);
  }

  public double getDamageShare(int level) {
    return getConfig().damageShareBase + (level * getConfig().damageSharePerLevel);
  }

  public double getShredPerStack(int level) {
    return getConfig().shredPerStackBase + (level * getConfig().shredPerStackPerLevel);
  }

  public int getMaxStacks(int level) {
    return Math.max(1, getConfig().maxStacksBase + level);
  }

  @ConfigDescription("Axe swings strike everything in a frontal arc and shred armor on every target hit.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Exclude passive and neutral mobs from the arc and its shred.", impact = "When enabled, protected mobs are skipped. The struck target is unchanged.")
    public boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Half the arc width in degrees before level scaling.", impact = "Higher values widen the arc.")
    double halfArcDegreesBase = 45;
    @ConfigDoc(value = "Half-arc degrees added per level.", impact = "Higher values widen the arc faster with level.")
    double halfArcDegreesPerLevel = 10;
    @ConfigDoc(value = "Arc reach in blocks around the struck target.", impact = "Higher values reach enemies farther out.")
    public double radius = 4;
    @ConfigDoc(value = "Most extra targets one swing can hit.", impact = "Lower values cap damage and work in large crowds.")
    public int maxTargets = 16;
    @ConfigDoc(value = "Fraction of the swing's damage dealt to each arc target, before level scaling.", impact = "Higher values make the arc hit harder.")
    double damageShareBase = 0.45;
    @ConfigDoc(value = "Damage fraction added per level.", impact = "Higher values reward higher levels more.")
    double damageSharePerLevel = 0.15;
    @ConfigDoc(value = "Armor points removed per stack before level scaling.", impact = "Higher values strip more armor per hit.")
    double shredPerStackBase = 1.5;
    @ConfigDoc(value = "Armor points per stack added per level.", impact = "Higher values reward higher levels more.")
    double shredPerStackPerLevel = 0.75;
    @ConfigDoc(value = "Fraction of each stack's armor shred also removed from armor toughness.", impact = "Higher values bite harder against heavy armor; 0 leaves toughness alone.")
    double toughnessShredPerStackRatio = 0.5;
    @ConfigDoc(value = "Shred stacks a target can carry, before adding the level.", impact = "Higher values let repeated swings strip more armor.")
    int maxStacksBase = 2;
    @ConfigDoc(value = "Ticks a shred layer lasts after the last stack.", impact = "Higher values keep armor down longer between swings.")
    int shredDurationTicks = 120;
    @ConfigDoc(value = "Axe durability spent when the arc hits something.", impact = "Higher values wear the axe faster.")
    int durabilityCost = 1;
    @ConfigDoc(value = "Skill XP for each arc target hit.", impact = "Higher values reward fighting crowds.")
    double xpPerTarget = 4;
  }
}
