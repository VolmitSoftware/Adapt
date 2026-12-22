/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltHit;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import art.arcane.adapt.content.golem.GolemStatSource;
import art.arcane.adapt.content.golem.GolemStats;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.minion.MinionTargeting;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.ai.AdaptGoal;
import art.arcane.adapt.platform.entity.ai.GoalFlag;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleSupplier;
import java.util.concurrent.ThreadLocalRandom;

public class GolemFrostFrame extends SimpleAdaptation<GolemFrostFrame.Config> {
  public static final Id ID = Id.adapt("golem/frost_frame");
  static final String STAT_SOURCE = "frost_frame";
  private static final Id SNOW_GOLEM = Id.minecraft("snow_golem");
  private static final Id SNOWBALL = Id.minecraft("snowball");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int EXTRA_SHOT_DELAY_TICKS = 5;
  private static final double SHARD_GRAVITY = 0.03D;
  private static final int SHARD_LIFETIME_TICKS = 60;
  private static final double TICKS_PER_SECOND = 20D;
  private static final long SWEEP_INTERVAL_MILLIS = 5_000L;
  private static final long MIN_APEX_PULSE_MILLIS = 250L;
  private static final double MAX_APEX_SLOW_RADIUS = 16D;

  private static final Id RANGED_ATTACK = Id.minecraft("ranged_attack");
  private static final double SNOW_GOLEM_HEALTH = 4D;
  private static final Map<Id, Variant> VARIANTS = new ConcurrentHashMap<>();
  private static final int VARIANT_MELEE_PRIORITY = 1;

  private final GolemStatSource frameStats = new FrameStats();
  private final Map<UUID, FrostFrameRules.FrostbiteState> frostbites = new ConcurrentHashMap<>();
  private final Set<UUID> throwingExtra = ConcurrentHashMap.newKeySet();

  public GolemFrostFrame() {
    super(ID);
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.frost_frame");
    setIcon(Id.minecraft("snow_block"));
    setInterval(SWEEP_INTERVAL_MILLIS);
    pulseOwners(() -> getConfig().masterworkApexPulseMillis, this::apexAura);
  }

  /** A kind of frost-frame golem that changes health, melee, weather immunity, its snowball goal, its cores and its drops. */
  public interface Variant {
    boolean matches(MobRef golem);

    /** Maximum health at the owner's Frost Frame level; replaces the frame's own health bonus. */
    double health(int level);

    /** Attack damage added to the golem at the owner's Frost Frame level; 0 adds none. */
    default double melee(int level) {
      return 0D;
    }

    /** True when the golem takes no melting or rain damage. */
    boolean heatImmune();

    /** False removes the snowball attack goal and cancels any snowball the golem would still launch. */
    boolean ranged();

    /** The cores this golem may carry. */
    Set<GolemCoreType> cores();

    /** What the golem drops on death in place of the vanilla drops. */
    List<ItemRef> drops();
  }

  /** Registers a frost-frame variant under {@code key}; a second call under the same key replaces it. */
  public static void variant(Id key, Variant variant) {
    VARIANTS.put(Objects.requireNonNull(key), Objects.requireNonNull(variant));
  }

  public static void removeVariant(Id key) {
    VARIANTS.remove(key);
  }

  /** The registered variant that claims {@code golem}. */
  public static Optional<Variant> variantOf(MobRef golem) {
    if (golem == null || VARIANTS.isEmpty()) {
      return Optional.empty();
    }
    for (Variant variant : VARIANTS.values()) {
      if (variant.matches(golem)) {
        return Optional.of(variant);
      }
    }
    return Optional.empty();
  }

  /** False when {@code golem} is a variant that does not take {@code core}. */
  public static boolean allowsCore(MobRef golem, GolemCoreType core) {
    return variantOf(golem).map((Variant variant) -> variant.cores().contains(core)).orElse(true);
  }

  @Override
  public void unregister() {
    GolemStats.unregister(frameStats);
    frostbites.clear();
    super.unregister();
  }

  @Override
  protected void onRuntimeActivated() {
    GolemStats.register(frameStats);
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.masterworkApexSlowRadius = Double.isFinite(loadedConfig.masterworkApexSlowRadius)
        ? Math.max(0D, Math.min(MAX_APEX_SLOW_RADIUS, loadedConfig.masterworkApexSlowRadius)) : 0D;
    loadedConfig.masterworkApexSlowTicks = Math.max(1, loadedConfig.masterworkApexSlowTicks);
    loadedConfig.masterworkApexPulseMillis = Math.max(MIN_APEX_PULSE_MILLIS, loadedConfig.masterworkApexPulseMillis);
  }

  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, FrostFrameRules.atLevel(config.healthBonusByLevel, level), 1);
    statLore(v, FrostFrameRules.atLevel(config.snowballDamageByLevel, level), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.pc(FrostFrameRules.warmMultiplier(config.warmBiomeDamageMultiplierByLevel, level), 0), 3);
    unlockLore(v, Text.key("adapt.golemancy.frost_frame.lore4"));
    if (GolemancyRules.unlocked(level, config.chillLevel)) {
      statLore(v, Math.max(1, config.chillTicks) / TICKS_PER_SECOND, 5);
    }
    if (GolemancyRules.unlocked(level, config.fireRateBonusLevel)) {
      statLore(v, Format.pc(config.extraSnowballChance, 0), 6);
    }
    if (GolemancyRules.unlocked(level, config.frostbiteLevel)) {
      statLore(v, Math.max(1, config.frostbiteHits), 7);
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !frostbites.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    long window = getConfig().frostbiteWindowMillis;
    frostbites.values().removeIf(state -> FrostFrameRules.expired(state, now, window));
  }


  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef snowball = e.projectile();
    if (!SNOWBALL.equals(snowball.type()) || !(snowball.shooter() instanceof MobRef golem) || !SNOW_GOLEM.equals(golem.type())) {
      return;
    }
    Variant claimed = variantOf(golem).filter((Variant variant) -> !variant.ranged()).orElse(null);
    if (claimed != null) {
      e.setCancelled(true);
      golem.goals().removeAll(RANGED_ATTACK);
      if (!golem.goals().has(VariantMelee.KEY)) {
        golem.goals().add(VARIANT_MELEE_PRIORITY,
            new VariantMelee(golem, () -> claimed.melee(GolemancyRuntime.handle(golem).map(this::ownerLevel).orElse(0))));
      }
      return;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    int level = handle.isEmpty() ? 0 : ownerLevel(handle.get());
    if (level < 1) {
      return;
    }
    LivingRef target = golem.target();
    boolean extra = throwingExtra.contains(golem.uuid());
    UUID aimed = target == null ? null : target.uuid();
    if (!shard(golem, snowball, level, aimed, extra)) {
      GolemSnowball.tag(snowball, level, aimed, extra);
      Fx.attach(this, snowball, FxCue.of(GolemancyDeclarations.CUE_FROST_SHARD), FxKind.AESTHETIC, null);
    }
    Config config = getConfig();
    if (target != null && !extra
        && FrostFrameRules.extraShot(level, config.fireRateBonusLevel, config.extraSnowballChance, ThreadLocalRandom.current().nextDouble())) {
      AdaptApi.scheduler().runEntity(golem, () -> throwExtra(golem, target), EXTRA_SHOT_DELAY_TICKS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef snowball = e.projectile();
    if (!SNOWBALL.equals(snowball.type()) || !(e.hitEntity() instanceof LivingRef victim)) {
      return;
    }
    GolemSnowball.read(snowball)
        .filter(tag -> FrostFrameRules.resetsImmunity(tag.extra(), tag.target(), victim.uuid(), victim.has(EntityTrait.ENEMY)))
        .ifPresent(tag -> victim.setNoDamageTicks(0));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    DamageCause cause = e.cause();
    if ((cause != DamageCause.DROWNING && cause != DamageCause.MELTING) || !(e.entity() instanceof MobRef golem) || !SNOW_GOLEM.equals(golem.type())) {
      return;
    }
    if (variantOf(golem).filter(Variant::heatImmune).isPresent()) {
      e.setCancelled(true);
      return;
    }
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    if (handle.isEmpty()) {
      return;
    }
    double damage = e.damage();
    double weathered = FrostFrameRules.weatherDamage(cause, damage, ownerLevel(handle.get()), getConfig().warmBiomeDamageMultiplierByLevel);
    if (weathered <= 0D) {
      e.setCancelled(true);
    } else if (weathered != damage) {
      e.setDamage(weathered);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    snowballHit(e).ifPresent(hit -> e.setDamage(FrostFrameRules.hitDamage(e.damage(), getConfig().snowballDamageByLevel, hit.level())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void onSnowballLanded(EntityDamageByEntityEvent e) {
    snowballHit(e).ifPresent(this::applyFrost);
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    GolemancySupport.recordOwnerLevel(getId().toString(), player.uuid(), ownerEffectLevel(player.uuid()));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    PlayerProfile owner = AdaptApi.players().find(player.uuid()).orElse(null);
    if (owner != null) {
      GolemancySupport.recordOwnerLevel(getId().toString(), player.uuid(), ownerEffectLevel(player.uuid()));
    }
  }

  /** The Apex Forms frost aura: with the Golems group, each awake frost golem slows the hostiles around it. */
  void apexAura(PlayerRef owner) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty() || !apexForms(owner.uuid())) {
      return;
    }
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (handle.body() == GolemBody.FROST && !handle.isRetired() && !handle.isDormant() && golem != null) {
        AdaptApi.scheduler().runEntity(golem, () -> chill(owner, golem));
      }
    }
  }

  boolean apexForms(UUID owner) {
    return GolemGroupPerks.active(owner, GolemGroupPerks.GOLEMS);
  }

  boolean canChill(PlayerRef owner, LivingRef candidate) {
    MinionTargeting.Candidate captured = MinionTargeting.captureOwned(owner.uuid(), candidate);
    return captured != null && MinionTargeting.canDamageOwned(this, owner, captured);
  }

  private void chill(PlayerRef owner, MobRef golem) {
    Config config = getConfig();
    double radius = config.masterworkApexSlowRadius;
    if (!golem.isValid() || golem.isDead() || !(radius > 0D)) {
      return;
    }
    Loc at = golem.location();
    int ticks = config.masterworkApexSlowTicks;
    for (LivingRef candidate : GolemIronFrame.nearbyLiving(at, radius)) {
      if (candidate.isDead() || !candidate.has(EntityTrait.ENEMY) || candidate.location().distanceSquared(at) > radius * radius
          || !canChill(owner, candidate)) {
        continue;
      }
      candidate.addEffect(EffectInstance.of(SLOWNESS, ticks, 0));
      LayerPort.current().show(candidate, LayerSpec.of(GolemancyDeclarations.LAYER_FROST).forTicks(ticks));
    }
  }

  /** The numbers the Golems group perk text names for the frost aura. */
  public Map<String, String> apexFormsValues() {
    return Map.of("frost_radius", Format.f(getConfig().masterworkApexSlowRadius, 0));
  }

  int ownerLevel(GolemHandle handle) {
    PlayerProfile owner = AdaptApi.players().find(handle.owner()).orElse(null);
    if (owner == null) {
      return handle.ownerLevel(getId().toString());
    }
    int level = ownerEffectLevel(handle.owner());
    handle.recordOwnerLevel(getId().toString(), level);
    return level;
  }

  static List<GolemStatDelta> frameStats(Config config, GolemBody body, int level) {
    double bonus = body == GolemBody.FROST ? FrostFrameRules.atLevel(config.healthBonusByLevel, level) : 0D;
    return bonus > 0D ? List.of(GolemStatDelta.add(GolemStat.MAX_HEALTH, bonus)) : List.of();
  }

  static List<GolemStatDelta> variantStats(Variant variant, int level) {
    List<GolemStatDelta> deltas = new ArrayList<>(2);
    deltas.add(GolemStatDelta.add(GolemStat.MAX_HEALTH, variant.health(level) - SNOW_GOLEM_HEALTH));
    double melee = variant.melee(level);
    if (melee > 0D) {
      deltas.add(GolemStatDelta.add(GolemStat.ATTACK_DAMAGE, melee));
    }
    return deltas;
  }

  private Optional<SnowballHit> snowballHit(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof ProjectileRef snowball) || !SNOWBALL.equals(snowball.type()) || !(e.entity() instanceof LivingRef victim)) {
      return Optional.empty();
    }
    return GolemSnowball.read(snowball)
        .filter(tag -> FrostFrameRules.affects(tag.target(), victim.uuid(), victim.has(EntityTrait.ENEMY)))
        .map(tag -> new SnowballHit(victim, tag.level(), snowball.shooter() instanceof MobRef golem ? golem : null));
  }

  /** Turns the snowball into a frost-shard bolt with an ice trail that shatters on contact, where bolts run. */
  private boolean shard(MobRef golem, ProjectileRef snowball, int level, UUID aimed, boolean extra) {
    BoltPort bolts = BoltPort.current();
    if (!bolts.available()) {
      return false;
    }
    BoltSpec spec = BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
        .gravity(SHARD_GRAVITY)
        .lifetimeTicks(SHARD_LIFETIME_TICKS)
        .onHit((BoltHit hit) -> shardHit(golem, hit, level, aimed, extra))
        .build();
    Optional<Bolt> bolt = bolts.adopt(snowball, spec);
    bolt.ifPresent((Bolt adopted) -> Fx.attach(this, adopted.entity(), FxCue.of(GolemancyDeclarations.CUE_FROST_SHARD),
        FxKind.AESTHETIC, null));
    return bolt.isPresent();
  }

  private void shardHit(MobRef golem, BoltHit hit, int level, UUID aimed, boolean extra) {
    FxArgs.Builder shatter = FxArgs.builder().vector("direction", hit.velocity());
    BlockRef struck = hit.block();
    if (struck != null) {
      shatter.vector("normal", FrostFrameRules.struckFace(hit.at().position(), struck.x(), struck.y(), struck.z()));
    }
    Fx.cue(this, hit.at(), new FxCue(GolemancyDeclarations.CUE_FROST_SHATTER, shatter.build()), FxPriority.AMBIENT, FxKind.AESTHETIC, null,
        (FxEmitter emitter) -> emitter.burst(Particles.SNOWFLAKE, 8, 0.2D));
    if (!(hit.entity() instanceof LivingRef victim) || !FrostFrameRules.affects(aimed, victim.uuid(), victim.has(EntityTrait.ENEMY))) {
      return;
    }
    if (FrostFrameRules.resetsImmunity(extra, aimed, victim.uuid(), victim.has(EntityTrait.ENEMY))) {
      victim.setNoDamageTicks(0);
    }
    double damage = FrostFrameRules.hitDamage(FrostFrameRules.vanillaSnowball(victim.type()), getConfig().snowballDamageByLevel, level);
    if (damage > 0D) {
      victim.damage(damage, golem);
    }
    applyFrost(new SnowballHit(victim, level, golem));
  }

  private void applyFrost(SnowballHit hit) {
    Config config = getConfig();
    LivingRef victim = hit.victim();
    if (GolemancyRules.unlocked(hit.level(), config.chillLevel)) {
      victim.addEffect(EffectInstance.of(SLOWNESS, Math.max(1, config.chillTicks), 0));
      LayerPort.current().show(victim, LayerSpec.of(GolemancyDeclarations.LAYER_FROST).forTicks(Math.max(1, config.chillTicks)));
    }
    if (!GolemancyRules.unlocked(hit.level(), config.frostbiteLevel)) {
      return;
    }
    long now = System.currentTimeMillis();
    FrostFrameRules.FrostbiteState state = frostbites.compute(victim.uuid(), (id, current) -> FrostFrameRules.frostbite(current, now,
        config.frostbiteHits, config.frostbiteWindowMillis, config.frostbitePerTargetCooldownMillis));
    if (state.triggered() && !victim.isFreezeTickingLocked()) {
      victim.setFreezeTicks(FrostFrameRules.frostbiteFreezeTicks(victim.freezeTicks(), victim.maxFreezeTicks(), config.frostbiteFreezeTicks));
      if (hit.golem() != null) {
        frostbiteShot(hit.golem(), victim.uuid(), config.masterworkFrostbiteShotRadius);
      }
    }
  }

  /** With Golemancy masterworked, a Frostbite freeze makes the golem throw at once at the nearest other hostile near it. */
  private void frostbiteShot(MobRef golem, UUID frozen, double radius) {
    Optional<GolemHandle> handle = GolemancyRuntime.handle(golem);
    if (handle.isEmpty() || !GolemancySupport.ownerMasterworked(this, handle.get().owner())) {
      return;
    }
    AdaptApi.scheduler().runEntity(golem, () -> {
      LivingRef next = nearestEnemy(golem, frozen, radius);
      if (next != null) {
        throwExtra(golem, next);
      }
    });
  }

  private static LivingRef nearestEnemy(MobRef golem, UUID skip, double radius) {
    if (!golem.isValid() || golem.isDead() || !(radius > 0D)) {
      return null;
    }
    Loc at = golem.location();
    LivingRef nearest = null;
    double best = radius * radius;
    for (LivingRef candidate : GolemIronFrame.nearbyLiving(at, radius)) {
      if (candidate.uuid().equals(skip) || candidate.isDead() || !candidate.has(EntityTrait.ENEMY)) {
        continue;
      }
      double distance = candidate.location().distanceSquared(at);
      if (distance <= best) {
        nearest = candidate;
        best = distance;
      }
    }
    return nearest;
  }

  private void throwExtra(MobRef golem, LivingRef target) {
    boolean awake = GolemancyRuntime.handle(golem).filter(handle -> !handle.isDormant()).isPresent();
    if (!awake || !golem.isValid() || golem.isDead() || !target.isValid() || target.isDead() || !golem.world().uid().equals(target.world().uid())) {
      return;
    }
    throwingExtra.add(golem.uuid());
    try {
      if (!golem.rangedAttack(target)) {
        launchSnowball(golem, target);
      }
    } finally {
      throwingExtra.remove(golem.uuid());
    }
  }

  private static void launchSnowball(MobRef golem, LivingRef target) {
    golem.world().spawn(SNOWBALL, golem.eyeLocation(), spawned -> {
      if (spawned instanceof ProjectileRef projectile) {
        projectile.setShooter(golem);
      }
      spawned.setVelocity(FrostFrameRules.snowballVelocity(golem.eyeLocation(), target.eyeLocation()));
    });
  }

  private record SnowballHit(LivingRef victim, int level, MobRef golem) {
  }

  private final class FrameStats implements GolemStatSource {
    @Override
    public String id() {
      return STAT_SOURCE;
    }

    @Override
    public List<GolemStatDelta> deltas(GolemHandle handle) {
      if (handle.body() != GolemBody.FROST) {
        return List.of();
      }
      int level = ownerLevel(handle);
      Variant variant = variantOf(handle.entity()).orElse(null);
      return variant == null ? frameStats(getConfig(), GolemBody.FROST, level) : variantStats(variant, level);
    }
  }

  @ConfigDescription("Strengthens your bound frost golems with extra health, damaging snowballs and protection from rain and heat.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Extra maximum health for your bound frost golems, by Frost Frame level from level 1 upward.", impact = "Higher values make frost golems tougher; a golem heals by any gain above the highest maximum health it has had.")
    List<Integer> healthBonusByLevel = new ArrayList<>(List.of(4, 8, 12, 16, 20));
    @ConfigDoc(value = "Damage a bound frost golem's snowball deals to the golem's target or a hostile mob, by Frost Frame level from level 1 upward.", impact = "Higher values make snowballs hit harder; snowballs never deal less than vanilla, such as 3 against blazes.")
    List<Integer> snowballDamageByLevel = new ArrayList<>(List.of(1, 2, 2, 3, 4));
    @ConfigDoc(value = "Multiplier on the damage bound frost golems take in warm biomes, by Frost Frame level from level 1 upward.", impact = "Lower values protect frost golems in warm biomes; 0 makes them immune.")
    List<Double> warmBiomeDamageMultiplierByLevel = new ArrayList<>(List.of(1.0, 0.5, 0.0, 0.0, 0.0));
    @ConfigDoc(value = "Frost Frame level at which snowball hits slow the target with Chill.", impact = "Lower values unlock Chill sooner.")
    int chillLevel = 3;
    @ConfigDoc(value = "Ticks of Slowness I a Chill snowball hit applies.", impact = "Higher values keep targets slowed longer.")
    int chillTicks = 40;
    @ConfigDoc(value = "Frost Frame level at which bound frost golems can throw an extra snowball.", impact = "Lower values unlock the faster fire rate sooner.")
    int fireRateBonusLevel = 4;
    @ConfigDoc(value = "Chance, from 0 to 1, that each snowball a bound frost golem throws is followed 5 ticks later by a second one at the same target.", impact = "Higher values raise the fire rate.")
    double extraSnowballChance = 0.25;
    @ConfigDoc(value = "Frost Frame level at which snowball hits can freeze the target with Frostbite.", impact = "Lower values unlock Frostbite sooner.")
    int frostbiteLevel = 5;
    @ConfigDoc(value = "Snowball hits that must land on one target within frostbiteWindowMillis to freeze it.", impact = "Lower values freeze targets sooner.")
    int frostbiteHits = 4;
    @ConfigDoc(value = "Milliseconds within which the frostbiteHits snowball hits must land.", impact = "Higher values make Frostbite easier to trigger.")
    long frostbiteWindowMillis = 5000;
    @ConfigDoc(value = "Ticks a Frostbite target stays fully frozen before it starts to thaw.", impact = "Higher values keep targets frozen longer.")
    int frostbiteFreezeTicks = 100;
    @ConfigDoc(value = "Milliseconds before Frostbite can freeze the same target again.", impact = "Lower values let Frostbite freeze a target more often.")
    long frostbitePerTargetCooldownMillis = 10000;
    @ConfigDoc(value = "Blocks around a frost golem within which, while you have Golemancy masterworked, a Frostbite freeze makes it throw a bonus snowball at the nearest other hostile mob.", impact = "Higher values find bonus targets farther from the golem.")
    double masterworkFrostbiteShotRadius = 10.0;
    @ConfigDoc(value = "Masterwork: blocks around each of your awake frost golems within which hostile mobs are slowed while you have the Golems masterwork group (Apex Forms), from 0 to 16.", impact = "Higher values slow hostiles farther from the golem; 0 turns the aura off.")
    double masterworkApexSlowRadius = 4.0;
    @ConfigDoc(value = "Masterwork: ticks of Slowness I each Apex Forms aura pulse gives the hostile mobs it reaches. Values below 1 load as 1.", impact = "Higher values keep hostiles slowed longer after they leave the aura.")
    int masterworkApexSlowTicks = 30;
    @ConfigDoc(value = "Masterwork: milliseconds between Apex Forms aura pulses. Values below 250 load as 250.", impact = "Lower values catch hostiles entering the aura sooner but cost more server time.")
    long masterworkApexPulseMillis = 1000;

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@1"));
    }
  }
  /** The melee a variant without snowballs swings instead: walks to its target and hits it for the variant's melee damage. */
  static final class VariantMelee implements AdaptGoal {
    static final Id KEY = Id.adapt("golemancy/frost_variant_melee");
    private static final double REACH = 2D;
    private static final double SPEED = 1.1D;
    private static final long SWING_MILLIS = 1_000L;

    private final MobRef golem;
    private final DoubleSupplier damage;
    private long nextSwing;

    VariantMelee(MobRef golem, DoubleSupplier damage) {
      this.golem = golem;
      this.damage = damage;
    }

    @Override
    public Id key() {
      return KEY;
    }

    @Override
    public Set<GoalFlag> flags() {
      return Set.of(GoalFlag.MOVE, GoalFlag.LOOK);
    }

    @Override
    public boolean shouldActivate() {
      LivingRef target = golem.target();
      return golem.isValid() && target != null && target.isValid() && !target.isDead() && target.location().sameWorld(golem.location());
    }

    @Override
    public void tick() {
      LivingRef target = golem.target();
      if (target == null) {
        return;
      }
      if (golem.location().distanceSquared(target.location()) > REACH * REACH) {
        golem.pathTo(target.location(), SPEED);
        return;
      }
      long now = System.currentTimeMillis();
      double hit = damage.getAsDouble();
      if (now >= nextSwing && hit > 0D) {
        nextSwing = now + SWING_MILLIS;
        target.damage(hit, golem);
      }
    }

    @Override
    public void stop() {
      golem.stopPathing();
    }
  }
}
