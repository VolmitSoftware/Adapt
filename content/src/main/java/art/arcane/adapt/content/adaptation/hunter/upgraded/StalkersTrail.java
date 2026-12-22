package art.arcane.adapt.content.adaptation.hunter.upgraded;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.adaptation.hunter.HunterCaptures;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.HunterPreferences;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.golem.GolemKillCredit;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.ItemSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToDoubleBiFunction;

/**
 * Blood Trail, Snare Line and Trophy Skinner fused: wounded prey leaves a private trail, placed snares root mobs for
 * longer and catch animals alive to be led home, and precise kills drop larger trophies more often.
 */
public class StalkersTrail extends SkillUpgrade<StalkersTrail.Config> {
  public static final Id ID = Id.adapt("hunter/upgrade/stalkers_trail");
  private static final long PRECISE_CREDIT_MILLIS = 2000L;
  private static final List<ToDoubleBiFunction<PlayerRef, EntityRef>> TROPHY_BONUSES = new CopyOnWriteArrayList<>();

  public final HunterWounds wounds = new HunterWounds(this,
      (PlayerRef hunter) -> addStat(hunter, "hunter.stalkers-trail.trails-followed", 1));
  private final HunterCaptures captures = new HunterCaptures(this);
  private final HunterSnares snares = new HunterSnares(this, (PlayerRef owner, LivingRef snared) -> {
    addStat(owner, "hunter.stalkers-trail.mobs-snared", 1);
    xpOn(owner, snared, getConfig().xpPerSnare);
  }, new HunterSnares.Levels(this::getCharges, this::getRootDurationTicks), new HunterSnares.Capture(captures, this::getCaptureHoldTicks, () -> getConfig().maxCaptivesPerPlayer));

  public StalkersTrail() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("tripwire_hook"));
    setInterval(250);
  }

  @Override
  protected List<PlayerPreference<?>> upgradePreferences() {
    return List.of(CommonPreferences.ENABLED, HunterPreferences.TRAIL, HunterPreferences.GLOW, HunterPreferences.SNEAK);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    UUID id = player.player().uuid();
    wounds.forget(id);
    if (getActiveLevel(player.player()) <= 0) {
      snares.forget(id);
      captures.forget(id);
      HudStatus.clear(id, this, HudGlyph.CHARGES);
    }
  }

  @Override
  public void unregister() {
    wounds.clear();
    snares.clear();
    captures.releaseAll();
    super.unregister();
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getTrailDurationTicks(level) * 50L, 1), 1);
    statLore(v, Format.duration(getRootDurationTicks(level) * 50L, 1), 2);
    statLore(v, Format.pc(getTrophyChance(level), 0), 3);
    statLore(v, Format.duration(getCaptureHoldTicks(level) * 50L, 0), 4);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null || attack.target() instanceof PlayerRef || !(attack.target() instanceof LivingRef victim)) {
      return;
    }

    if (!HunterWounds.isWounded(victim.health() - e.finalDamage(), victim.maxHealth(), getConfig().woundHealthFraction)) {
      return;
    }

    PlayerRef p = attack.attacker();
    int level = attack.level();
    if (wounds.mark(p, victim, getTrailDurationTicks(level), getTrackingRange(level), getConfig().maxTrackedWounds)) {
      xpSilentOn(p, victim, getConfig().xpPerWound);
      cue(p, MutationCue.FIGHT);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (hasActiveAdaptation(e.player())
        && snares.place(e, snareSettings())) {
      cue(e.player(), MutationCue.WORK);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    snares.forget(e.player().uuid());
    captures.forget(e.player().uuid());
    wounds.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ItemSpawnEvent e) {
    if (captures.slippedLead(e.item().item(), e.location())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer == null || GolemKillCredit.isGolemKill(victim)
        || !hasActiveAdaptation(killer) || victim instanceof PlayerRef || !canDamageTarget(killer, victim)
        || Mutations.farmed(killer, victim)) {
      return;
    }

    int level = getActiveLevel(killer);
    HunterTrophies.Precision precision = HunterTrophies.precision(e, killer, getMinimumRange(level));
    if (!precision.precise()) {
      return;
    }

    double trophyChance = getTrophyChance(level);
    for (ToDoubleBiFunction<PlayerRef, EntityRef> bonus : TROPHY_BONUSES) {
      trophyChance += Math.max(0D, bonus.applyAsDouble(killer, victim));
    }
    HunterTrophies.DropOutcome outcome = HunterTrophies.decideDrops(ThreadLocalRandom.current().nextDouble(),
        ThreadLocalRandom.current().nextDouble(), Math.min(1D, trophyChance), getHeadChance(level));
    boolean dropped = false;
    if (outcome.trophy()) {
      int amount = getTrophyAmount(level) + (precision.projectileKill() ? 1 : 0);
      e.drops().add(HunterTrophies.trophyDrop(victim.type(), amount));
      addStat(killer, "hunter.stalkers-trail.trophies-collected", 1);
      xpOn(killer, victim, getConfig().xpPerTrophy);
      dropped = true;
    }
    if (outcome.head()) {
      ItemRef head = HunterTrophies.headDrop(victim.type(), true);
      if (head != null) {
        e.drops().add(head);
        addStat(killer, "hunter.stalkers-trail.heads-collected", 1);
        dropped = true;
      }
    }
    if (dropped) {
      cue(killer, MutationCue.BOON);
      cue(victim.location().add(0, victim.height() * 0.5D, 0), FxCue.of(HunterFidelity.CUE_TROPHY_POP), FxPriority.COMBAT, FxKind.AESTHETIC, killer, (FxEmitter emitter) -> emitter
          .particle(Particles.VILLAGER_HAPPY, 8, 0, 0.2D, 0, 0.3D, 0));
    }
  }

  /** Starts {@code prey}'s blood trail for {@code hunter} again at full length; false without this upgrade. */
  public boolean refresh(PlayerRef hunter, LivingRef prey) {
    int level = getActiveLevel(hunter);
    if (level <= 0) {
      return false;
    }
    wounds.mark(hunter, prey, getTrailDurationTicks(level), getTrackingRange(level), getConfig().maxTrackedWounds);
    return true;
  }

  /** Starts {@code prey}'s blood trail for {@code hunter} for {@code ticks}; false without this upgrade. */
  public boolean start(PlayerRef hunter, LivingRef prey, int ticks) {
    if (getActiveLevel(hunter) <= 0 || ticks <= 0) {
      return false;
    }
    wounds.mark(hunter, prey, ticks, getTrackingRange(getActiveLevel(hunter)), getConfig().maxTrackedWounds);
    return true;
  }

  /** The hunter's live trailed creatures within {@code range}, nearest first; empty without this upgrade. */
  public List<LivingRef> trailedBy(PlayerRef hunter, double range) {
    return hasActiveAdaptation(hunter) ? wounds.prey(hunter, range) : List.of();
  }

  /** Where the hunter's current quarry has been along its trail, oldest first; empty without one. */
  public List<Loc> trailPoints(PlayerRef hunter) {
    EntityRef prey = trailedPrey(hunter);
    return prey == null ? List.of() : wounds.points(prey.uuid());
  }

  /**
   * The hunter's kill of {@code prey} in the next 2 s counts as precise for trophy rolls; farmed kills and players
   * still never roll. Call it before the killing blow lands.
   */
  public void creditPreciseKill(PlayerRef hunter, LivingRef prey) {
    if (hasActiveAdaptation(hunter)) {
      HunterTrophies.markPrecise(hunter, prey, System.currentTimeMillis() + PRECISE_CREDIT_MILLIS);
    }
  }

  /** The player's trails stay visible past the tracking range for {@code ticks}. */
  public void unbound(PlayerRef player, int ticks) {
    wounds.unbound(player.uuid(), System.currentTimeMillis() + Math.max(0, ticks) * 50L);
  }

  /** Adds to the trophy chance of a precise kill of that creature; farmed kills still never roll. */
  public static Subscription trophyChanceBonus(ToDoubleBiFunction<PlayerRef, EntityRef> bonus) {
    TROPHY_BONUSES.add(bonus);
    return () -> TROPHY_BONUSES.remove(bonus);
  }

  /** The snares this upgrade places and tracks. */
  public HunterSnares snares() {
    return snares;
  }

  /** The nearest prey whose blood trail {@code hunter} can see, or null. */
  public EntityRef trailedPrey(PlayerRef hunter) {
    return hasActiveAdaptation(hunter) ? wounds.nearestPrey(hunter) : null;
  }

  @Override
  public boolean hasTickDemand() {
    return !wounds.isEmpty() || !snares.isEmpty() || !captures.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(getConfig().maxTrackedWounds, new HunterWounds.Style(getConfig().trailThickness, getConfig().displayDurationTicks));
    snares.tick(snareSettings());
    captures.tick(new HunterCaptures.Settings(getConfig().leadRange, getConfig().leadBreakRange,
        getConfig().maxCaptivesPerPlayer));
  }

  private HunterSnares.Settings snareSettings() {
    Config config = getConfig();
    return new HunterSnares.Settings(config.triggerRadius, config.rootAmplifier, config.rearmBufferMillis,
        config.snareLifetimeTicks, config.maxSnaresPerPlayer, config.maxActiveSnares, config.maxTargetsPerScan);
  }

  int getCaptureHoldTicks(int level) {
    return Math.max(1, getConfig().captureHoldTicksBase) << Math.max(0, Math.min(level, 8) - 1);
  }

  public long getTrailDurationTicks(int level) {
    return getConfig().trailDurationTicksBase + ((long) level * getConfig().trailDurationTicksPerLevel);
  }

  public double getTrackingRange(int level) {
    return getConfig().trackingRangeBase + (level * getConfig().trackingRangePerLevel);
  }

  int getRootDurationTicks(int level) {
    return Math.max(1, getConfig().rootDurationTicksBase + (level * getConfig().rootDurationTicksPerLevel));
  }

  int getCharges(int level) {
    return Math.max(1, getConfig().chargesBase + (level * getConfig().chargesPerLevel));
  }

  public double getTrophyChance(int level) {
    return Math.min(1D, getConfig().trophyChanceBase + (level * getConfig().trophyChancePerLevel));
  }

  public double getHeadChance(int level) {
    return Math.min(1D, getConfig().headChanceBase + (level * getConfig().headChancePerLevel));
  }

  public int getTrophyAmount(int level) {
    return Math.max(1, getConfig().trophyAmountBase + (level * getConfig().trophyAmountPerLevel));
  }

  public double getMinimumRange(int level) {
    return Math.max(4D, getConfig().minimumRangeBase - (level * getConfig().minimumRangePerLevel));
  }

  @ConfigDescription("Wounded prey leaves a private trail, snares hold longer and catch animals alive, and precise kills drop more trophies.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Fraction of max health a target must fall to or below to leave a trail.", impact = "Higher values start trails earlier in the fight.")
    double woundHealthFraction = 0.5;
    @ConfigDoc(value = "Blood trail duration before level scaling, in ticks.", impact = "Higher values keep trails longer.")
    long trailDurationTicksBase = 200;
    @ConfigDoc(value = "Blood trail duration added per level, in ticks.", impact = "Higher values reward higher levels more.")
    long trailDurationTicksPerLevel = 100;
    @ConfigDoc(value = "Distance a trail stays visible before level scaling, in blocks.", impact = "Higher values let you track from farther away.")
    double trackingRangeBase = 32;
    @ConfigDoc(value = "Tracking distance added per level, in blocks.", impact = "Higher values reward higher levels more.")
    double trackingRangePerLevel = 8;
    @ConfigDoc(value = "Most trails tracked at once on the server.", impact = "Lower values reduce scheduling and particle work.")
    int maxTrackedWounds = 64;
    @ConfigDoc(value = "Thickness of each trail segment.", impact = "Higher values make the trail easier to follow.")
    double trailThickness = 0.06;
    @ConfigDoc(value = "How long each trail segment stays, in ticks.", impact = "Higher values leave a longer trail behind the prey.")
    int displayDurationTicks = 30;
    @ConfigDoc(value = "Silent skill XP when a new target starts bleeding.", impact = "Higher values reward wounding prey.")
    double xpPerWound = 3;
    @ConfigDoc(value = "Snare root duration before level scaling, in ticks.", impact = "Higher values hold snared mobs longer.")
    int rootDurationTicksBase = 60;
    @ConfigDoc(value = "Snare root duration added per level, in ticks.", impact = "Higher values reward higher levels more.")
    int rootDurationTicksPerLevel = 30;
    @ConfigDoc(value = "Trigger charges per snare before level scaling.", impact = "Higher values let one snare catch more mobs.")
    int chargesBase = 4;
    @ConfigDoc(value = "Trigger charges added per level.", impact = "Higher values reward higher levels more.")
    int chargesPerLevel = 1;
    @ConfigDoc(value = "Snare trigger radius, in blocks.", impact = "Higher values catch mobs from farther away.")
    double triggerRadius = 1.6;
    @ConfigDoc(value = "Slowness-equivalent amplifier of the root; each step removes 15% speed, up to a full stop.", impact = "Higher values hold rooted mobs more firmly.")
    int rootAmplifier = 6;
    @ConfigDoc(value = "Milliseconds a snared mob cannot set off the same snare again after its root ends.", impact = "Higher values spread charges across more mobs.")
    long rearmBufferMillis = 500;
    @ConfigDoc(value = "How long a placed snare lasts, in ticks.", impact = "Higher values keep snares armed longer.")
    long snareLifetimeTicks = 2400;
    @ConfigDoc(value = "Most snares one player can keep placed.", impact = "Lower values reduce tracked snare state.")
    int maxSnaresPerPlayer = 4;
    @ConfigDoc(value = "Most snares placed with this upgrade on the server.", impact = "Lower values reduce scan work.")
    int maxActiveSnares = 64;
    @ConfigDoc(value = "Most mobs one snare roots per scan.", impact = "Lower values reduce work in crowds.")
    int maxTargetsPerScan = 8;
    @ConfigDoc(value = "Skill XP for each mob snared.", impact = "Higher values reward trapping.")
    double xpPerSnare = 6;
    @ConfigDoc(value = "Trophy chance on a precise kill before level scaling.", impact = "Higher values drop trophies more often.")
    double trophyChanceBase = 0.3;
    @ConfigDoc(value = "Trophy chance added per level.", impact = "Higher values reward higher levels more.")
    double trophyChancePerLevel = 0.1;
    @ConfigDoc(value = "Head chance on a precise kill before level scaling.", impact = "Higher values drop heads more often.")
    double headChanceBase = 0.04;
    @ConfigDoc(value = "Head chance added per level.", impact = "Higher values reward higher levels more.")
    double headChancePerLevel = 0.03;
    @ConfigDoc(value = "Trophy items per drop before level scaling.", impact = "Higher values drop larger trophies.")
    int trophyAmountBase = 2;
    @ConfigDoc(value = "Trophy items added per level.", impact = "Higher values reward higher levels more.")
    int trophyAmountPerLevel = 1;
    @ConfigDoc(value = "Shortest bow-kill distance that counts as precise before level scaling, in blocks.", impact = "Lower values make ranged kills count sooner.")
    double minimumRangeBase = 14;
    @ConfigDoc(value = "Precise-kill distance removed per level, in blocks.", impact = "Higher values make ranged precision easier at higher levels.")
    double minimumRangePerLevel = 2;
    @ConfigDoc(value = "Skill XP for each trophy drop.", impact = "Higher values reward precise kills.")
    double xpPerTrophy = 16;
    @ConfigDoc(value = "How long a snare holds a caught animal at level 1, in ticks; it doubles each level.", impact = "Higher values give you longer to reach your catch.")
    int captureHoldTicksBase = 600;
    @ConfigDoc(value = "Distance at which a caught animal is tied to you with a lead, in blocks.", impact = "Higher values let you take a catch from farther away.")
    double leadRange = 6;
    @ConfigDoc(value = "Distance at which a led animal slips its lead, in blocks.", impact = "Higher values let you lead faster or around more obstacles.")
    double leadBreakRange = 12;
    @ConfigDoc(value = "Most caught animals one player can hold or lead at once.", impact = "Lower values limit herding.")
    int maxCaptivesPerPlayer = 4;
  }
}
