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

package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.PressChain;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ExcavationEarthMover extends SimpleAdaptation<ExcavationEarthMover.Config> {
  static final int WAVE_TRAVEL_TICKS = 8;
  public static final Id ID = Id.adapt("excavation/earth_mover");
  public static final PlayerPreference<CommonPreferences.Toggle> IGNORE_PASSIVE = CommonPreferences.toggle("ignore-passive", Text.key("adapt.excavation.preferences.excavationearthmover.ignore-passive"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> FOOD_RESERVE = CommonPreferences.toggle("food-reserve", Text.key("adapt.excavation.preferences.excavationearthmover.food-reserve"), CommonPreferences.Toggle.OFF);
  public static final PlayerPreference<CommonPreferences.Toggle> OFFHAND = CommonPreferences.toggle("offhand-empty", Text.key("adapt.excavation.preferences.excavationearthmover.offhand-empty"), CommonPreferences.Toggle.OFF);

  private static final int HARD_MAX_CANDIDATES_PER_ACTIVATION = 32;
  private static final int HARD_MAX_AFFECTED_PER_ACTIVATION = 16;
  private static final int HARD_MAX_TARGET_FX_PER_ACTIVATION = 12;
  private static final int BATCH_TIMEOUT_TICKS = 20;
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  /** Earth Mover's pairs, run around a wave sent on the binding. */
  public static final PressChain PRESSES = new PressChain();
  private final Cooldowns cooldowns = cooldowns();
  private Subscription waveKey = Subscription.NONE;

  public ExcavationEarthMover() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("dirt"));
    setInterval(3730);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("dirt"))
        .key("challenge_excavation_earthmover_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.VANILLA)
        .build());
    registerMilestone("challenge_excavation_earthmover_250", "excavation.earth-mover.waves-unleashed", 250, 450);
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, IGNORE_PASSIVE, FOOD_RESERVE, OFFHAND), OFFHAND);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, Format.pc(getDamageMultiplier(level), 0), 2);
    statLore(v, Format.pc(getForce(level), 0), 3);
    statLore(v, Format.duration(getSlowTicks(level) * 50D, 1), 4);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 5);
    statLore(v, TextFormat.RED, "- ", getConfig().hungerCost, 6);
  }

  @Override
  protected void onRuntimeActivated() {
    waveKey = BindingRoute.on(ExcavationDeclarations.EARTH_MOVER, (PlayerRef p) -> PRESSES.reaches(p, this),
        this::pressed);
  }

  @Override
  public void unregister() {
    waveKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK) {
      return;
    }

    if (e.hand() != null && e.hand() != Hand.MAIN_HAND) {
      return;
    }

    PlayerRef p = e.player();
    if (!p.isSneaking() || BindingRoute.inputOn(this, p, OFFHAND) && !p.inventory().offHand().type().isAir()
        || !BindingRoute.vanilla(p, ExcavationDeclarations.EARTH_MOVER)) {
      return;
    }

    if (!ItemKinds.isShovel(p.inventory().mainHand())) {
      return;
    }

    if (action == InteractAction.RIGHT_CLICK_BLOCK && slamTakesOver(e)) {
      return;
    }
    wave(p);
  }

  private void pressed(PlayerRef p) {
    if (!ItemKinds.isShovel(p.inventory().mainHand())) {
      return;
    }
    PRESSES.run(this, p, (PlayerRef pressed) -> {
      for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
        if (upgrade instanceof Landshaper landshaper && landshaper.slam(pressed)) {
          return;
        }
      }
      wave(pressed);
    });
  }

  private void wave(PlayerRef p) {

    int hungerCost = getConfig().hungerCost;
    if (p.foodLevel() - hungerCost < (preferenceEnabled(p, FOOD_RESERVE) ? 8 : 0)) {
      return;
    }

    BlockActionContext context = resolveInteractContext(p, p.location());
    if (context == null) {
      return;
    }

    int level = context.level();
    long cooldownMillis = getCooldownMillis(level);
    if (!cooldowns.isReady(p.uuid(), cooldownMillis)) {
      return;
    }

    cooldowns.mark(p.uuid(), cooldownMillis);
    p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));

    double radius = getRadius(level);
    double force = getForce(level);
    double damage = DamageScaling.scaledDamage(
        shovelDamage(p.inventory().mainHand().type()),
        getDamageMultiplier(level)
    );
    int slowTicks = getSlowTicks(level);
    int slowAmplifier = getSlowAmplifier(level);
    Loc origin = p.location();
    BlockStateRef dirtData = AdaptApi.platform().host().items().blockState(DIRT);
    List<LivingRef> candidates = collectCandidates(p, origin, radius);
    renderWave(p, origin, radius);
    addStat(p, "excavation.earth-mover.waves-unleashed", 1);

    if (candidates.isEmpty()) {
      fx(origin, FxPriority.COMBAT, FxKind.FUNCTIONAL, p).sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.3f, 0.5f);
      return;
    }

    EarthMoverBatch batch = new EarthMoverBatch(p, origin, radius, getConfig().verticalRange, force,
        damage, getConfig().liftVelocity, slowTicks, slowAmplifier, getAffectedLimit(), getTargetFxLimit(),
        getConfig().xpPerMobHit, dirtData, candidates.size());
    boolean ripple = ExcavationFidelity.shocks();
    for (LivingRef enemy : candidates) {
      int delay = ripple ? arrivalTicks(origin, enemy.location(), radius) : 0;
      boolean queued = delay > 0
          ? AdaptApi.scheduler().runEntity(enemy, () -> inspectCandidateOwned(batch, enemy), delay)
          : AdaptApi.scheduler().runEntity(enemy, () -> inspectCandidateOwned(batch, enemy));
      if (!queued) {
        batch.complete();
      }
    }
    AdaptApi.scheduler().runEntity(p, batch::finishTimedOut, BATCH_TIMEOUT_TICKS);
  }

  /** Landshaper's dig slam answers a ready, payable sneak-right-click on top of a block in place of the wave. */
  private boolean slamTakesOver(PlayerInteractEvent e) {
    for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
      if (upgrade instanceof Landshaper landshaper && landshaper.slams(e)) {
        return true;
      }
    }
    return false;
  }

  private List<LivingRef> collectCandidates(PlayerRef player, Loc origin, double radius) {
    int limit = getCandidateLimit();
    List<LivingRef> candidates = new ArrayList<>(limit);
    for (EntityRef entity : origin.world().nearbyEntities(
        origin.position(), radius, getConfig().verticalRange, radius)) {
      if (!isEarthMoverTarget(entity) || !(entity instanceof LivingRef living)
          || !AdaptationDamageTargets.allows(entity, getConfig().ignorePassiveMobs || preferenceEnabled(player, IGNORE_PASSIVE))) {
        continue;
      }
      candidates.add(living);
      if (candidates.size() >= limit) {
        break;
      }
    }
    return candidates;
  }

  private void inspectCandidateOwned(EarthMoverBatch batch, LivingRef enemy) {
    if (batch.isFinalized() || !batch.hasAffectedCapacity()) {
      batch.complete();
      return;
    }
    Loc targetLocation = validTargetLocation(batch, enemy);
    if (targetLocation == null) {
      batch.complete();
      return;
    }

    if (!AdaptApi.scheduler().runEntity(batch.player, () -> authorizeCandidate(batch, enemy, targetLocation))) {
      batch.complete();
    }
  }

  private void authorizeCandidate(EarthMoverBatch batch, LivingRef enemy, Loc targetLocation) {
    if (batch.isFinalized() || !batch.player.isOnline() || !canPVE(batch.player, targetLocation)) {
      batch.complete();
      return;
    }

    if (!AdaptApi.scheduler().runEntity(enemy, () -> applyImpactOwned(batch, enemy))) {
      batch.complete();
    }
  }

  private void applyImpactOwned(EarthMoverBatch batch, LivingRef enemy) {
    if (batch.isFinalized()) {
      return;
    }
    Loc targetLocation = validTargetLocation(batch, enemy);
    if (targetLocation == null || !batch.claimAffected()) {
      batch.complete();
      return;
    }

    Vec3 direction = targetLocation.position().subtract(batch.origin.position()).withY(0);
    if (direction.lengthSquared() < 0.01D) {
      direction = new Vec3(1, 0, 0);
    }

    direction = direction.normalize().multiply(batch.force).withY(batch.liftVelocity);
    if (!ExcavationHeave.heave(batch.player, enemy, batch.damage, direction, SLOWNESS, batch.slowTicks,
        batch.slowAmplifier)) {
      batch.complete();
      return;
    }

    batch.markAffected();
    if (batch.claimTargetFx() && batch.dirtData != null) {
      ExcavationFidelity.cue(this, enemy.location(), "earth_pillar", FxArgs.builder().vector("push", direction)
              .id("block", DIRT).build(), FxPriority.COMBAT, FxKind.AESTHETIC, batch.player,
          (FxEmitter fx) -> fx.particle(Particles.blockCrack(batch.dirtData), 4, 0, 0.1D, 0, 0.2D, 0.05D));
    }
    batch.complete();
  }

  private Loc validTargetLocation(EarthMoverBatch batch, LivingRef enemy) {
    if (!enemy.isValid() || enemy.isDead() || isProtectedFriendly(null, enemy)
        || !AdaptationDamageTargets.allows(enemy, getConfig().ignorePassiveMobs)) {
      return null;
    }

    Loc location = enemy.location();
    if (location.world() == null || batch.origin.world() == null
        || !location.world().uid().equals(batch.origin.world().uid())
        || Math.abs(location.x() - batch.origin.x()) > batch.radius
        || Math.abs(location.y() - batch.origin.y()) > batch.verticalRange
        || Math.abs(location.z() - batch.origin.z()) > batch.radius) {
      return null;
    }
    return location;
  }

  /** Ticks the ripple takes from {@code origin} to {@code target}. */
  static int arrivalTicks(Loc origin, Loc target, double radius) {
    double reach = Math.hypot(target.x() - origin.x(), target.z() - origin.z());
    return (int) Math.round(WAVE_TRAVEL_TICKS * Math.min(1D, reach / Math.max(0.5D, radius)));
  }

  private void renderWave(PlayerRef p, Loc center, double radius) {
    if (ExcavationFidelity.shock(center, radius, getForce(getLevel(p)), WAVE_TRAVEL_TICKS, p)) {
      return;
    }
    ItemRef dirt = AdaptApi.platform().host().items().create(DIRT);
    timeline(center, FxKind.FUNCTIONAL, p)
        .duration(8)
        .priority(FxPriority.GAMEPLAY)
        .cullRadius(32)
        .frame((fx, tick, progress) -> {
          double r = 0.4D + ((radius - 0.4D) * progress);
          int points = 10 + (int) (progress * 14);
          fx.ring(Particles.itemCrack(dirt), r, points, 0.2D);
          fx.ring(Particles.CLOUD, r, Math.max(8, points / 2), 0.15D);
          if (tick == 0) {
            fx.chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1.0f, 0.6f, Sounds.ENTITY_ZOMBIE_ATTACK_IRON_DOOR, 0.4f, 0.5f, Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.5f, 0.6f);
          }
          if (tick == 7 && radius > 5.0D) {
            fx.particle(Particles.EXPLOSION, 1, 0, 0.3D, 0, 0, 0);
          }
        })
        .start();
  }

  private double getRadius(int level) {
    return getConfig().radiusBase + (getLevelPercent(level) * getConfig().radiusFactor);
  }

  private double getForce(int level) {
    return getConfig().forceBase + (getLevelPercent(level) * getConfig().forceFactor);
  }

  private double getDamageMultiplier(int level) {
    return Math.max(0D, getConfig().damageMultiplierBase
        + (getLevelPercent(level) * getConfig().damageMultiplierFactor));
  }

  static double shovelDamage(Id material) {
    if (!material.isMinecraft()) {
      return 0D;
    }
    return switch (material.path()) {
      case "wooden_shovel", "golden_shovel" -> 2.5D;
      case "stone_shovel", "copper_shovel" -> 3.5D;
      case "iron_shovel" -> 4.5D;
      case "diamond_shovel" -> 5.5D;
      case "netherite_shovel" -> 6.5D;
      default -> 0D;
    };
  }

  public static boolean isEarthMoverTarget(EntityRef entity) {
    return entity.has(EntityTrait.ENEMY);
  }

  private int getSlowTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().slowTicksBase + (getLevelPercent(level) * getConfig().slowTicksFactor)));
  }

  private int getSlowAmplifier(int level) {
    return Math.max(0, (int) Math.round(getLevelPercent(level) * getConfig().slowAmplifierMax));
  }

  private long getCooldownMillis(int level) {
    return scaledCooldown(
        getConfig().cooldownMillisBase,
        getConfig().cooldownMillisFactor,
        getLevelPercent(level),
        getConfig().cooldownScale
    );
  }

  static long scaledCooldown(double base, double factor, double levelPercent, double scale) {
    double safeScale = Double.isFinite(scale) ? Math.max(0D, Math.min(1D, scale)) : 0.5D;
    double configured = base - (Math.max(0D, Math.min(1D, levelPercent)) * factor);
    return Math.max(500L, Math.round(configured * safeScale));
  }

  private int getCandidateLimit() {
    return Math.max(1, Math.min(getConfig().maxCandidatesPerActivation, HARD_MAX_CANDIDATES_PER_ACTIVATION));
  }

  private int getAffectedLimit() {
    return Math.max(1, Math.min(Math.min(getConfig().maxAffectedPerActivation, getCandidateLimit()), HARD_MAX_AFFECTED_PER_ACTIVATION));
  }

  private int getTargetFxLimit() {
    return Math.max(0, Math.min(getConfig().maxTargetFxPerActivation, HARD_MAX_TARGET_FX_PER_ACTIVATION));
  }


  @ConfigDescription("Sneak-right-click the air with a shovel to damage, knock back, and slow hostile mobs with damage based on shovel tier.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Exclude passive and neutral mobs from area damage and its secondary effects.", impact = "When enabled, protected mobs do not consume target limits. Direct attacks and player targeting are unchanged.")
    boolean ignorePassiveMobs = false;
    @ConfigDoc(value = "Controls Radius Base for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusBase = 3;
    @ConfigDoc(value = "Controls Radius Factor for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double radiusFactor = 5;
    @ConfigDoc(value = "Controls Vertical Range for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double verticalRange = 3;
    @ConfigDoc(value = "Controls Force Base for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceBase = 0.6;
    @ConfigDoc(value = "Controls Force Factor for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double forceFactor = 1.0;
    @ConfigDoc(value = "Base multiplier applied to the held shovel's attack damage for Earth Mover.", impact = "Higher values increase wave damage at every adaptation level.")
    double damageMultiplierBase = 0.75;
    @ConfigDoc(value = "Additional held-shovel damage multiplier gained across Earth Mover levels.", impact = "Higher values make wave damage scale more strongly with adaptation level.")
    double damageMultiplierFactor = 0.75;
    @ConfigDoc(value = "Controls Lift Velocity for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double liftVelocity = 0.35;
    @ConfigDoc(value = "Controls Slow Ticks Base for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double slowTicksBase = 40;
    @ConfigDoc(value = "Controls Slow Ticks Factor for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double slowTicksFactor = 60;
    @ConfigDoc(value = "Controls Slow Amplifier Max for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double slowAmplifierMax = 2;
    @ConfigDoc(value = "Controls Cooldown Millis Base for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisBase = 16000;
    @ConfigDoc(value = "Controls Cooldown Millis Factor for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double cooldownMillisFactor = 8000;
    @ConfigDoc(value = "Multiplier applied to Earth Mover cooldowns after level scaling.", impact = "The default 0.5 halves the cooldown at every adaptation level.")
    double cooldownScale = 0.5;
    @ConfigDoc(value = "Hunger points consumed per earth wave.", impact = "Higher values drain more food per wave; activation fails when food is below the cost. Set to 0 to disable the hunger cost.")
    int hungerCost = 2;
    @ConfigDoc(value = "Controls Xp Per Mob Hit for the Excavation Earth Mover adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerMobHit = 6;
    @ConfigDoc(value = "Maximum hostile mobs inspected by one earth wave.", impact = "Lower values reduce dense-entity scheduling; values are clamped to an absolute maximum of 32.")
    int maxCandidatesPerActivation = 16;
    @ConfigDoc(value = "Maximum hostile mobs launched by one earth wave.", impact = "Lower values cap combat work and rewards in dense farms; values are clamped to an absolute maximum of 16.")
    int maxAffectedPerActivation = 12;
    @ConfigDoc(value = "Maximum launched mobs that receive individual block-particle effects.", impact = "Lower values reduce particle dispatch while preserving the main wave effect; values are clamped to an absolute maximum of 12.")
    int maxTargetFxPerActivation = 8;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }

  static final class DamageScaling {
    private DamageScaling() {
    }

    static double scaledDamage(double shovelDamage, double multiplier) {
      if (!Double.isFinite(shovelDamage) || !Double.isFinite(multiplier)) {
        return 0D;
      }
      return Math.max(0D, shovelDamage) * Math.max(0D, multiplier);
    }
  }

  private final class EarthMoverBatch {
    private final PlayerRef player;
    private final Loc origin;
    private final double radius;
    private final double verticalRange;
    private final double force;
    private final double damage;
    private final double liftVelocity;
    private final int slowTicks;
    private final int slowAmplifier;
    private final int affectedLimit;
    private final int targetFxLimit;
    private final double xpPerMobHit;
    private final BlockStateRef dirtData;
    private final AtomicInteger remaining;
    private final AtomicInteger admitted = new AtomicInteger();
    private final AtomicInteger affected = new AtomicInteger();
    private final AtomicInteger targetFx = new AtomicInteger();
    private final AtomicBoolean finalized = new AtomicBoolean();

    private EarthMoverBatch(PlayerRef player, Loc origin, double radius, double verticalRange, double force,
                            double damage, double liftVelocity, int slowTicks, int slowAmplifier, int affectedLimit,
                            int targetFxLimit, double xpPerMobHit, BlockStateRef dirtData, int candidates) {
      this.player = player;
      this.origin = origin;
      this.radius = radius;
      this.verticalRange = verticalRange;
      this.force = force;
      this.damage = damage;
      this.liftVelocity = liftVelocity;
      this.slowTicks = slowTicks;
      this.slowAmplifier = slowAmplifier;
      this.affectedLimit = affectedLimit;
      this.targetFxLimit = targetFxLimit;
      this.xpPerMobHit = xpPerMobHit;
      this.dirtData = dirtData;
      remaining = new AtomicInteger(candidates);
    }

    private synchronized boolean claimAffected() {
      if (finalized.get() || admitted.get() >= affectedLimit) {
        return false;
      }
      admitted.incrementAndGet();
      return true;
    }

    private boolean hasAffectedCapacity() {
      return admitted.get() < affectedLimit;
    }

    private void markAffected() {
      affected.incrementAndGet();
    }

    private boolean claimTargetFx() {
      return claim(targetFx, targetFxLimit);
    }

    private boolean claim(AtomicInteger counter, int limit) {
      int current = counter.get();
      while (current < limit) {
        if (counter.compareAndSet(current, current + 1)) {
          return true;
        }
        current = counter.get();
      }
      return false;
    }

    private void complete() {
      if (finalized.get() || remaining.decrementAndGet() != 0 || !markFinalized()) {
        return;
      }
      AdaptApi.scheduler().runEntity(player, this::finish);
    }

    private synchronized boolean markFinalized() {
      return finalized.compareAndSet(false, true);
    }

    private boolean isFinalized() {
      return finalized.get();
    }

    private void finishTimedOut() {
      if (markFinalized()) {
        finish();
      }
    }

    private void finish() {
      if (!player.isOnline()) {
        return;
      }

      int hit = affected.get();
      if (hit <= 0) {
        fx(origin, FxPriority.COMBAT, FxKind.FUNCTIONAL, player).sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.3f, 0.5f);
        return;
      }

      fx(origin, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_HOSTILE_BIG_FALL, 0.4f, 0.8f);
      addStat(player, "excavation.earth-mover.mobs-launched", hit);
      xp(player, hit * xpPerMobHit);
    }
  }
}
