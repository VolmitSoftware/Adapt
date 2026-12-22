package art.arcane.adapt.content.adaptation.axe.upgraded;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.axe.AxePreferences;
import art.arcane.adapt.content.adaptation.axe.AxeSmash;
import art.arcane.adapt.content.adaptation.axe.AxeThrow;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/**
 * Axe Ground Smash and Throwing Axe fused: a thrown axe smashes the ground where it lands, damaging and throwing back
 * everything around the impact, then flies back to the thrower.
 */
public class Worldsplitter extends SkillUpgrade<Worldsplitter.Config> {
  public static final Id ID = Id.adapt("axes/upgrade/worldsplitter");
  private static final Predicate<LivingRef> ALL = (LivingRef target) -> true;
  private static final List<ThrowListener> THROW_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<ThrowHit> HIT_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, AxeThrownListener> THROWN_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<Id, SmashShaper> SMASH_SHAPERS = new ConcurrentHashMap<>();
  private static final Map<Id, ToIntFunction<PlayerRef>> PIERCES = new ConcurrentHashMap<>();
  private static final List<BiFunction<PlayerRef, List<LivingRef>, List<LivingRef>>> RETURN_EXTRAS =
      new CopyOnWriteArrayList<>();
  private static final FxArgs HEAVY = FxArgs.builder().flag("heavy", true).build();

  private final AxeSmash smasher = new AxeSmash(this,
      (PlayerRef player, List<LivingRef> hits) -> {
        addStat(player, "axes.worldsplitter.mobs-hit", hits.size());
        xpOnMobs(player, hits, getConfig().xpPerSmashTarget);
      });
  public final AxeThrow throwing = new AxeThrow(this, cooldowns(), new AxeThrow.Rules() {
    @Override
    public AxeThrow.Toss toss(int level, Id axe) {
      return new AxeThrow.Toss(getCooldownMillis(level), AxeThrow.meleeBaseDamage(axe) * getDamageMultiplier(level),
          getConfig().throwSpeed, true, getDurabilityCost(), getConfig().maxFlightTicks);
    }

    @Override
    public boolean ignorePassiveMobs() {
      return getConfig().ignorePassiveMobs;
    }

    @Override
    public void thrown(PlayerRef player) {
      addStat(player, "axes.worldsplitter.thrown", 1);
    }

    @Override
    public void hit(PlayerRef owner, LivingRef target) {
      addStat(owner, "axes.worldsplitter.hits", 1);
      xpOn(owner, target, getConfig().xpPerHit);
    }

    @Override
    public void landed(PlayerRef owner, UUID axe, Loc impact, boolean quiet) {
      smash(owner, axe, impact, quiet);
    }

    @Override
    public boolean reportsLanding() {
      return true;
    }

    @Override
    public int pierces(PlayerRef owner) {
      int most = 0;
      for (ToIntFunction<PlayerRef> pierce : PIERCES.values()) {
        try {
          most = Math.max(most, pierce.applyAsInt(owner));
        } catch (Throwable error) {
          AdaptApi.log().error("Worldsplitter pierce contribution failed", error);
        }
      }
      return most;
    }

    @Override
    public void launched(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot) {
      for (AxeThrownListener listener : THROWN_LISTENERS.values()) {
        try {
          listener.thrown(player, axe, direction, sourceSlot);
        } catch (Throwable error) {
          AdaptApi.log().error("Worldsplitter throw listener failed", error);
        }
      }
    }

    @Override
    public void landedHit(PlayerRef owner, LivingRef target, boolean returning, boolean killed) {
      publishHit(owner, target, returning ? Phase.RETURN : Phase.OUTBOUND, killed);
    }

    @Override
    public List<LivingRef> returnTargets(PlayerRef owner, List<LivingRef> path) {
      if (RETURN_EXTRAS.isEmpty()) {
        return path;
      }
      List<LivingRef> targets = new ArrayList<>(path);
      Set<UUID> seen = new HashSet<>();
      seen.add(owner.uuid());
      for (LivingRef target : path) {
        seen.add(target.uuid());
      }
      for (BiFunction<PlayerRef, List<LivingRef>, List<LivingRef>> extra : RETURN_EXTRAS) {
        List<LivingRef> added = extra.apply(owner, List.copyOf(path));
        if (added == null) {
          continue;
        }
        for (LivingRef target : added) {
          if (target != null && !target.isDead() && seen.add(target.uuid())) {
            targets.add(target);
          }
        }
      }
      return targets;
    }

    @Override
    public void launchFx(PlayerRef owner, Loc spawn, Vec3 direction, ProjectileRef axe, int flightTicks) {
      FxAttach trail = Fx.attach(Worldsplitter.this, axe, new FxCue(AxesDeclarations.CUE_THROW_TRAIL, HEAVY), FxKind.AESTHETIC, owner);
      if (trail.active()) {
        AdaptApi.scheduler().runEntity(axe, trail::end, flightTicks, trail::end);
      } else {
        timeline(axe, FxKind.AESTHETIC, owner)
            .duration(flightTicks)
            .priority(FxPriority.TRAIL)
            .cullRadius(40)
            .frame((f, tick, progress) -> f.particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.08D, 0.0D))
            .start();
      }
    }

    @Override
    public void breakFx(PlayerRef owner, Loc impact) {
      Fx.cue(Worldsplitter.this, impact, new FxCue(AxesDeclarations.CUE_AXE_SHATTER, HEAVY),
          FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.burst(Particles.SMOKE, 6, 0.25D));
    }

    @Override
    public void hitFx(PlayerRef owner, LivingRef target) {
      Fx.cue(Worldsplitter.this, target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(AxesDeclarations.CUE_THROW_HIT, FxArgs.builder().flag("heavy", true)
              .vector("direction", AxeThrow.hitDirection(owner, target)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.burst(Particles.CRIT, 8, 0.35D));
    }

    @Override
    public void returnFx(PlayerRef owner) {
      Fx.cue(Worldsplitter.this, owner.eyeLocation(), new FxCue(AxesDeclarations.CUE_THROW_RETURN, HEAVY),
          FxPriority.TRANSITION, FxKind.AESTHETIC, owner,
          (FxEmitter fallback) -> fallback.burst(Particles.ENCHANT, 8, 0.3D));
    }

    @Override
    public AxeThrow.ReturnSweep returnSweep(PlayerRef owner) {
      int level = getActiveLevel(owner);
      return level <= 0 ? null : new AxeThrow.ReturnSweep(getReturnTargets(level), getConfig().returnDamageRatio,
          getConfig().returnPathWidth, getConfig().returnDurabilityPerHit);
    }

    @Override
    public void returned(PlayerRef owner, List<LivingRef> hits) {
      for (ThrowListener listener : THROW_LISTENERS) {
        try {
          listener.returned(owner, hits);
        } catch (Throwable error) {
          AdaptApi.log().error("Worldsplitter return listener failed", error);
        }
      }
      addStat(owner, "axes.worldsplitter.return-hits", hits.size());
      for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
        if (upgrade instanceof SunderingCleave cleave) {
          for (LivingRef target : hits) {
            cleave.shred(owner, target);
          }
        }
      }
      cue(owner, MutationCue.FIGHT);
    }
  });

  public Worldsplitter() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_axe"));
  }

  @Override
  protected void onRuntimeActivated() {
    throwing.activate();
  }

  @Override
  public void unregister() {
    throwing.close();
    super.unregister();
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, AxePreferences.SNEAK, AxePreferences.IGNORE_PASSIVE),
        AxePreferences.SNEAK);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getDamageMultiplier(level), 2), 1);
    statLore(v, Format.f(getSmashDamage(level), 1), 2);
    statLore(v, Format.f(getSmashRadius(level), 1), 3);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 4);
    statLore(v, getReturnTargets(level), 5);
  }

  /** Durability one throw costs the axe. */
  public int getDurabilityCost() {
    return getConfig().durabilityCost;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    throwing.interact(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef p = e.player();
    if (ItemKinds.isAxe(p.inventory().mainHand()) && getActiveLevel(p) > 0) {
      throwing.blockBroken(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void pierce(ProjectileHitEvent e) {
    throwing.pierce(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    throwing.projectileHit(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    throwing.entityRemoved(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    throwing.entityDamaged(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    throwing.entityDied(e);
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    throwing.joined(e.player());
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    throwing.quit(e.player());
  }

  private void smash(PlayerRef owner, UUID axe, Loc impact, boolean quiet) {
    int level = getActiveLevel(owner);
    if (level <= 0) {
      AxeThrow.landingResolved(axe, List.of());
      return;
    }

    Smash shaped = new Smash(getSmashDamage(level), getConfig().smashForce, getSmashRadius(level));
    for (SmashShaper shaper : SMASH_SHAPERS.values()) {
      shaped = shaper.shape(owner, axe, shaped);
    }
    double damage = shaped.damage() * AxeThrow.smashScale(axe);
    double radius = shaped.radius();
    double edge = damage * getConfig().smashEdgeDamageRatio;
    boolean ignorePassive = getConfig().ignorePassiveMobs || preferenceEnabled(owner, AxePreferences.IGNORE_PASSIVE);
    Consumer<List<LivingRef>> done = (List<LivingRef> smashed) -> {
      landed(owner, impact, smashed);
      AxeThrow.landingResolved(axe, smashed);
    };
    if (quiet) {
      smasher.applyImpact(owner, impact, radius, damage, edge, shaped.force(), ignorePassive, ALL, done);
      return;
    }
    boolean rippled = smasher.smash(owner, impact, radius, damage, edge, shaped.force(), ignorePassive,
        UnaryOperator.identity(), ALL, done);
    if (!rippled) {
      GearRigs.shock(this, impact, 0.5D, radius, GearRigs.ground(impact, GearRigs.DUST), 12, FxKind.FUNCTIONAL, owner, GearRigs.EVERYONE);
      fx(impact, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, owner)
          .burst(Particles.EXPLOSION, 1, 0D);
    }
    cue(owner, MutationCue.FIGHT);
  }

  private static void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
    for (LivingRef target : smashed) {
      publishHit(owner, target, Phase.SMASH, target.isDead());
    }
    for (ThrowListener listener : THROW_LISTENERS) {
      try {
        listener.landed(owner, impact, smashed);
      } catch (Throwable error) {
        AdaptApi.log().error("Worldsplitter landing listener failed", error);
      }
    }
  }

  private static void publishHit(PlayerRef owner, LivingRef target, Phase phase, boolean killed) {
    for (ThrowHit listener : HIT_LISTENERS) {
      try {
        listener.hit(owner, target, phase, killed);
      } catch (Throwable error) {
        AdaptApi.log().error("Worldsplitter hit listener failed", error);
      }
    }
  }

  /** Ends the player's throw cooldown and the thrown axe's item cooldown. */
  public void clearCooldown(PlayerRef player) {
    throwing.clearCooldown(player);
  }

  /**
   * Hears every Worldsplitter landing, with the creatures its smash hit once the smash resolved, and every return,
   * with the creatures the return struck.
   */
  public static Subscription onImpact(ThrowListener listener) {
    THROW_LISTENERS.add(listener);
    return () -> THROW_LISTENERS.remove(listener);
  }

  /**
   * Hears every creature a Worldsplitter throw damages, with the phase that hit it and whether that damage killed it,
   * on the target's thread for the flight and the return and on the thrower's thread for the smash.
   */
  public static Subscription onHit(ThrowHit listener) {
    HIT_LISTENERS.add(listener);
    return () -> HIT_LISTENERS.remove(listener);
  }

  /**
   * Hears every Worldsplitter throw as it leaves the hand, with the axe's id, heading and the slot it left; registering
   * again under {@code source} replaces the earlier listener.
   */
  public static Subscription onThrown(Id source, AxeThrownListener listener) {
    THROWN_LISTENERS.put(source, listener);
    return () -> THROWN_LISTENERS.remove(source, listener);
  }

  /**
   * Scales each throw's smash damage, knockback and radius before it lands; registering again under {@code owner}
   * replaces the earlier shaper. Block changes, PvP and protection are untouched.
   */
  public static void shapeSmash(Id owner, SmashShaper shaper) {
    SMASH_SHAPERS.put(owner, shaper);
  }

  /**
   * Adds creatures to a returning axe's strikes, after those on its path; each still passes the damage and protection
   * checks and costs return durability, and the return's target cap still applies.
   */
  public static Subscription extraReturnTargets(BiFunction<PlayerRef, List<LivingRef>, List<LivingRef>> extra) {
    RETURN_EXTRAS.add(extra);
    return () -> RETURN_EXTRAS.remove(extra);
  }

  /**
   * Lets a throw's outbound flight pass through up to the largest count any contribution gives the thrower before it
   * stops; blocks still stop it, and each creature passed takes the throw's hit. Same thrown stack throughout.
   */
  public static Subscription contributePierce(Id source, ToIntFunction<PlayerRef> pierces) {
    PIERCES.put(source, pierces);
    return () -> PIERCES.remove(source, pierces);
  }

  /** Which part of a throw struck a creature. */
  public enum Phase {
    OUTBOUND,
    SMASH,
    RETURN
  }

  /** A creature a Worldsplitter throw damaged. */
  @FunctionalInterface
  public interface ThrowHit {
    void hit(PlayerRef owner, LivingRef target, Phase phase, boolean killed);
  }

  /** A Worldsplitter landing and return. */
  public interface ThrowListener {
    default void landed(PlayerRef owner, Loc impact, List<LivingRef> smashed) {
    }

    default void returned(PlayerRef owner, List<LivingRef> passed) {
    }
  }

  /** A Worldsplitter throw leaving the hand. */
  @FunctionalInterface
  public interface AxeThrownListener {
    void thrown(PlayerRef player, UUID axe, Vec3 direction, int sourceSlot);
  }

  /** Reshapes one throw's smash. */
  @FunctionalInterface
  public interface SmashShaper {
    Smash shape(PlayerRef thrower, UUID axe, Smash smash);
  }

  /** A smash's centre damage, knockback and radius. */
  public record Smash(double damage, double force, double radius) {
  }

  public double getDamageMultiplier(int level) {
    return getConfig().damageMultiplierBase + (level * getConfig().damageMultiplierPerLevel);
  }

  public double getSmashDamage(int level) {
    return getConfig().smashDamageBase + (level * getConfig().smashDamagePerLevel);
  }

  public double getSmashRadius(int level) {
    return getConfig().smashRadiusBase + (level * getConfig().smashRadiusPerLevel);
  }

  int getReturnTargets(int level) {
    return switch (Math.max(1, Math.min(3, level))) {
      case 1 -> getConfig().returnTargetsLevel1;
      case 2 -> getConfig().returnTargetsLevel2;
      default -> getConfig().returnTargetsLevel3;
    };
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  @ConfigDescription("A thrown axe smashes the ground where it lands, then flies back to you through everything in its way.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Exclude passive and neutral mobs from the smash and from bounced axes.", impact = "When enabled, protected mobs are skipped. Direct throws and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Fraction of the axe's melee damage dealt on a throw hit, before level scaling.", impact = "Higher values make thrown axes hit harder.")
    double damageMultiplierBase = 0.9;
    @ConfigDoc(value = "Melee-damage fraction added per level.", impact = "Higher values reward higher levels more.")
    double damageMultiplierPerLevel = 0.2;
    @ConfigDoc(value = "Flight velocity of a thrown axe in blocks per tick.", impact = "Higher values make throws travel faster and flatter.")
    double throwSpeed = 2.0;
    @ConfigDoc(value = "Smash damage at the impact point before level scaling.", impact = "Higher values make the smash hit harder.")
    double smashDamageBase = 4;
    @ConfigDoc(value = "Smash damage added per level.", impact = "Higher values reward higher levels more.")
    double smashDamagePerLevel = 2;
    @ConfigDoc(value = "Fraction of the smash damage dealt at the edge of the radius.", impact = "Higher values flatten the falloff.")
    double smashEdgeDamageRatio = 0.4;
    @ConfigDoc(value = "Smash radius in blocks before level scaling.", impact = "Higher values reach more targets.")
    double smashRadiusBase = 3;
    @ConfigDoc(value = "Smash radius added per level, in blocks.", impact = "Higher values widen the smash at higher levels.")
    double smashRadiusPerLevel = 1;
    @ConfigDoc(value = "Knockback at the impact point.", impact = "Higher values throw targets farther.")
    double smashForce = 1.0;
    @ConfigDoc(value = "Throw cooldown before level scaling, in milliseconds.", impact = "Higher values make throws rarer.")
    double cooldownMillisBase = 2500;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels throw more often.")
    double cooldownMillisPerLevel = 500;
    @ConfigDoc(value = "Shortest cooldown at any level, in milliseconds.", impact = "Lower values allow more frequent throws.")
    double minimumCooldownMillis = 1000;
    @ConfigDoc(value = "Durability spent from the axe on each throw.", impact = "Higher values wear thrown axes out faster.")
    int durabilityCost = 3;
    @ConfigDoc(value = "Ticks a thrown axe stays airborne before it returns on its own.", impact = "Higher values let throws travel farther.")
    int maxFlightTicks = 80;
    @ConfigDoc(value = "Skill XP for each thrown-axe hit on an entity.", impact = "Higher values reward accurate throws.")
    double xpPerHit = 6;
    @ConfigDoc(value = "Skill XP for each target the smash hits.", impact = "Higher values reward smashing groups.")
    double xpPerSmashTarget = 4;
    @ConfigDoc(value = "Most creatures the returning axe strikes at level 1.", impact = "Higher values cut through larger crowds on the way back.")
    int returnTargetsLevel1 = 3;
    @ConfigDoc(value = "Most creatures the returning axe strikes at level 2.", impact = "Higher values cut through larger crowds on the way back.")
    int returnTargetsLevel2 = 5;
    @ConfigDoc(value = "Most creatures the returning axe strikes at level 3.", impact = "Higher values cut through larger crowds on the way back.")
    int returnTargetsLevel3 = 8;
    @ConfigDoc(value = "Fraction of the throw damage each creature on the return path takes.", impact = "Higher values make the return hit harder.")
    double returnDamageRatio = 0.5;
    @ConfigDoc(value = "How far from the line between the impact and you a creature is struck, in blocks.", impact = "Higher values widen the return path.")
    double returnPathWidth = 1.25;
    @ConfigDoc(value = "Axe durability each creature struck on the return costs.", impact = "Higher values wear the axe faster; the return never breaks it.")
    int returnDurabilityPerHit = 1;
  }
}
