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
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ShapedRecipeParser;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.golem.GolemBrain;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemRigs;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.golem.item.ConfiguredShapedRecipe;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.golem.node.NodeBehaviors;
import art.arcane.adapt.content.minion.MinionTargeting;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GolemGuardianCore extends SimpleAdaptation<GolemGuardianCore.Config> {
  public static final Id ID = Id.adapt("golem/guardian_core");
  static final String CORE_RECIPE = "golemancy-guardian-core";
  static final String NODE_RECIPE = "golemancy-guard-node";
  private static final int RECIPE_LEVEL = 1;
  private static final int MAX_LAST_STAND_AMPLIFIER = 3;
  private static final long STANCE_GAP_MILLIS = 2_000L;
  private static final int TICKS_PER_SECOND = 20;
  private static final long SWEEP_INTERVAL_MILLIS = 5_000L;
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id COPPER_PLACE = Id.minecraft("block.copper.place");
  private static final Id COPPER_GRATE = Id.minecraft("copper_grate");
  private static final Id IRON_BARS = Id.minecraft("iron_bars");
  private static final int PLATE_TICKS = 10;
  private static final double[] PLATE_TURNS = {0D, 40D, -40D};
  private static final double PLATE_WIDTH = 0.4D;
  private static final double PLATE_DEPTH = 0.05D;
  private static final double GONE = 0.001D;
  private static final Vec3 MIDDLE = new Vec3(0.5D, 0.5D, 0.5D);
  private static final List<PlayerPreference<?>> PREFERENCES =
      List.of(CommonPreferences.ENABLED, GolemancyPreferences.INTERCEPT, GolemancyPreferences.RETALIATE_PLAYERS);

  private final OwnerPreferences owners = new OwnerPreferences(this);
  private final GuardNodeBehavior guard = new GuardNodeBehavior(this);
  private final GuardianTargetPolicy targets = new GuardianTargetPolicy(this, guard, () -> AdaptApi.clock().millis());
  private final Map<UUID, Attack> attacks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> lastStands = new ConcurrentHashMap<>();
  private final Map<UUID, Long> stances = new ConcurrentHashMap<>();
  private final Map<UUID, Attack> marks = new ConcurrentHashMap<>();

  public GolemGuardianCore() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_STACK_LIMITS, "golem items stack up to their base item's limit"));
    registerConfiguration(Config.class);
    setLocalizationKey("adapt.golemancy.guardian_core");
    setIcon(Id.minecraft("shield"));
    setInterval(SWEEP_INTERVAL_MILLIS);
    ShapedRecipeParser parser = ShapedRecipeParser.platform(GolemItems.resolver());
    registerGiveItem(GolemItems.giveId("core/" + GolemCoreType.GUARDIAN.id()), () -> GolemItems.core(GolemCoreType.GUARDIAN));
    registerGiveItem(GolemItems.giveId("node/" + NodeType.GUARD.id()), () -> GolemItems.node(NodeType.GUARD));
    GolemancySupport.registerRecipe(this, parser, CORE_RECIPE, getConfig().guardianCoreRecipe, RECIPE_LEVEL);
    GolemancySupport.registerRecipe(this, parser, NODE_RECIPE, getConfig().guardNodeRecipe, RECIPE_LEVEL);
  }

  @Override
  public void unregister() {
    GolemancyRuntime.clearTargetPolicy(GolemCoreType.GUARDIAN, targets);
    NodeBehaviors.unregister(NodeType.GUARD, guard);
    attacks.clear();
    lastStands.clear();
    marks.clear();
    targets.forget();
    super.unregister();
  }

  @Override
  protected void onRuntimeActivated() {
    GolemancyRuntime.setTargetPolicy(GolemCoreType.GUARDIAN, targets);
    NodeBehaviors.register(NodeType.GUARD, guard);
  }

  @Override
  protected void normalizeLoadedConfig(Config loadedConfig) {
    loadedConfig.sentryRange = GuardianRules.sentryRange(loadedConfig.sentryRange);
    loadedConfig.interceptIntervalMillis = GuardianRules.interceptInterval(loadedConfig.interceptIntervalMillis);
    loadedConfig.bulwarkRadius = GuardianRules.bulwarkRadius(loadedConfig.bulwarkRadius);
    loadedConfig.bulwarkDamageReduction = GuardianRules.fraction(loadedConfig.bulwarkDamageReduction, 0D);
    loadedConfig.lastStandHealthFraction = GuardianRules.fraction(loadedConfig.lastStandHealthFraction, 0D);
  }




  @Override
  public void addStats(int level, StatLines v) {
    Config config = getConfig();
    statLore(v, GuardianRules.perception(config.perceptionByLevel, level, 0D, GolemancyRuntime.brainSettings().leashRadius()), 1);
    if (GolemancyRules.unlocked(level, config.interceptLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.guardian_core.lore2"));
    }
    if (GolemancyRules.unlocked(level, config.retaliateLevel)) {
      unlockLore(v, Text.key("adapt.golemancy.guardian_core.lore3"));
    }
    if (GolemancyRules.unlocked(level, config.bulwarkLevel)) {
      statLore(v, Format.pc(config.bulwarkDamageReduction, 0), 4);
    }
    if (GolemancyRules.unlocked(level, config.lastStandLevel)) {
      statLore(v, Math.max(1, config.lastStandTicks) / TICKS_PER_SECOND, 5);
    }
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return PREFERENCES;
  }

  @Override
  public boolean isPlayerPreferenceVisible(PlayerProfile player, PlayerPreference<?> preference) {
    Config config = getConfig();
    if (preference == GolemancyPreferences.INTERCEPT) {
      return GolemancyRules.unlocked(ownerEffectLevel(player.uuid()), config.interceptLevel);
    }
    return preference != GolemancyPreferences.RETALIATE_PLAYERS || GolemancyRules.unlocked(ownerEffectLevel(player.uuid()), config.retaliateLevel);
  }

  @Override
  public boolean hasTickDemand() {
    return !attacks.isEmpty() || !lastStands.isEmpty() || !stances.isEmpty() || !marks.isEmpty() || targets.pending();
  }

  @Override
  public void onTick() {
    long now = AdaptApi.clock().millis();
    long window = retaliateWindow();
    attacks.values().removeIf(attack -> now - attack.at() >= window);
    lastStands.values().removeIf(readyAt -> now >= readyAt);
    targets.sweep(now);
    stances.values().removeIf((Long at) -> now - at >= STANCE_GAP_MILLIS);
    long marked = markWindow();
    marks.values().removeIf((Attack mark) -> now - mark.at() >= marked);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef owner = guarded(e.entity());
    if (owner == null) {
      return;
    }
    LivingRef attacker = attacker(e.damager());
    if (attacker == null || attacker.uuid().equals(owner.uuid())) {
      return;
    }
    if (GolemancyRules.unlocked(getActiveLevel(owner), getConfig().retaliateLevel)) {
      attacks.put(owner.uuid(), new Attack(attacker, AdaptApi.clock().millis()));
    }
    alertGuardians(owner.uuid());
    stances(owner.uuid(), attacker);
  }

  /** Bodyguards: a creature the owner hits near their guards is slowed, and those guards go after it. */
  @Handle(priority = EventPriority.MONITOR)
  public void bodyguards(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef target) || target instanceof PlayerRef || !(attacker(e.damager()) instanceof PlayerRef owner)
        || !mastery(owner, Bodyguards.ID) || Bodyguards.owned(owner, target)) {
      return;
    }
    Config config = getConfig();
    List<GolemHandle> guardians = Bodyguards.guardians(owner, target, config.masteryBodyguardsRadius);
    List<MobRef> skeletons = Bodyguards.skeletons(owner, target, config.masteryBodyguardsRadius);
    if (guardians.isEmpty() && skeletons.isEmpty()) {
      return;
    }
    AdaptAttributeService.get().applyTimed(target, Bodyguards.ID.toString(), "slow", Attributes.MOVEMENT_SPEED,
        -Math.clamp(config.masteryBodyguardsSlow, 0D, 1D), AttributeOperation.ADD_MULTIPLIED_TOTAL, Math.max(1, config.masteryBodyguardsSlowTicks));
    long now = AdaptApi.clock().millis();
    for (GolemHandle handle : guardians) {
      marks.put(handle.id(), new Attack(target, now));
      MobRef golem = handle.entity();
      AdaptApi.scheduler().runEntity(golem, () -> {
        golem.setTarget(target);
        alert(handle);
      });
    }
    for (MobRef skeleton : skeletons) {
      AdaptApi.scheduler().runEntity(skeleton, () -> skeleton.setTarget(target));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityTargetEvent e) {
    LivingRef target = e.target();
    UUID warder = target instanceof PlayerRef owner ? owner.uuid() : Bodyguards.wardOwner(target);
    if (warder != null) {
      alertGuardians(warder);
      stances(warder, e.entity());
      return;
    }
    if (target instanceof MobRef golem) {
      GolemancyRuntime.handle(golem).filter(GolemGuardianCore::awakeGuardian).ifPresent((GolemHandle handle) -> {
        alert(handle);
        stance(handle, e.entity());
      });
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void shieldOwner(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef owner) || !GuardianRules.shields(e.cause())) {
      return;
    }
    Config config = getConfig();
    if (!GolemancyRules.unlocked(getActiveLevel(owner), config.bulwarkLevel)) {
      return;
    }
    int guardians = guardiansNear(owner, config.bulwarkRadius, masterworked(owner) ? Math.max(1, config.masterworkBulwarkMaxGuardians) : 1);
    if (guardians < 1) {
      return;
    }
    e.setDamage(GuardianRules.bulwarkDamage(e.damage(), config.bulwarkDamageReduction * guardians));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void guardianHurt(EntityDamageEvent e) {
    if (!(e.entity() instanceof MobRef golem)) {
      return;
    }
    Optional<GolemHandle> bound = GolemancyRuntime.handle(golem).filter(GolemGuardianCore::awakeGuardian);
    if (bound.isEmpty()) {
      return;
    }
    GolemHandle handle = bound.get();
    alert(handle);
    Config config = getConfig();
    if (!GolemancyRules.unlocked(ownerLevel(handle), config.lastStandLevel)
        || !GuardianRules.lastStand(golem.health() - e.finalDamage(), GolemVitals.maxHealth(golem), config.lastStandHealthFraction)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long readyAt = lastStands.get(handle.id());
    if (readyAt != null && now < readyAt) {
      return;
    }
    lastStands.put(handle.id(), now + Math.max(0L, config.lastStandCooldownMillis));
    int ticks = Math.max(1, config.lastStandTicks);
    golem.addEffect(EffectInstance.of(RESISTANCE, ticks, Math.min(MAX_LAST_STAND_AMPLIFIER, Math.max(0, config.lastStandAmplifier))));
    lastStandFx(handle, golem, ticks, Math.max(0L, config.lastStandCooldownMillis));
  }

  /** A copper band cinches round the guardian's chest over a turquoise core, held while Last Stand lasts. */
  private void lastStandFx(GolemHandle handle, MobRef golem, int ticks, long cooldownMillis) {
    PlayerRef owner = AdaptApi.platform().host().player(handle.owner());
    double height = golem.height();
    cue(golem, new FxCue(GolemancyDeclarations.CUE_LAST_STAND, FxArgs.builder().number("height", height).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(Particles.GLOW, 4, 0D, height * 0.55D, 0D, 0.15D, 0D)
            .ring(Particles.WAX_ON, 0.6D, 3, height * 0.55D)
            .chord(Sounds.ENTITY_IRON_GOLEM_REPAIR, 0.8F, 0.8F, COPPER_PLACE, 0.5F, 0.7F));
    FxAttach hold = Fx.attachForClients(this, golem, new FxCue(GolemancyDeclarations.CUE_LAST_STAND_HOLD,
        FxArgs.builder().integer("ticks", ticks).number("height", height).build()), FxKind.AESTHETIC, owner);
    AdaptApi.scheduler().runEntity(golem, hold::end, ticks, hold::end);
    if (owner != null) {
      HudStatus.cooldown(owner, this, cooldownMillis);
    }
  }

  Config config() {
    return getConfig();
  }

  /** The player itself, or the online owner whose Bodyguards ward covers {@code entity}; null otherwise. */
  private static @Nullable PlayerRef guarded(EntityRef entity) {
    if (entity instanceof PlayerRef player) {
      return player;
    }
    UUID warder = entity instanceof LivingRef living ? Bodyguards.wardOwner(living) : null;
    return warder == null ? null : AdaptApi.platform().host().player(warder);
  }

  /** Bulwark Presence's damage fraction once the owner's Guardian Core level unlocks it, otherwise 0. */
  public double bulwarkReduction(PlayerRef owner) {
    Config config = getConfig();
    return GolemancyRules.unlocked(getActiveLevel(owner), config.bulwarkLevel) ? config.bulwarkDamageReduction : 0D;
  }

  /** True when {@code remaining} health is at or under Last Stand's threshold of the entity's maximum health. */
  public boolean lastStand(LivingRef entity, double remaining) {
    return GuardianRules.lastStand(remaining, GolemVitals.maxHealth(entity), getConfig().lastStandHealthFraction);
  }

  /** True when the golem is an awake Guardian whose guard point is its owner, that is, it follows the owner. */
  public static boolean defendsOwner(GolemHandle golem) {
    return awakeGuardian(golem) && golem.mode() == GolemMode.FOLLOW;
  }

  /** The Bodyguards Mastery's values its perk text names. */
  public Map<String, String> bodyguardsValues() {
    return Map.of("slow", Format.pc(getConfig().masteryBodyguardsSlow, 0));
  }

  int ownerLevel(GolemHandle handle) {
    return ownerEffectLevel(handle.owner());
  }

  boolean canEngage(PlayerRef owner, MinionTargeting.Candidate candidate) {
    return MinionTargeting.canDamageOwned(this, owner, candidate);
  }

  boolean intercepts(UUID owner) {
    return owners.enabled(owner, GolemancyPreferences.INTERCEPT);
  }

  boolean retaliatesAgainstPlayers(UUID owner) {
    return owners.enabled(owner, GolemancyPreferences.RETALIATE_PLAYERS);
  }

  LivingRef recentAttacker(UUID owner, long nowMillis) {
    Attack attack = attacks.get(owner);
    return attack != null && nowMillis - attack.at() < retaliateWindow() ? attack.attacker() : null;
  }

  /** The creature the owner sent this Guardian after with Bodyguards, while the order lasts. */
  @Nullable LivingRef bodyguardsMark(UUID golem, long nowMillis) {
    Attack mark = marks.get(golem);
    return mark != null && nowMillis - mark.at() < markWindow() ? mark.attacker() : null;
  }

  private long markWindow() {
    return Math.max(0L, getConfig().masteryBodyguardsAttackMillis);
  }

  private long retaliateWindow() {
    return Math.max(0L, getConfig().retaliateWindowMillis);
  }

  /** The awake Guardians within {@code radius} of the owner, counted up to {@code limit}. */
  private int guardiansNear(PlayerRef owner, double radius, int limit) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return 0;
    }
    Loc at = owner.location();
    double reach = radius * radius;
    int found = 0;
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      if (!awakeGuardian(handle)) {
        continue;
      }
      MobRef golem = handle.entity();
      if (AdaptApi.scheduler().owns(golem) && golem.isValid() && at.world().equals(golem.world()) && golem.location().distanceSquared(at) <= reach
          && ++found >= limit) {
        return found;
      }
    }
    return found;
  }

  private static void alertGuardians(UUID owner) {
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    for (GolemHandle handle : registry.get().loadedOf(owner)) {
      if (awakeGuardian(handle)) {
        alert(handle);
      }
    }
  }

  private void stances(UUID owner, @Nullable EntityRef threat) {
    if (threat == null) {
      return;
    }
    GolemancyRuntime.registry().ifPresent((GolemRegistry registry) -> {
      for (GolemHandle handle : registry.loadedOf(owner)) {
        if (awakeGuardian(handle)) {
          stance(handle, threat);
        }
      }
    });
  }

  /** The guardian plants its feet with a faint shield arc toward the threat, on clients that play cues. */
  private void stance(GolemHandle handle, @Nullable EntityRef threat) {
    MobRef golem = handle.entity();
    if (threat == null || golem == null || !golem.isValid() || threat.world() == null || golem.world() == null
        || !Objects.equals(threat.world().uid(), golem.world().uid())) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long last = stances.get(golem.uuid());
    if (last != null && now - last < STANCE_GAP_MILLIS) {
      return;
    }
    stances.put(golem.uuid(), now);
    double yaw = Math.toDegrees(Math.atan2(threat.location().z() - golem.location().z(), threat.location().x() - golem.location().x()));
    double height = golem.height();
    Loc feet = golem.location();
    BlockRef below = feet.world().blockAt(feet.blockX(), (int) Math.floor(feet.y() - 0.1D), feet.blockZ());
    boolean solid = below != null && below.type() != null && !below.type().path().endsWith("air");
    ItemOps items = AdaptApi.platform().host().items();
    Id grate = items != null && items.isBlock(COPPER_GRATE) ? COPPER_GRATE : IRON_BARS;
    FxArgs.Builder args = FxArgs.builder().number("yaw", yaw).number("height", height).id("grate", grate);
    if (solid) {
      args.id("ground", below.type());
    }
    cue(golem, new FxCue(GolemancyDeclarations.CUE_GUARD_STANCE, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, null,
        (FxEmitter emitter) -> {
          if (solid) {
            emitter.particle(Particles.blockCrack(below.state()), 4, 0D, 0.1D, 0D, 0.3D, 0.05D);
          }
          emitter.chord(Sounds.ENTITY_IRON_GOLEM_STEP, 0.6F, 0.7F, COPPER_PLACE, 0.6F, 0.8F);
        });
    plates(golem, Math.toRadians(yaw), grate, height);
  }

  /** For viewers that draw no cues: three see-through grate blocks rise toward the threat, hold and sink. */
  private void plates(MobRef golem, double angle, Id grate, double height) {
    DisplayRig rig = GolemRigs.open(this, golem.location(), PLATE_TICKS + 4, FxKind.AESTHETIC, null, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    double radius = 0.45D + 0.2D * height;
    double tall = 0.28D * height;
    List<BlockDisplayRef> plates = new ArrayList<>();
    List<Vec3> risen = new ArrayList<>();
    List<Quat> faces = new ArrayList<>();
    for (double turn : PLATE_TURNS) {
      double at = angle + Math.toRadians(turn);
      Vec3 out = new Vec3(Math.cos(at), 0D, Math.sin(at));
      Vec3 along = new Vec3(-out.z(), 0D, out.x());
      Quat face = DisplayRig.basis(along, Vec3.UP, out);
      Vec3 centre = out.multiply(radius);
      BlockDisplayRef plate = rig.block(grate, DisplayRig.pinned(centre, face, new Vec3(PLATE_WIDTH, GONE, PLATE_DEPTH), MIDDLE), null);
      if (plate != null) {
        plates.add(plate);
        risen.add(centre.add(0D, tall * 0.5D, 0D));
        faces.add(face);
      }
    }
    if (plates.isEmpty()) {
      rig.close();
      return;
    }
    rig.reveal();
    rig.later(1, () -> {
      for (int index = 0; index < plates.size(); index++) {
        rig.pose(plates.get(index), DisplayRig.pinned(risen.get(index), faces.get(index), new Vec3(PLATE_WIDTH, tall, PLATE_DEPTH), MIDDLE), 3);
      }
    });
    rig.later(6, () -> {
      for (int index = 0; index < plates.size(); index++) {
        Vec3 sunk = risen.get(index).add(0D, -tall * 0.5D, 0D);
        rig.pose(plates.get(index), DisplayRig.pinned(sunk, faces.get(index), new Vec3(PLATE_WIDTH, GONE, PLATE_DEPTH), MIDDLE), 4);
      }
    });
    rig.later(PLATE_TICKS + 1, rig::close);
  }

  private static void alert(GolemHandle handle) {
    GolemancyRuntime.brain(handle.entity()).ifPresent(GolemBrain::alert);
  }

  static boolean awakeGuardian(GolemHandle handle) {
    return !handle.isDormant() && GolemMastery.cores(handle).contains(GolemCoreType.GUARDIAN);
  }

  private static LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile) {
      return projectile.shooter() instanceof LivingRef shooter ? shooter : null;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  private record Attack(LivingRef attacker, long at) {
  }

  @ConfigDescription("Golems bound with a Guardian Core defend their home, you or a Guard Node's area, and shield you as the core grows stronger.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Blocks around a Guardian's guard point within which it attacks hostile mobs, by Guardian Core level from level 1 upward. The guard point is you while the golem follows you, the spot where it was told to stay while it stays, and its home otherwise. Each value, plus the golem's Tide rune bonus, is clamped to 1 up to the skill's leashRadius.", impact = "Higher values let Guardians defend a wider area.")
    List<Integer> perceptionByLevel = new ArrayList<>(List.of(8, 12, 16, 20, 24));
    @ConfigDoc(value = "Lets Guardians attack creepers.", impact = "Turn on to have Guardians fight creepers, which can explode next to them.")
    boolean targetCreepers = false;
    @ConfigDoc(value = "Keeps Guardians from attacking mobs that have a custom name, unless Retaliate sends them after one that hurt you.", impact = "Turn off to let Guardians attack named mobs too.")
    boolean ignoreNamedMobs = true;
    @ConfigDoc(value = "Guardian Core level at which Guardians pull mobs that target you onto themselves with Intercept.", impact = "Lower values unlock Intercept sooner.")
    int interceptLevel = 2;
    @ConfigDoc(value = "Milliseconds between a Guardian's Intercept checks, at least 500.", impact = "Lower values pull mobs off you more often.")
    long interceptIntervalMillis = 3_000L;
    @ConfigDoc(value = "Guardian Core level at which Guardians attack whatever hurt you with Retaliate, including players where region protection allows PvP.", impact = "Lower values unlock Retaliate sooner.")
    int retaliateLevel = 3;
    @ConfigDoc(value = "Milliseconds after something hurts you during which your Guardians retaliate against it.", impact = "Higher values make Guardians chase attackers longer.")
    long retaliateWindowMillis = 5_000L;
    @ConfigDoc(value = "Guardian Core level at which you take less damage near your Guardians with Bulwark Presence.", impact = "Lower values unlock Bulwark Presence sooner.")
    int bulwarkLevel = 4;
    @ConfigDoc(value = "Blocks from one of your awake Guardians within which Bulwark Presence protects you, from 0 to 16.", impact = "Higher values protect you farther from your Guardians.")
    double bulwarkRadius = 4.0;
    @ConfigDoc(value = "Fraction of damage Bulwark Presence removes, from 0 to 1. 0.15 is 15% less. More Guardians nearby do not add to it.", impact = "Higher values make you take less damage near your Guardians.")
    double bulwarkDamageReduction = 0.15;
    @ConfigDoc(value = "Most awake Guardians whose Bulwark Presence stacks while you have Golemancy masterworked; each one near you adds bulwarkDamageReduction again. Values below 1 load as 1.", impact = "Higher values let more Guardians stack their protection.")
    int masterworkBulwarkMaxGuardians = 3;
    @ConfigDoc(value = "Guardian Core level at which badly hurt Guardians gain Resistance with Last Stand.", impact = "Lower values unlock Last Stand sooner.")
    int lastStandLevel = 5;
    @ConfigDoc(value = "Fraction of maximum health, from 0 to 1, that a Guardian must drop below for Last Stand to trigger. 0.2 is 20%.", impact = "Higher values trigger Last Stand earlier in a fight.")
    double lastStandHealthFraction = 0.2;
    @ConfigDoc(value = "Ticks of Resistance that Last Stand gives.", impact = "Higher values make Last Stand last longer.")
    int lastStandTicks = 100;
    @ConfigDoc(value = "Resistance amplifier Last Stand gives. 0 is Resistance I and 1 is Resistance II. Values above 3 count as 3.", impact = "Higher values make Last Stand block more damage.")
    int lastStandAmplifier = 1;
    @ConfigDoc(value = "Milliseconds after Last Stand triggers before it can trigger again on the same Guardian.", impact = "Lower values let Last Stand trigger more often.")
    long lastStandCooldownMillis = 60_000L;
    @ConfigDoc(value = "Blocks within which frost Guardians shoot, from 1 to 10, the snow golem's throwing range. Frost Guardians attack only mobs this close to them and never chase mobs farther away.", impact = "Higher values let frost Guardians shoot mobs farther away.")
    double sentryRange = 10.0;
    @ConfigDoc(value = "Bodyguards Mastery: blocks from a creature you hit within which your awake Guardians and skeletal servants count as near it.", impact = "Higher values let guards farther from the creature slow it and join the fight.")
    double masteryBodyguardsRadius = 8.0;
    @ConfigDoc(value = "Bodyguards Mastery: fraction of its movement speed a creature you hit near your guards loses, from 0 to 1. 0.2 is 20% slower.", impact = "Higher values slow the creature more.")
    double masteryBodyguardsSlow = 0.2;
    @ConfigDoc(value = "Bodyguards Mastery: ticks the slow lasts after each hit.", impact = "Higher values keep the creature slowed longer.")
    int masteryBodyguardsSlowTicks = 60;
    @ConfigDoc(value = "Bodyguards Mastery: milliseconds your guards near the creature stay on it before they go back to their own targets.", impact = "Higher values keep your guards on the creature longer.")
    long masteryBodyguardsAttackMillis = 10_000L;
    @ConfigDoc(value = "Crafting recipe for the Guardian Core, unlocked at Guardian Core level 1.", impact = "Edit the rows, keys, result or amount to change the recipe; changes apply after a restart.")
    ConfiguredShapedRecipe guardianCoreRecipe = new ConfiguredShapedRecipe()
        .rows(" X ", "YBY", " Z ")
        .key('X', "IRON_SWORD")
        .key('Y', "IRON_INGOT")
        .key('Z', "SHIELD")
        .key('B', "golemancy:blank_core")
        .result("golemancy:core/guardian", 1);
    @ConfigDoc(value = "Crafting recipe for the Guard Node, unlocked at Guardian Core level 1.", impact = "Edit the rows, keys, result or amount to change the recipe; changes apply after a restart.")
    ConfiguredShapedRecipe guardNodeRecipe = new ConfiguredShapedRecipe()
        .rows(" X ", " B ", "   ")
        .key('X', "IRON_SWORD")
        .key('B', "golemancy:blank_node")
        .result("golemancy:node/guard", 1);

    public Config() {
      costFactor = 0.6;
      initialCost = 2;
      baseCost = 3;
      requires = new ArrayList<>(List.of("adapt:golem/animus_binding@1"));
    }
  }
}
