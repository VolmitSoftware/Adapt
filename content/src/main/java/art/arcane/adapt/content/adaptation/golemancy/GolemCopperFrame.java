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
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCapacity;
import art.arcane.adapt.content.golem.GolemGroupPerks;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemStatDelta;
import art.arcane.adapt.content.golem.GolemStatSource;
import art.arcane.adapt.content.golem.GolemStats;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.LightningStrikeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public class GolemCopperFrame extends SimpleAdaptation<GolemCopperFrame.Config> {
  public static final Id ID = Id.adapt("golem/copper_frame");
  static final String STAT_SOURCE = "copper_frame";
  static final String PATINA_SOURCE = "patina";
  private static final Id COPPER_GOLEM = Id.minecraft("copper_golem");
  private static final Id SPEED = Id.minecraft("speed");
  private static final int SPEED_II_AMPLIFIER = 1;
  private static final int TICKS_PER_SECOND = 20;
  private static final int ARC_GAP = 40;
  private static final int ARC_JITTER = 20;
  private static final int ARC_QUIET = 10;
  private static final Id COPPER_PLACE = Id.minecraft("block.copper.place");
  private static final Id COPPER_STEP = Id.minecraft("block.copper.step");
  private static final Id LIGHTNING_IMPACT = Id.minecraft("entity.lightning_bolt.impact");
  private static final long SWEEP_INTERVAL_MILLIS = 5_000L;
  private static final long MILLIS_PER_SECOND = 1_000L;
  private static final List<PlayerPreference<?>> PREFERENCES = List.of(CommonPreferences.ENABLED, GolemancyPreferences.STATIC_OVERDRIVE);

  private final OwnerPreferences owners = new OwnerPreferences(this);
  private final GolemStatSource frameStats = new FrameStats();
  private final GolemStatSource patinaStats = new PatinaStats();
  private final GolemCapacity.Source frameCarry = new FrameCarry();
  private final GolemWorkSpeed.Source overdriveSpeed = new OverdriveSpeed();
  private final Map<UUID, CopperFrameRules.Overdrive> overdrives = new ConcurrentHashMap<>();
  private final Map<UUID, Long> hitOverdriveReady = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> arcRuns = new ConcurrentHashMap<>();

  public GolemCopperFrame() {
    super(ID);
    needs(PlatformNeed.entity("copper_golem"));
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.copper_frame");
    setIcon(Id.minecraft("oxidized_copper"));
    setInterval(SWEEP_INTERVAL_MILLIS);
  }

  @Override
  public void unregister() {
    GolemStats.unregister(frameStats);
    GolemStats.unregister(patinaStats);
    GolemCapacity.unregister(frameCarry);
    GolemWorkSpeed.unregister(overdriveSpeed);
    overdrives.clear();
    hitOverdriveReady.clear();
    arcRuns.clear();
    super.unregister();
  }

  @Override
  protected void onRuntimeActivated() {
    GolemStats.register(frameStats);
    GolemStats.register(patinaStats);
    GolemCapacity.register(frameCarry);
    GolemWorkSpeed.register(overdriveSpeed);
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.overdriveRadius = CopperFrameRules.overdriveRadius(loadedConfig.overdriveRadius);
    loadedConfig.masterworkApexHitCooldownSeconds = Math.max(1, loadedConfig.masterworkApexHitCooldownSeconds);
  }

  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, Math.max(0, AnimusBindingRules.atLevel(config.healthBonusByLevel, level, 0)), 1);
    statLore(v, CopperFrameRules.carry(config.carryByLevel, level), 2);
    double speed = AnimusBindingRules.atLevel(config.speedBonusByLevel, level, 0D);
    if (Double.isFinite(speed) && speed > 0D) {
      statLore(v, Format.pc(speed, 0), 3);
    }
    unlockLore(v, Text.key("adapt.golemancy.copper_frame.lore4"));
    statLore(v, CopperFrameRules.patinaArmor(1, level, config.patinaArmorPerStage, config.patinaArmorDoubleLevel), 5);
    double penalty = -CopperFrameRules.patinaSpeed(1, level, config.patinaSpeedPenaltyPerStage, config.patinaPenaltyRemovedLevel);
    if (penalty > 0D) {
      statLore(v, TextFormat.RED, "- ", Format.pc(penalty, 0), 6);
    }
    if (GolemancyRules.unlocked(level, config.overdriveLevel)) {
      statLore(v, overdriveSeconds(config), 7);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return PREFERENCES;
  }

  @Override
  public boolean isPlayerPreferenceVisible(PlayerProfile player, PlayerPreference<?> preference) {
    return preference != GolemancyPreferences.STATIC_OVERDRIVE || GolemancyRules.unlocked(ownerEffectLevel(player.uuid()), getConfig().overdriveLevel);
  }

  @Override
  public boolean hasTickDemand() {
    return !overdrives.isEmpty() || !hitOverdriveReady.isEmpty();
  }

  @Override
  public void onTick() {
    long now = System.currentTimeMillis();
    overdrives.values().removeIf(overdrive -> CopperFrameRules.expired(overdrive, now));
    hitOverdriveReady.values().removeIf(ready -> now >= ready);
  }



  @Handle(priority = EventPriority.MONITOR)
  public void on(LightningStrikeEvent e) {
    Loc strike = e.lightning() == null ? e.location() : e.lightning().location();
    double radius = getConfig().overdriveRadius;
    long now = System.currentTimeMillis();
    for (MobRef golem : nearbyCopperGolems(strike, radius)) {
      if (CopperFrameRules.withinRadius(golem.location().distanceSquared(strike), radius)) {
        overdrive(golem, now);
      }
    }
  }

  /** Apex Forms: with the Golems group, a copper golem's own hit starts Static Overdrive, once per golem every few seconds. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof MobRef golem) || !COPPER_GOLEM.equals(golem.type())) {
      return;
    }
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isEmpty() || bound.get().isDormant()) {
      return;
    }
    GolemHandle handle = bound.get();
    if (!apexForms(handle.owner()) || !allowsOverdrive(handle.owner())) {
      return;
    }
    Config config = getConfig();
    long now = System.currentTimeMillis();
    long cooldown = config.masterworkApexHitCooldownSeconds * MILLIS_PER_SECOND;
    AtomicBoolean claimed = new AtomicBoolean();
    hitOverdriveReady.compute(handle.id(), (UUID id, Long ready) -> {
      if (ready != null && now < ready) {
        return ready;
      }
      claimed.set(true);
      return now + cooldown;
    });
    if (!claimed.get()) {
      return;
    }
    overdrives.put(handle.id(), CopperFrameRules.overdrive(null, now, config.overdriveSeconds, 0));
    boost(golem, overdriveSeconds(config) * TICKS_PER_SECOND);
    GolemLoans.landed(this, handle.owner());
  }

  boolean apexForms(UUID owner) {
    return GolemGroupPerks.active(owner, GolemGroupPerks.GOLEMS);
  }

  /** The numbers the Golems group perk text names for copper golems. */
  public Map<String, String> apexFormsValues() {
    return Map.of("overdrive_cooldown", Format.duration(getConfig().masterworkApexHitCooldownSeconds * MILLIS_PER_SECOND, 0));
  }

  /** The same numbers from the default config, for a game version that registers no copper frame. */
  public static Map<String, String> apexFormsDefaults() {
    return Map.of("overdrive_cooldown", Format.duration(new Config().masterworkApexHitCooldownSeconds * MILLIS_PER_SECOND, 0));
  }

  private static List<MobRef> nearbyCopperGolems(Loc center, double radius) {
    List<MobRef> found = new ArrayList<>();
    WorldRef world = center.world();
    if (world == null || (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(center, radius, radius))) {
      return found;
    }
    for (EntityRef entity : world.nearbyEntities(center.position(), radius, radius, radius)) {
      if (entity instanceof MobRef mob && COPPER_GOLEM.equals(mob.type())) {
        found.add(mob);
      }
    }
    return found;
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    GolemancySupport.recordOwnerLevel(getId().toString(), player.uuid(), ownerEffectLevel(player.uuid()));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    AdaptApi.players().find(player).ifPresent((PlayerProfile owner) -> {
      owners.remember(owner);
      GolemancySupport.recordOwnerLevel(getId().toString(), player.uuid(), ownerEffectLevel(player.uuid()));
    });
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

  boolean allowsOverdrive(UUID owner) {
    return owners.enabled(owner, GolemancyPreferences.STATIC_OVERDRIVE);
  }

  void boost(MobRef golem, int ticks) {
    golem.addEffect(EffectInstance.of(SPEED, ticks, SPEED_II_AMPLIFIER));
    PlayerRef owner = GolemancyRuntime.handle(golem).map((GolemHandle handle) -> AdaptApi.platform().host().player(handle.owner()))
        .orElse(null);
    double height = golem.height();
    cue(golem, new FxCue(GolemancyDeclarations.CUE_COPPER_OVERDRIVE, FxArgs.builder().number("height", height).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .column(Particles.ELECTRIC_SPARK, 8, height)
            .chord(COPPER_PLACE, 0.7F, 0.8F, LIGHTNING_IMPACT, 0.2F, 1.8F));
    arcs(golem, owner, ticks);
  }

  /** Short sparks between the rod and a shoulder, 40 to 60 ticks apart, none in the boost's last 10 ticks. */
  private void arcs(MobRef golem, @Nullable PlayerRef owner, int ticks) {
    Integer generation = arcRuns.merge(golem.uuid(), 1, Integer::sum);
    arc(golem, owner, new Random(golem.uuid().getLeastSignificantBits() ^ System.nanoTime()), generation, 0, ticks);
  }

  private void arc(MobRef golem, @Nullable PlayerRef owner, Random random, int generation, int at, int ticks) {
    int next = at + ARC_GAP + random.nextInt(ARC_JITTER + 1);
    if (next > ticks - ARC_QUIET) {
      return;
    }
    AdaptApi.scheduler().runEntity(golem, () -> {
      Integer current = arcRuns.get(golem.uuid());
      if (!golem.isValid() || current == null || current != generation) {
        return;
      }
      double height = golem.height();
      int side = random.nextBoolean() ? 1 : -1;
      cue(golem, new FxCue(GolemancyDeclarations.CUE_COPPER_ARC, FxArgs.builder().number("height", height).number("side", side).build()),
          FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
              .particle(Particles.ELECTRIC_SPARK, 2, 0D, height, 0D, 0.1D, 0D)
              .sound(COPPER_STEP, 0.15F, 1.6F));
      arc(golem, owner, random, generation, next, ticks);
    }, next - at);
  }

  static List<GolemStatDelta> frameStats(Config config, GolemBody body, int level) {
    return body == GolemBody.COPPER ? CopperFrameRules.frameDeltas(config.healthBonusByLevel, config.speedBonusByLevel, level) : List.of();
  }

  static List<GolemStatDelta> patinaStats(Config config, GolemBody body, int stage, int level) {
    return body == GolemBody.COPPER
        ? CopperFrameRules.patinaDeltas(stage, level, config.patinaArmorPerStage, config.patinaSpeedPenaltyPerStage,
        config.patinaArmorDoubleLevel, config.patinaPenaltyRemovedLevel)
        : List.of();
  }

  static GolemCapacity.Contribution carry(Config config, GolemBody body, int level) {
    int carry = body == GolemBody.COPPER ? CopperFrameRules.carry(config.carryByLevel, level) : 0;
    return carry > 0 ? GolemCapacity.Contribution.atLeast(carry) : GolemCapacity.Contribution.NONE;
  }

  private void overdrive(MobRef golem, long now) {
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem);
    if (bound.isEmpty() || bound.get().isDormant()) {
      return;
    }
    GolemHandle handle = bound.get();
    Config config = getConfig();
    if (!GolemancyRules.unlocked(ownerLevel(handle), config.overdriveLevel) || !allowsOverdrive(handle.owner())) {
      return;
    }
    boolean masterwork = GolemancySupport.ownerMasterworked(this, handle.owner());
    int cooldownSeconds = masterwork ? 0 : config.overdriveCooldownSeconds;
    AtomicReference<CopperFrameRules.Overdrive> claimed = new AtomicReference<>();
    overdrives.compute(handle.id(), (id, current) -> {
      CopperFrameRules.Overdrive next = CopperFrameRules.overdrive(current, now, config.overdriveSeconds, cooldownSeconds);
      claimed.set(next);
      return next == null ? current : next;
    });
    CopperFrameRules.Overdrive started = claimed.get();
    if (started != null) {
      boost(golem, overdriveSeconds(config) * TICKS_PER_SECOND);
      GolemLoans.landed(this, handle.owner());
      if (!masterwork) {
        HudStatus.cooldown(handle.owner(), this, now, started.readyAt() - now);
      }
    }
  }

  private static int overdriveSeconds(Config config) {
    return Math.max(1, config.overdriveSeconds);
  }

  private final class FrameStats implements GolemStatSource {
    @Override
    public String id() {
      return STAT_SOURCE;
    }

    @Override
    public List<GolemStatDelta> deltas(GolemHandle handle) {
      return handle.body() == GolemBody.COPPER ? frameStats(getConfig(), GolemBody.COPPER, ownerLevel(handle)) : List.of();
    }
  }

  private final class PatinaStats implements GolemStatSource {
    @Override
    public String id() {
      return PATINA_SOURCE;
    }

    @Override
    public List<GolemStatDelta> deltas(GolemHandle handle) {
      if (handle.body() != GolemBody.COPPER || handle.patinaStage() < 1) {
        return List.of();
      }
      return patinaStats(getConfig(), GolemBody.COPPER, handle.patinaStage(), ownerLevel(handle));
    }
  }

  private final class FrameCarry implements GolemCapacity.Source {
    @Override
    public String id() {
      return STAT_SOURCE;
    }

    @Override
    public GolemCapacity.Contribution carry(GolemHandle handle) {
      return handle.body() == GolemBody.COPPER ? GolemCopperFrame.carry(getConfig(), GolemBody.COPPER, ownerLevel(handle)) : GolemCapacity.Contribution.NONE;
    }
  }

  private final class OverdriveSpeed implements GolemWorkSpeed.Source {
    @Override
    public String id() {
      return STAT_SOURCE;
    }

    @Override
    public double intervalMultiplier(GolemHandle handle) {
      if (handle.body() != GolemBody.COPPER || overdrives.isEmpty()) {
        return 1D;
      }
      return CopperFrameRules.workIntervalMultiplier(overdrives.get(handle.id()), System.currentTimeMillis(), getConfig().overdriveWorkIntervalMultiplier);
    }
  }

  @ConfigDescription("Lets you bind copper golems and strengthens them with extra health, carry capacity and speed, plus armor from their patina.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Extra maximum health for your bound copper golems, by Copper Frame level from level 1 upward.", impact = "Higher values make copper golems tougher; a golem heals by any gain above the highest maximum health it has had.")
    List<Integer> healthBonusByLevel = new ArrayList<>(List.of(4, 8, 12, 16, 20));
    @ConfigDoc(value = "Items your bound copper golems can carry at once, by Copper Frame level from level 1 upward. A value below the copper body's bodyCarryCopper keeps that base.", impact = "Higher values let working copper golems move more items per trip.")
    List<Integer> carryByLevel = new ArrayList<>(List.of(16, 32, 48, 64, 128));
    @ConfigDoc(value = "Fraction added to your bound copper golems' movement speed, by Copper Frame level from level 1 upward. 0.05 is 5% faster.", impact = "Higher values make copper golems walk faster.")
    List<Double> speedBonusByLevel = new ArrayList<>(List.of(0.0, 0.05, 0.10, 0.15, 0.20));
    @ConfigDoc(value = "Armor a bound copper golem gains for each oxidation stage, from 0 when unaffected to 3 when oxidized.", impact = "Higher values make weathered copper golems tougher.")
    int patinaArmorPerStage = 2;
    @ConfigDoc(value = "Fraction of movement speed a bound copper golem loses for each oxidation stage. 0.05 is 5% slower per stage.", impact = "Lower values keep weathered copper golems faster; 0 removes the slowdown.")
    double patinaSpeedPenaltyPerStage = 0.05;
    @ConfigDoc(value = "Copper Frame level at which patina armor is doubled.", impact = "Lower values double patina armor sooner.")
    int patinaArmorDoubleLevel = 3;
    @ConfigDoc(value = "Copper Frame level at which patina no longer slows copper golems.", impact = "Lower values remove the patina slowdown sooner.")
    int patinaPenaltyRemovedLevel = 5;
    @ConfigDoc(value = "Copper Frame level at which nearby lightning triggers Static Overdrive.", impact = "Lower values unlock Static Overdrive sooner.")
    int overdriveLevel = 4;
    @ConfigDoc(value = "Blocks from a lightning strike within which your bound copper golems gain Static Overdrive, from 0 to 64.", impact = "Higher values let lightning farther away overdrive your golems.")
    double overdriveRadius = 16;
    @ConfigDoc(value = "Seconds of Speed II and faster work that Static Overdrive gives.", impact = "Higher values keep golems overdriven longer.")
    int overdriveSeconds = 60;
    @ConfigDoc(value = "Seconds after a Static Overdrive starts before the same golem can be overdriven again.", impact = "Lower values let lightning overdrive a golem more often.")
    int overdriveCooldownSeconds = 300;
    @ConfigDoc(value = "Multiplier on a bound copper golem's work interval while Static Overdrive lasts. 0.5 makes it work twice as fast.", impact = "Lower values make overdriven golems work faster; 1 leaves the work interval unchanged.")
    double overdriveWorkIntervalMultiplier = 0.5;
    @ConfigDoc(value = "Masterwork: seconds after a bound copper golem's own hit starts Static Overdrive, while you have the Golems masterwork group (Apex Forms), before its hits can start it again. Values below 1 load as 1.", impact = "Lower values let copper golems restart Static Overdrive from their hits more often.")
    int masterworkApexHitCooldownSeconds = 20;

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@1"));
    }
  }
}
