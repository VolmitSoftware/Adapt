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

package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.AnchorPort;
import art.arcane.adapt.api.field.AnchorSpec;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.fx.TemporalFragments;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemCooldowns;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.PlatformHost;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import art.arcane.adapt.api.declare.Declarations;

public class ChronosTimeBomb extends SimpleAdaptation<ChronosTimeBomb.Config> {
  public static final Id ID = Id.adapt("chronos/time_bomb");
  private static final Map<Id, BiConsumer<PlayerRef, Loc>> DETONATIONS = new ConcurrentHashMap<>();
  public static final PlayerPreference<CommonPreferences.Toggle> CLOCK_SOUNDS = CommonPreferences.toggle("clock-sounds", Text.key("adapt.chronos.preferences.chronostimebomb.clock-sounds"), CommonPreferences.Toggle.ON);
  public static final PlayerPreference<CommonPreferences.Toggle> PRIVATE_VISUALS = CommonPreferences.toggle("private-visuals", Text.key("adapt.chronos.preferences.chronostimebomb.private-visuals"), CommonPreferences.Toggle.OFF);

  private static final EnumSet<InteractAction> SUPPORTED_ACTIONS = EnumSet.of(
      InteractAction.RIGHT_CLICK_AIR,
      InteractAction.RIGHT_CLICK_BLOCK
  );
  private static final Set<Id> THROWN_POTIONS = Set.of(Id.minecraft("splash_potion"), Id.minecraft("lingering_potion"));
  /** Where each real field's held sand look runs. */
  private static final Id FIELD_LOOKS = Id.adapt("chronos/time_bomb_look");
  private static final long ACTIVE_TICK_INTERVAL_MILLIS = 50L;
  private static final long IDLE_TICK_INTERVAL_MILLIS = Long.MAX_VALUE;
  private static final long MIN_FIELD_SCAN_INTERVAL_MILLIS = 200L;
  private static final long MAX_FIELD_SCAN_INTERVAL_MILLIS = 250L;
  private static final double HARD_MAX_FIELD_RADIUS = 16D;
  private static final int HARD_MAX_ACTIVE_FIELDS = 64;
  private static final int HARD_MAX_REGION_SCANS_PER_CYCLE = 128;
  private static final int HARD_MAX_REGION_SCANS_PER_FIELD = 16;
  private static final double[] FATIGUE_DIG_FACTORS = {0.3D, 0.09D, 0.0027D, 8.1E-4D};
  private static final int HARD_MAX_ENTITIES_PER_SCAN_CYCLE = 2048;
  private static final int HARD_MAX_ENTITIES_PER_FIELD = 256;
  private static final int HARD_MAX_ENTITIES_PER_REGION = 128;
  private static final int HARD_MAX_FROZEN_ENTITIES_PER_TICK = 512;
  private static final int HARD_MAX_FROZEN_PLAYERS_PER_TICK = 256;
  private static final int HARD_MAX_FIELD_FX_PARTICLES_PER_TICK = 4096;
  private static final int HARD_MAX_FIELD_FX_PARTICLES_PER_FIELD = 64;
  private static final int HARD_MAX_IMMEDIATE_FIELD_FX_PARTICLES = 512;
  /** Ticks a player may step out of a dome and back in without the fog fading out and in again. */
  private static final int HARD_MAX_FREEZE_FX_PARTICLES_PER_SCAN = 1024;
  private static final int HARD_MAX_FREEZE_FX_PARTICLES_PER_FIELD = 24;

  private final Map<UUID, Long> cooldowns;
  private final Map<UUID, Boolean> cooldownReadyNotify;
  private final List<TemporalField> fields;
  private final ChronosArmedThrows activeBombProjectiles;
  private final Map<UUID, FrozenEntityState> frozenEntities;
  private final Map<UUID, FrozenPlayerState> frozenPlayers;
  private final AtomicInteger immediateFieldFxBudget;
  /** Players whose dome fog is about to be stopped, by the leave that will stop it. */
  private final DataKey<Byte> frozenStampKey;
  private final DataKey<Byte> frozenPlayerStampKey;
  private final AtomicBoolean startupSweepDone;
  private Iterator<Map.Entry<UUID, FrozenEntityState>> frozenEntityCursor = Collections.emptyIterator();
  private Iterator<Map.Entry<UUID, FrozenPlayerState>> frozenPlayerCursor = Collections.emptyIterator();
  private int fieldScanRotation;
  private int presentationRotation;

  public ChronosTimeBomb() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.ITEM_COOLDOWN_GROUPS, "no cooldown sweep on the item"),
        PlatformNeed.attribute(Attributes.BLOCK_BREAK_SPEED));
    registerConfiguration(Config.class);
    registerItem(ChronoTimeBombItem.ITEM);
    registerGiveItem(Id.adapt("chronos/chrono_time_bomb"), ChronoTimeBombItem::withData);
    setIcon(Id.minecraft("tnt"));
    setInterval(IDLE_TICK_INTERVAL_MILLIS);

    registerRecipe(RecipeSpec.shapeless(Id.adapt("chronos-time-bomb"), List.of(Ingredient.of(Id.minecraft("snowball")), Ingredient.of(Id.minecraft("clock")),
            Ingredient.of(Id.minecraft("diamond")), Ingredient.of(Id.minecraft("sand"))), ChronoTimeBombItem.withData()));

    cooldowns = new ConcurrentHashMap<>();
    cooldownReadyNotify = new ConcurrentHashMap<>();
    fields = new CopyOnWriteArrayList<>();
    activeBombProjectiles = new ChronosArmedThrows();
    frozenEntities = new ConcurrentHashMap<>();
    frozenPlayers = new ConcurrentHashMap<>();
    immediateFieldFxBudget = new AtomicInteger(HARD_MAX_IMMEDIATE_FIELD_FX_PARTICLES);
    frozenStampKey = DataKey.adapt("chronos_time_bomb_frozen", DataCodecs.BYTE);
    frozenPlayerStampKey = DataKey.adapt("chronos_time_bomb_player_frozen", DataCodecs.BYTE);
    startupSweepDone = new AtomicBoolean(false);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ice"))
        .key("challenge_chronos_bomb_freeze_50")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("ice"))
        .key("challenge_chronos_bomb_crowd_8")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_chronos_bomb_freeze_50", "chronos.time-bomb.projectiles-frozen", 50, 500);
  }

  @Override
  protected void onRuntimeActivated() {
    wakeRuntime();
    for (PlayerRef player : host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> restoreStrandedFrozenPlayer(player));
    }
  }

  @Override
  public void unregister() {
    long now = System.currentTimeMillis();
    for (TemporalField field : fields) {
      field.zone.end(now);
    }
    fields.clear();
    DisplayRig.closeAll(this);
    activeBombProjectiles.clear();
    cooldowns.clear();
    cooldownReadyNotify.clear();

    List<Map.Entry<UUID, FrozenPlayerState>> players = new ArrayList<>(frozenPlayers.entrySet());
    List<Map.Entry<UUID, FrozenEntityState>> entities = new ArrayList<>(frozenEntities.entrySet());
    frozenPlayers.clear();
    frozenEntities.clear();
    frozenPlayerCursor = Collections.emptyIterator();
    frozenEntityCursor = Collections.emptyIterator();

    for (Map.Entry<UUID, FrozenPlayerState> entry : players) {
      PlayerRef player = host().player(entry.getKey());
      if (player != null) {
        boolean scheduled = AdaptApi.scheduler().runEntity(player, () -> unfreezePlayer(player, entry.getValue()));
        if (!scheduled && AdaptApi.scheduler().owns(player)) {
          unfreezePlayer(player, entry.getValue());
        }
      }
    }
    for (Map.Entry<UUID, FrozenEntityState> entry : entities) {
      EntityRef entity = host().entity(entry.getKey());
      if (entity != null) {
        boolean scheduled = AdaptApi.scheduler().runEntity(entity, () -> unfreezeEntity(entity, entry.getValue()));
        if (!scheduled && AdaptApi.scheduler().owns(entity)) {
          unfreezeEntity(entity, entry.getValue());
        }
      }
    }
    super.unregister();
  }


  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, CLOCK_SOUNDS, PRIVATE_VISUALS);
  }



  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getRadius(level), 1), 1);
    statLore(v, TextFormat.YELLOW, "+ ", (getDurationTicks(level) / 20D) + "s", 2);
    statLore(v, TextFormat.RED, "* ", (getCooldownMillis() / 1000D) + "s", 3);
    statLore(v, Format.pc(getConfig().damageTakenBonus, 0), 4);
    statLore(v, Format.pc(getConfig().projectileDamageBonus, 0), 5);
    statLore(v, Format.duration(getConfig().lingerTicks * 50D, 1), 6);
  }

  private ChronosFieldDamage.Zone openZone(UUID ownerId, Loc center, double radius, long endsAt) {
    return ChronosFieldDamage.open(ownerId, center, radius, endsAt,
        ChronosFieldDamage.Bonus.of(getConfig().damageTakenBonus, getConfig().projectileDamageBonus,
            getConfig().lingerTicks), this::isProtectedFriendlyOwned);
  }

  private double getRadius(int level) {
    double configured = getConfig().baseRadius + ((Math.max(1, level) - 1) * getConfig().radiusPerLevel);
    return Math.max(1D, Math.min(HARD_MAX_FIELD_RADIUS, configured));
  }

  private int getDurationTicks(int level) {
    return getConfig().baseDurationTicks + ((Math.max(1, level) - 1) * getConfig().durationPerLevelTicks);
  }

  private long getCooldownMillis() {
    return Math.max(0L, getConfig().cooldownMillis);
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    cooldownReadyNotify.remove(id);
    FrozenPlayerState state = frozenPlayers.remove(id);
    if (state != null) {
      unfreezePlayer(player, state);
    }
    activeBombProjectiles.forgetOwner(id);
  }

  @Handle
  public void on(PlayerJoinEvent e) {
    restoreStrandedFrozenPlayer(e.player());
  }

  /** The adaptation that throws bombs for the player: Frozen Moment once their Chronos line is mutated, otherwise this. */
  private Text needed(PlayerRef p) {
    PlayerProfile profile = getPlayer(p);
    String key = profile != null && profile.mutationOf(getSkill().getId()).isPresent()
        ? AdaptApi.content().adaptation(FrozenMoment.ID)
            .map((Adaptation<?> moment) -> moment instanceof SimpleAdaptation<?> simple ? simple.getLocalizationKey() : getLocalizationKey())
            .orElse(getLocalizationKey())
        : getLocalizationKey();
    return Text.key(key + ".name");
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    if (!governsThrow(e)) {
      return;
    }

    Hand handSlot = e.hand();
    if (handSlot == null) {
      return;
    }

    PlayerRef p = e.player();
    if (handSlot == Hand.OFF_HAND && ChronoTimeBombItem.isBindableItem(p.inventory().mainHand())) {
      return;
    }

    ItemRef hand = getItemInHand(p, handSlot);
    if (!ChronoTimeBombItem.isBindableItem(hand)) {
      return;
    }

    if (BlockClicks.opensBlock(e)) {
      e.setUseItem(UseResult.DENY);
      return;
    }

    if (!hasActiveAdaptation(p)) {
      e.setCancelled(true);
      HudStatus.show(p, this, Text.key("adapt.chronos.time_bomb.needs").with("adaptation", needed(p)));
      return;
    }

    if (ChronoTimeBombItem.ensureCooldownGroup(hand)) {
      if (handSlot == Hand.OFF_HAND) {
        p.inventory().setOffHand(hand);
      } else {
        p.inventory().setMainHand(hand);
      }
    }

    long now = System.currentTimeMillis();
    long cooldown = cooldowns.getOrDefault(p.uuid(), 0L);
    if (cooldown > now) {
      e.setCancelled(true);
      ItemCooldowns.pushGroup(p, ChronoTimeBombItem.ITEM.id(), cooldown - now);
      if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
        ChronosSoundFX.playClockReject(this, p);
      }
      return;
    }
    if (ThrownPort.current().available()) {
      e.setCancelled(true);
      e.setUseItem(UseResult.DENY);
      throwBomb(p, handSlot, hand, now);
    }
  }

  /**
   * The bomb where thrown things are real: one thrown item with its own spin and arc, opening the dome where it lands
   * instead of a lingering potion's cloud.
   */
  private void throwBomb(PlayerRef p, Hand handSlot, ItemRef hand, long now) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    Loc from = p.eyeLocation();
    Vec3 velocity = from.direction().multiply(getConfig().thrownVelocity);
    ThrownSpec spec = ThrownSpec.builder(AdaptIds.EntityStyles.THROWN_TIME_BOMB)
        .spin(18D)
        .gravity(0.03D)
        .onHit((ThrownHit hit) -> {
          landed(p.uuid(), level, hit.at());
          hit.thrown().remove();
        })
        .build();
    if (ThrownPort.current().throwItem(p, hand.copyWithAmount(1), from, velocity, spec).isEmpty()) {
      return;
    }
    hand.setAmount(hand.amount() - 1);
    p.inventory().setHand(handSlot, hand.amount() > 0 ? hand : null);
    long cooldownMillis = getCooldownMillis();
    cooldowns.put(p.uuid(), now + cooldownMillis);
    HudStatus.cooldown(p.uuid(), this, now, cooldownMillis);
    cooldownReadyNotify.put(p.uuid(), true);
    ItemCooldowns.pushGroup(p, ChronoTimeBombItem.ITEM.id(), cooldownMillis);
    if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
      ChronosSoundFX.playTimeBombArm(this, p);
    }
  }

  private void landed(UUID ownerId, int level, Loc at) {
    Loc center = at.add(0, getConfig().fieldCenterYOffset, 0);
    PlayerRef owner = host().player(ownerId);
    if (owner != null && !canInteract(owner, center)) {
      return;
    }
    AdaptApi.scheduler().runAt(center, () -> deployField(ownerId, level, center));
  }

  /**
   * The bomb leaves through the item use, so a denied block use (a sneaking click on a block, a protected block) does not
   * stop the throw; only a denied item use does.
   */
  static boolean governsThrow(PlayerInteractEvent e) {
    return SUPPORTED_ACTIONS.contains(e.action()) && e.useItem() != UseResult.DENY;
  }

  private ItemRef getItemInHand(PlayerRef p, Hand handSlot) {
    return handSlot == Hand.OFF_HAND
        ? p.inventory().offHand()
        : p.inventory().mainHand();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef potion = e.projectile();
    if (!THROWN_POTIONS.contains(potion.type())) {
      return;
    }

    if (!(potion.shooter() instanceof PlayerRef p)) {
      return;
    }

    ItemRef item = potion.item();
    if (!ChronoTimeBombItem.isBindableItem(item)) {
      return;
    }

    int level = getActiveLevel(p);
    if (level <= 0) {
      e.setCancelled(true);
      return;
    }

    long now = System.currentTimeMillis();
    long cooldown = cooldowns.getOrDefault(p.uuid(), 0L);
    if (cooldown > now) {
      e.setCancelled(true);
      if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
        ChronosSoundFX.playClockReject(this, p);
      }
      return;
    }

    long cooldownMillis = getCooldownMillis();
    cooldowns.put(p.uuid(), now + cooldownMillis);
    HudStatus.cooldown(p.uuid(), this, now, cooldownMillis);
    cooldownReadyNotify.put(p.uuid(), true);
    // Vanilla finishes the throw after this handler and would overwrite an
    // overlay pushed now with the item's group marker, so push on the next tick.
    AdaptApi.scheduler().runEntity(p, () -> {
      if (p.isOnline()) {
        ItemCooldowns.pushGroup(p, ChronoTimeBombItem.ITEM.id(),
            cooldowns.getOrDefault(p.uuid(), 0L) - System.currentTimeMillis());
      }
    }, 1);
    activeBombProjectiles.arm(potion.uuid(), p.uuid(), level, now);
    potion.setVelocity(p.eyeLocation().direction().multiply(getConfig().thrownVelocity));
    wakeRuntime();

    if (getConfig().playClockSounds && preferenceEnabled(p, CLOCK_SOUNDS)) {
      ChronosSoundFX.playTimeBombArm(this, p);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(LingeringPotionSplashEvent e) {
    ProjectileRef potion = e.potion();
    UUID projectileId = potion.uuid();
    ChronosArmedThrows.Armed armed = activeBombProjectiles.land(projectileId);
    boolean bindable = ChronoTimeBombItem.isBindableItem(e.item());

    if (!bindable && armed == null) {
      return;
    }

    if (e.cloud() != null) {
      e.cloud().remove();
    }

    if (armed == null) {
      return;
    }

    Loc deployCenter = potion.location().add(0, getConfig().fieldCenterYOffset, 0);
    PlayerRef owner = host().player(armed.owner());
    if (owner != null && !canInteract(owner, deployCenter)) {
      return;
    }

    deployField(armed.owner(), armed.level(), deployCenter);
  }

  private void deployField(UUID ownerId, int level, Loc center) {
    if (FieldPort.current().available() && ChronosTime.real()) {
      deployRealField(ownerId, level, center);
      return;
    }
    long now = System.currentTimeMillis();
    PlayerRef owner = host().player(ownerId);
    ChronosTimeInABottle.Extension extension = ChronosBottle.extension(this, owner, ChronosBottle.CostKind.BOMB);
    if (!ChronosBottle.payExtension(owner, ChronosBottle.CostKind.BOMB, extension)) {
      return;
    }
    if (extension.seconds > 0) {
      addStat(owner, "chronos.time-bottle.seconds-spent", extension.cost());
    }
    TemporalField field = new TemporalField(
        ownerId,
        center,
        getRadius(level),
        now + (getDurationTicks(level) * 50L) + extension.seconds * 1000L,
        level,
        now,
        now,
        now);
    field.clockSounds = preferenceEnabled(owner, CLOCK_SOUNDS);
    field.privateVisuals = preferenceEnabled(owner, PRIVATE_VISUALS);
    field.zone = openZone(ownerId, center, field.radius(), field.expiresAt());
    TemporalField replaced = addFieldBounded(field);
    if (replaced != null) {
      replaced.zone.end(now);
    }
    if (!Declarations.registered()) {
      field.rig = sandDome(field, now);
    }
    wakeRuntime();
    if (replaced != null) {
      emitFieldThaw(replaced, claimBudget(immediateFieldFxBudget, 25) == 25 ? 25 : 0);
    }

    if (getConfig().playClockSounds && field.clockSounds) {
      ChronosSoundFX.playTimeBombDetonate(this, owner, center);
    }

    double fieldRadius = field.radius();
    Loc detonateAt = center;
    Consumer<FxEmitter> burst = (FxEmitter emitter) -> fieldFx(field, emitter)
        .particle(Particles.ENCHANT, 10, 0, 0.3D, 0, fieldRadius * 0.3D, 0.12D);
    if (field.privateVisuals) {
      burst.accept(fx(detonateAt, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, null));
    } else {
      ChronosCues.functional(this, detonateAt, ChronosCues.TIME_BOMB,
          FxArgs.builder().number("radius", fieldRadius).build(), owner, burst);
    }
    if (owner != null) {
      xp(owner, center, getConfig().xpOnCast + (level * getConfig().xpPerLevel));
      detonated(owner, center);
    }
  }

  /** Hears every Time Bomb as it goes off, with its owner and centre; a later call with the same key replaces it. */
  public static void onDetonate(Id key, BiConsumer<PlayerRef, Loc> listener) {
    DETONATIONS.put(key, listener);
  }

  private static void detonated(PlayerRef owner, Loc center) {
    for (BiConsumer<PlayerRef, Loc> listener : DETONATIONS.values()) {
      try {
        listener.accept(owner, center);
      } catch (RuntimeException error) {
        AdaptApi.log().error("Time Bomb detonation listener failed", error);
      }
    }
  }

  /**
   * The dome where entities tick for real: whatever is inside gets zero ticks, so it stops mid-pose and resumes with its
   * own momentum when it leaves or the dome ends; players inside see the dome's fog.
   */
  private void deployRealField(UUID ownerId, int level, Loc center) {
    PlayerRef owner = host().player(ownerId);
    double radius = getRadius(level);
    ChronosTimeInABottle.Extension extension = ChronosBottle.extension(this, owner, ChronosBottle.CostKind.BOMB);
    int ticks = getDurationTicks(level) + extension.seconds * 20;
    long now = System.currentTimeMillis();
    long endsAt = now + ticks * 50L;
    ChronosFieldDamage.Zone zone = openZone(ownerId, center, radius, endsAt);
    FieldSpec.Builder spec = FieldSpec.builder(AdaptIds.EntityStyles.STASIS, radius)
        .shape(FieldSpec.Shape.SPHERE, radius)
        .lifetimeTicks(ticks)
        .tickScale(0D)
        .args(FxArgs.builder().number("radius", radius).integer("ticks", ticks).number("alpha", 0D).build())
        .onEnter((Field field, EntityRef entity) -> enterDome(ownerId, owner, entity, endsAt, zone))
        .onLeave((Field field, EntityRef entity) -> leaveDome(entity, zone));
    if (owner != null) {
      spec.owner(owner);
    }
    Optional<Field> opened = FieldPort.current().open(center, spec.build());
    if (opened.isEmpty() || !ChronosBottle.payExtension(owner, ChronosBottle.CostKind.BOMB, extension)) {
      opened.ifPresent(Field::close);
      zone.end(now);
      return;
    }
    if (extension.seconds > 0) {
      addStat(owner, "chronos.time-bottle.seconds-spent", extension.cost());
    }
    if (owner != null && getConfig().playClockSounds && preferenceEnabled(owner, CLOCK_SOUNDS)) {
      ChronosSoundFX.playTimeBombDetonate(this, owner, center);
    }
    ChronosCues.functional(this, center, ChronosCues.TIME_BOMB,
        FxArgs.builder().number("radius", radius).integer("ticks", ticks).build(), owner,
        (FxEmitter fallback) -> fallback
            .particle(Particles.FLASH, 1, 0, 0, 0, 0, 0)
            .particle(Particles.ENCHANT, 24, 0, 0.3D, 0, radius * 0.4D, 0.12D));
    FxArgs look = FxArgs.builder().number("radius", radius).build();
    AnchorPort.current().place(center, new AnchorSpec(FIELD_LOOKS, ownerId + ":" + System.nanoTime(),
        new FxCue(ChronosCues.TIME_BOMB_FIELD, look), Math.max(1, ticks - TemporalFragments.RELEASE), false));
    AdaptApi.scheduler().runAt(center, () -> ChronosCues.play(this, center, ChronosCues.TIME_BOMB_END, look,
        FxPriority.TRANSITION, FxKind.FUNCTIONAL, null, (FxEmitter none) -> {
        }), Math.max(1, ticks - TemporalFragments.RELEASE));
    if (owner != null) {
      xp(owner, center, getConfig().xpOnCast + (level * getConfig().xpPerLevel));
      detonated(owner, center);
    }
  }

  private void enterDome(UUID ownerId, @Nullable PlayerRef owner, EntityRef entity, long endsAt,
                         ChronosFieldDamage.Zone zone) {
    long now = System.currentTimeMillis();
    int remaining = (int) Math.max(1L, (endsAt - now) / 50L);
    if (entity instanceof PlayerRef player) {
      if (owner != null && !player.uuid().equals(ownerId) && !isProtectedFriendlyOwned(ownerId, player)
          && canPVP(owner, player.location())) {
        ChronosFieldDamage.enter(zone, player, now);
      }
      return;
    }
    if (entity.uuid().equals(ownerId) || entity instanceof LivingRef living
        && (owner == null || isProtectedFriendlyOwned(ownerId, living) || !canPVE(owner, living.location()))) {
      return;
    }
    if (entity instanceof LivingRef || entity instanceof ProjectileRef) {
      ChronosFieldDamage.enter(zone, entity, now);
    }
    ChronosTime.freeze(entity, remaining);
  }

  private void leaveDome(EntityRef entity, ChronosFieldDamage.Zone zone) {
    ChronosFieldDamage.leave(zone, entity, System.currentTimeMillis());
    if (entity instanceof PlayerRef) {
      return;
    }
    ChronosTime.release(entity);
  }

  private TemporalField addFieldBounded(TemporalField field) {
    int maximum = ChronosWorkBudget.bounded(getConfig().maxActiveFields, 1, HARD_MAX_ACTIVE_FIELDS);
    synchronized (fields) {
      TemporalField replaced = null;
      if (fields.size() >= maximum) {
        ArrayList<Long> expiries = new ArrayList<>(fields.size());
        for (TemporalField current : fields) {
          expiries.add(current.expiresAt());
        }
        int oldest = ChronosWorkBudget.oldestIndex(expiries);
        if (oldest >= 0) {
          replaced = fields.remove(oldest);
        }
      }
      fields.add(field);
      return replaced;
    }
  }

  private boolean freezeEntity(EntityRef entity, UUID fieldId) {
    if (entity instanceof PlayerRef) {
      return false;
    }

    UUID entityId = entity.uuid();
    FrozenEntityState state = frozenEntities.get(entityId);
    boolean created = false;
    if (state == null) {
      TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(entity);
      FrozenEntityState candidate = new FrozenEntityState(lease);
      FrozenEntityState existing = frozenEntities.putIfAbsent(entityId, candidate);
      if (existing != null) {
        TemporalFreezeRegistry.release(entity, lease, null);
      }
      state = existing == null ? candidate : existing;
      created = existing == null;
    }

    state.addField(fieldId);
    if (created) {
      stampFrozenEntity(entity, state);
      if (entity instanceof ProjectileRef) {
        entity.setVelocity(Vec3.ZERO);
        TemporalFreezeRegistry.settle(entity);
      }
    } else if (getConfig().accumulateFrozenImpulse) {
      state.captureImpulse(entity.velocity(), getConfig().frozenImpulseMinMagnitude, getConfig().frozenImpulseSampleCap);
    }
    maintainFrozenEntity(entity);
    return created;
  }

  private void stampFrozenEntity(EntityRef entity, FrozenEntityState state) {
    byte flags = 0;
    if (state.gravity()) {
      flags |= 1;
    }
    Boolean hadAi = state.hadAi();
    if (hadAi != null) {
      flags |= 2;
      if (hadAi) {
        flags |= 4;
      }
    }
    entity.data().set(frozenStampKey, flags);
  }

  private void restoreStrandedFrozenEntity(EntityRef entity) {
    if (entity instanceof PlayerRef || frozenEntities.containsKey(entity.uuid())) {
      return;
    }

    DataHolder container = entity.data();
    Byte flags = container.get(frozenStampKey);
    if (flags == null) {
      return;
    }

    container.remove(frozenStampKey);
    entity.setGravity((flags & 1) != 0);
    if (entity instanceof LivingRef living && (flags & 2) != 0) {
      living.setAi((flags & 4) != 0);
    }
    entity.setFallDistance(0);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    if (e.phase() != ChunkEntitiesEvent.Phase.LOAD) {
      return;
    }
    for (EntityRef entity : e.entities()) {
      restoreStrandedFrozenEntity(entity);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    UUID entityId = e.entity().uuid();
    if (frozenEntities.remove(entityId) != null) {
      TemporalFreezeRegistry.forget(entityId);
    }
    ChronosFieldDamage.forget(entityId);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    ChronosFieldDamage.handle(e);
  }

  private void sweepStrandedFrozenEntities() {
    if (AdaptApi.scheduler().isRegionized()) {
      return;
    }

    AdaptApi.scheduler().runGlobal(() -> {
      for (WorldRef world : host().worlds()) {
        for (EntityRef entity : world.entities()) {
          restoreStrandedFrozenEntity(entity);
        }
      }
    });
  }

  private void maintainFrozenEntity(EntityRef entity) {
    TemporalFreezeRegistry.hold(entity);
    entity.setFallDistance(0);
    if (entity instanceof LivingRef living) {
      living.setAi(false);
    }
  }

  private void freezePlayer(PlayerRef player, UUID fieldId) {
    UUID playerId = player.uuid();
    FrozenPlayerState state = frozenPlayers.get(playerId);
    if (state == null) {
      TemporalFreezeRegistry.Lease lease = TemporalFreezeRegistry.acquire(player);
      FrozenPlayerState candidate = new FrozenPlayerState(lease);
      FrozenPlayerState existing = frozenPlayers.putIfAbsent(playerId, candidate);
      if (existing != null) {
        TemporalFreezeRegistry.release(player, lease, null);
      }
      state = existing == null ? candidate : existing;
      if (existing == null) {
        stampFrozenPlayer(player, candidate);
      }
    }
    state.addField(fieldId);
    maintainFrozenPlayer(player);
  }

  private void stampFrozenPlayer(PlayerRef player, FrozenPlayerState state) {
    byte flags = 0;
    if (state.allowFlight()) {
      flags |= 1;
    }
    if (state.flying()) {
      flags |= 2;
    }
    if (state.gravity()) {
      flags |= 4;
    }
    player.data().set(frozenPlayerStampKey, flags);
  }

  private void restoreStrandedFrozenPlayer(PlayerRef player) {
    if (frozenPlayers.containsKey(player.uuid())) {
      return;
    }

    DataHolder container = player.data();
    Byte flags = container.get(frozenPlayerStampKey);
    if (flags == null) {
      return;
    }

    container.remove(frozenPlayerStampKey);
    player.setGravity((flags & 4) != 0);
    if ((flags & 1) != 0) {
      player.setAllowFlight(true);
      player.setFlying((flags & 2) != 0);
      return;
    }
    player.setFlying(false);
    player.setAllowFlight(false);
  }

  private void maintainFrozenPlayer(PlayerRef player) {
    if (!getConfig().freezePlayersInAir || player.isOnGround()) {
      return;
    }
    player.setFallDistance(0);
    TemporalFreezeRegistry.hold(player);
  }

  private void unfreezePlayer(PlayerRef player, FrozenPlayerState state) {
    FrozenPlayerState current = frozenPlayers.get(player.uuid());
    if (current == null || current == state) {
      player.data().remove(frozenPlayerStampKey);
    }
    TemporalFreezeRegistry.release(player, state.lease, null);
  }

  private void unfreezeEntity(EntityRef entity, FrozenEntityState state) {
    TemporalFreezeRegistry.release(entity, state.lease, state.buildReleaseVelocity(getConfig().frozenImpulseReleaseCap));
    FrozenEntityState current = frozenEntities.get(entity.uuid());
    if (current == null || current == state) {
      entity.data().remove(frozenStampKey);
    }
  }

  private void evaluateFieldEntity(TemporalField field, EntityRef entity, FieldPulseState pulse, long now) {
    if (!isFieldActive(field, now) || !entity.isValid() || entity.isDead()) {
      return;
    }

    Loc entityLocation = entity.location();
    if (!field.contains(entityLocation)) {
      return;
    }

    if (entity instanceof PlayerRef player && player.uuid().equals(field.owner())) {
      if (!masterworked(player)) {
        applyFieldDebuffs(player, getConfig().casterSlownessAmplifier);
      }
      return;
    }

    if (isProtectedFriendlyOwned(field.owner(), entity)) {
      return;
    }

    PlayerRef owner = host().player(field.owner());
    if (owner == null) {
      return;
    }

    Loc targetLocation = entityLocation;
    boolean playerTarget = entity instanceof PlayerRef;
    AdaptApi.scheduler().runEntity(owner, () -> {
      if (!owner.isOnline()) {
        return;
      }
      boolean allowed = playerTarget ? canPVP(owner, targetLocation) : canPVE(owner, targetLocation);
      if (allowed) {
        AdaptApi.scheduler().runEntity(entity, () -> applyFieldEntity(field, entity, field.owner(), pulse, System.currentTimeMillis()));
      }
    });
  }

  private void applyFieldEntity(TemporalField field, EntityRef entity, UUID ownerId, FieldPulseState pulse, long now) {
    if (!isFieldActive(field, now) || !entity.isValid() || entity.isDead() || !field.contains(entity.location())) {
      return;
    }

    if (entity instanceof LivingRef || entity instanceof ProjectileRef) {
      ChronosFieldDamage.seen(field.zone, entity, now);
    }
    if (entity instanceof PlayerRef player) {
      applyFieldDebuffs(player, getConfig().slownessAmplifier);
      freezePlayer(player, field.id());
      player.setVelocity(Vec3.ZERO);
      recordFieldImpact(ownerId, false, false, pulse.recordSlowed());
      return;
    }

    boolean newlyFrozen = freezeEntity(entity, field.id());
    if (!newlyFrozen) {
      return;
    }

    if (pulse.claimFxParticles(3) == 3) {
      cue(entity.location(), new FxCue(ChronosCues.TIME_BOMB, FxArgs.builder().number("radius", 0.5D).build()),
          FxPriority.COMBAT, FxKind.FUNCTIONAL, null,
          (FxEmitter cueFx) -> cueFx.particle(Particles.END_ROD, 2, 0, 0.15D, 0, 0.4D, 0));
    }
    recordFieldImpact(ownerId, true, entity instanceof ProjectileRef, pulse.recordSlowed());
  }

  private void applyFieldDebuffs(PlayerRef player, int slownessAmplifier) {
    int durationTicks = getConfig().effectRefreshTicks;
    if (durationTicks <= 0) {
      return;
    }

    AdaptAttributeService service = AdaptAttributeService.get();
    double slow = slowSpeedScalar(slownessAmplifier);
    if (slow < 0D) {
      service.applyTimed(player, getId().toString(), "slow", Attributes.MOVEMENT_SPEED,
          slow, AttributeOperation.ADD_MULTIPLIED_TOTAL, durationTicks);
    }

    int fatigueAmplifier = getConfig().fatigueAmplifier;
    double breakSlow = fatigueBreakScalar(fatigueAmplifier);
    if (breakSlow < 0D) {
      service.applyTimed(player, getId().toString(), "fatigue", Attributes.BLOCK_BREAK_SPEED,
          breakSlow, AttributeOperation.ADD_MULTIPLIED_TOTAL, durationTicks);
    }

    double recoverySlow = fatigueAttackScalar(fatigueAmplifier);
    if (recoverySlow < 0D) {
      service.applyTimed(player, getId().toString(), "recovery", Attributes.ATTACK_SPEED,
          recoverySlow, AttributeOperation.ADD_MULTIPLIED_TOTAL, durationTicks);
    }
  }

  static double slowSpeedScalar(int amplifier) {
    return -Math.min(1.0D, 0.15D * Math.max(0L, amplifier + 1L));
  }

  static double fatigueBreakScalar(int amplifier) {
    if (amplifier < 0) {
      return 0.0D;
    }
    return FATIGUE_DIG_FACTORS[Math.min(amplifier, 3)] - 1.0D;
  }

  static double fatigueAttackScalar(int amplifier) {
    return -Math.min(1.0D, 0.10D * Math.max(0L, amplifier + 1L));
  }

  private void recordFieldImpact(UUID ownerId, boolean newlyFrozen, boolean projectile, boolean crowdThreshold) {
    if (!newlyFrozen && !crowdThreshold) {
      return;
    }
    PlayerRef owner = host().player(ownerId);
    if (owner == null) {
      return;
    }

    AdaptApi.scheduler().runEntity(owner, () -> {
      if (!owner.isOnline()) {
        return;
      }
      PlayerProfile adaptPlayer = getPlayer(owner);
      if (adaptPlayer == null) {
        return;
      }
      if (newlyFrozen) {
        addStat(owner, "chronos.time-bomb.entities-slowed", 1);
        if (projectile) {
          addStat(owner, "chronos.time-bomb.projectiles-frozen", 1);
        }
      }
      if (crowdThreshold
          && AdaptApi.settings().advancements()
          && !adaptPlayer.isGranted(getId(), "challenge_chronos_bomb_crowd_8")) {
        adaptPlayer.grant(getId(), "challenge_chronos_bomb_crowd_8");
      }
    });
  }

  private boolean isFieldActive(TemporalField field, long now) {
    return field != null && field.expiresAt() > now && fields.contains(field);
  }

  private boolean isAuthorizedFieldAt(UUID fieldId, Loc location, long now) {
    for (TemporalField field : fields) {
      if (field.id().equals(fieldId) && field.expiresAt() > now && field.contains(location)) {
        return true;
      }
    }
    return false;
  }

  private FxEmitter fieldFx(TemporalField field, FxEmitter emitter) {
    return field.privateVisuals ? emitter.only(host().player(field.owner())) : emitter;
  }

  private void spawnFieldSphere(TemporalField field, int particleCount) {
    if (particleCount <= 0 || !field.center().world().isLoaded()) {
      return;
    }

    double radius = Math.max(0.1, field.radius());
    boolean domed = field.rig != null;
    if (!field.privateVisuals) {
      ChronosCues.play(this, field.center(), ChronosCues.FIELD_LATTICE, FxArgs.builder().number("radius", radius)
              .integer("points", particleCount).build(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, null,
          (FxEmitter lattice) -> {
            if (!domed) {
              latticePoints(lattice, radius, particleCount);
            }
          });
      return;
    }
    if (domed) {
      return;
    }
    latticePoints(fieldFx(field, fx(field.center(), FxPriority.AMBIENT, FxKind.FUNCTIONAL, null)), radius, particleCount);
  }

  /** The field's sand dome for players whose client does not draw it; null when it cannot be shown. */
  private @Nullable ChronosSandDome sandDome(TemporalField field, long now) {
    int lifetime = (int) Math.max(20L, (field.expiresAt() - now) / 50L) + 40;
    UUID ownerId = field.owner();
    Predicate<PlayerRef> audience = field.privateVisuals
        ? (PlayerRef viewer) -> viewer.uuid().equals(ownerId)
        : DisplayRig::fallbackViewer;
    return ChronosSandDome.open(this, field.center(), field.radius(), lifetime, audience);
  }

  /** Sample the same paused flight when the viewer cannot receive displays. */
  private static void latticePoints(FxEmitter lattice, double radius, int particleCount) {
    int pieces = Math.min(TemporalFragments.PARTS, particleCount);
    for (int i = 0; i < pieces; i++) {
      int part = i * TemporalFragments.PARTS / pieces;
      Vec3 point = TemporalFragments.pose(part, radius, TemporalFragments.LOCK, 0).translation();
      lattice.particle(Particles.dust(Rgb.of(TemporalFragments.tint(part)), 1.2F),
          1, point.x(), point.y(), point.z(), 0, 0);
    }
  }

  private void emitFieldThaw(TemporalField field) {
    emitFieldThaw(field, 25);
  }

  private void emitFieldThaw(TemporalField field, int particleBudget) {
    Loc center = field.center();
    ChronosSandDome rig = field.rig;
    field.rig = null;
    if (!center.world().isLoaded() || particleBudget <= 0) {
      if (rig != null && !AdaptApi.scheduler().runAt(center, () -> rig.collapse(TemporalFragments.RELEASE))) {
        rig.close();
      }
      return;
    }

    int portalParticles = Math.max(0, Math.min(8, particleBudget - 1));
    Consumer<FxEmitter> thaw = (FxEmitter emitter) -> fieldFx(field, emitter)
        .particle(Particles.PORTAL, portalParticles, 0, 0, 0, field.radius() * 0.3D, 0.6D)
        .sound(Sounds.BLOCK_BEACON_DEACTIVATE, 0.6F, 0.9F);
    boolean thawing = AdaptApi.scheduler().runAt(center, () -> {
      if (rig != null) {
        rig.collapse(TemporalFragments.RELEASE);
      }
      if (getConfig().playClockSounds && field.clockSounds) {
        ChronosSoundFX.playTimeFieldEnd(this, host().player(field.owner()), center);
      }
      if (field.privateVisuals) {
        thaw.accept(fx(center, FxPriority.TRANSITION, FxKind.FUNCTIONAL, null));
        return;
      }
      ChronosCues.play(this, center, ChronosCues.TIME_BOMB_END, FxArgs.builder().number("radius", field.radius()).build(),
          FxPriority.TRANSITION, FxKind.FUNCTIONAL, null, thaw);
    });
    if (!thawing && rig != null) {
      rig.close();
    }
  }

  @Override
  public void onTick() {
    if (startupSweepDone.compareAndSet(false, true)) {
      sweepStrandedFrozenEntities();
    }

    if (!hasRuntimeWork()) {
      setInterval(IDLE_TICK_INTERVAL_MILLIS);
      return;
    }

    long now = System.currentTimeMillis();
    immediateFieldFxBudget.set(Math.min(HARD_MAX_IMMEDIATE_FIELD_FX_PARTICLES,
        ChronosWorkBudget.bounded(getConfig().maxFieldFxParticlesPerTick,
            1, HARD_MAX_FIELD_FX_PARTICLES_PER_TICK)));
    cleanupBombProjectiles(now);
    notifyReadyCooldowns(now);

    int fieldFxBudget = ChronosWorkBudget.bounded(getConfig().maxFieldFxParticlesPerTick,
        1, HARD_MAX_FIELD_FX_PARTICLES_PER_TICK);
    fieldFxBudget = expireFields(now, fieldFxBudget);
    presentFields(now, fieldFxBudget);
    scheduleDueFieldScans(now);
    reconcileFrozenPlayers(now);
    reconcileFrozenEntities(now);
    cooldowns.entrySet().removeIf(entry -> entry.getValue() <= now);
    scheduleNextTick(now);
  }

  private void wakeRuntime() {
    setInterval(ACTIVE_TICK_INTERVAL_MILLIS);
    if (!isBursting()) {
      retick();
    }
  }

  private boolean hasRuntimeWork() {
    return !cooldowns.isEmpty()
        || !cooldownReadyNotify.isEmpty()
        || !fields.isEmpty()
        || !activeBombProjectiles.isEmpty()
        || !frozenEntities.isEmpty()
        || !frozenPlayers.isEmpty();
  }

  private void scheduleNextTick(long now) {
    boolean continuousWork = !fields.isEmpty() || !frozenEntities.isEmpty() || !frozenPlayers.isEmpty();
    long nextDeadline = Long.MAX_VALUE;
    for (long deadline : cooldowns.values()) {
      nextDeadline = Math.min(nextDeadline, deadline);
    }
    nextDeadline = Math.min(nextDeadline, activeBombProjectiles.nextExpiry());

    boolean unresolvedNotification = !cooldownReadyNotify.isEmpty() && cooldowns.isEmpty();
    setInterval(selectRuntimeInterval(now, continuousWork, nextDeadline, unresolvedNotification));
  }

  static long selectRuntimeInterval(
      long now,
      boolean continuousWork,
      long nextDeadline,
      boolean unresolvedNotification
  ) {
    if (continuousWork || unresolvedNotification || nextDeadline <= now) {
      return ACTIVE_TICK_INTERVAL_MILLIS;
    }
    if (nextDeadline == Long.MAX_VALUE) {
      return IDLE_TICK_INTERVAL_MILLIS;
    }
    return Math.max(ACTIVE_TICK_INTERVAL_MILLIS, nextDeadline - now);
  }

  private void notifyReadyCooldowns(long now) {
    for (UUID id : cooldownReadyNotify.keySet()) {
      if (cooldowns.getOrDefault(id, 0L) > now || cooldownReadyNotify.remove(id) == null) {
        continue;
      }
      PlayerRef player = host().player(id);
      if (player != null && getConfig().playClockSounds && preferenceEnabled(player, CLOCK_SOUNDS)) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (player.isOnline()) {
            ChronosSoundFX.playCooldownReady(this, player);
          }
        });
      }
    }
  }

  private int expireFields(long now, int particleBudget) {
    int remaining = particleBudget;
    for (TemporalField field : fields) {
      if (field.expiresAt() > now || !fields.remove(field)) {
        continue;
      }
      int thawParticles = Math.min(25, remaining);
      emitFieldThaw(field, thawParticles);
      remaining -= Math.max(0, thawParticles);
    }
    return remaining;
  }

  private void presentFields(long now, int particleBudget) {
    if (fields.isEmpty()) {
      return;
    }

    ArrayList<TemporalField> activeFields = new ArrayList<>(fields);
    int fieldCount = activeFields.size();
    if (fieldCount == 0) {
      return;
    }

    int perFieldParticles = ChronosWorkBudget.bounded(getConfig().maxFieldFxParticlesPerField,
        1, HARD_MAX_FIELD_FX_PARTICLES_PER_FIELD);
    int requestedSphereParticles = Math.min(
        ChronosWorkBudget.bounded(getConfig().fieldSphereParticleCount, 1, HARD_MAX_FIELD_FX_PARTICLES_PER_FIELD),
        ChronosWorkBudget.bounded(getConfig().maxFieldSphereParticlesPerField,
            1, HARD_MAX_FIELD_FX_PARTICLES_PER_FIELD));
    ChronosWorkBudget.Allocation allocation = ChronosWorkBudget.allocate(
        fieldCount, particleBudget, perFieldParticles, presentationRotation);
    presentationRotation = Math.floorMod(presentationRotation + 1, fieldCount);

    for (int i = 0; i < fieldCount; i++) {
      TemporalField field = activeFields.get(i);
      boolean visualDue = getConfig().showFieldSphere && now >= field.nextVisualAt();
      boolean soundDue = getConfig().playClockSounds && field.clockSounds && now >= field.nextTickSoundAt();
      if (!visualDue && !soundDue) {
        continue;
      }

      int visualParticles = visualDue ? Math.min(requestedSphereParticles, allocation.grant(i)) : 0;
      if (visualParticles > 0) {
        field.setNextVisualAt(now + Math.max(1L, getConfig().fieldSphereRefreshMillis));
        Loc center = field.center();
        AdaptApi.scheduler().runAt(center, () -> spawnFieldSphere(field, visualParticles));
      }

      if (soundDue) {
        float pitch = calculateFieldPitch(field, now);
        field.setNextTickSoundAt(now + calculateFieldSoundInterval(field, now));
        ChronosSoundFX.playTimeFieldTick(this, host().player(field.owner()), field.center(), pitch);
      }
    }
  }

  private float calculateFieldPitch(TemporalField field, long now) {
    double progress = calculateFieldProgress(field, now);
    double pitchCurve = Math.pow(progress, Math.max(0.1D, getConfig().fieldTickPitchCurveExponent));
    return (float) (getConfig().fieldTickPitchStart
        + ((getConfig().fieldTickPitchEnd - getConfig().fieldTickPitchStart) * pitchCurve));
  }

  private long calculateFieldSoundInterval(TemporalField field, long now) {
    double progress = calculateFieldProgress(field, now);
    double acceleration = Math.max(0D, Math.min(0.95D, getConfig().fieldTickAccelerationFactor));
    return (long) Math.max(getConfig().fieldTickMinIntervalMillis,
        getConfig().fieldTickSoundIntervalMillis * (1D - (progress * acceleration)));
  }

  private double calculateFieldProgress(TemporalField field, long now) {
    long totalDurationMillis = Math.max(50L, field.durationMillis);
    long remainingMillis = Math.max(0L, field.expiresAt() - now);
    return Math.max(0D, Math.min(1D, 1D - (remainingMillis / (double) totalDurationMillis)));
  }

  private void scheduleDueFieldScans(long now) {
    if (fields.isEmpty()) {
      return;
    }

    ArrayList<TemporalField> dueFields = new ArrayList<>();
    long interval = ChronosWorkBudget.bounded(getConfig().fieldScanIntervalMillis,
        MIN_FIELD_SCAN_INTERVAL_MILLIS, MAX_FIELD_SCAN_INTERVAL_MILLIS);
    for (TemporalField field : fields) {
      if (field.expiresAt() > now && now >= field.nextScanAt()) {
        field.setNextScanAt(now + interval);
        dueFields.add(field);
      }
    }
    int fieldCount = dueFields.size();
    if (fieldCount == 0) {
      return;
    }

    int regionGlobal = ChronosWorkBudget.bounded(getConfig().maxRegionScansPerCycle,
        1, HARD_MAX_REGION_SCANS_PER_CYCLE);
    int regionPerField = ChronosWorkBudget.bounded(getConfig().maxRegionScansPerField,
        1, HARD_MAX_REGION_SCANS_PER_FIELD);
    int entityGlobal = ChronosWorkBudget.bounded(getConfig().maxEntitiesPerScanCycle,
        1, HARD_MAX_ENTITIES_PER_SCAN_CYCLE);
    int entityPerField = ChronosWorkBudget.bounded(getConfig().maxEntitiesPerField,
        1, HARD_MAX_ENTITIES_PER_FIELD);
    int fxGlobal = ChronosWorkBudget.bounded(getConfig().maxFreezeFxParticlesPerScan,
        1, HARD_MAX_FREEZE_FX_PARTICLES_PER_SCAN);
    int fxPerField = ChronosWorkBudget.bounded(getConfig().maxFreezeFxParticlesPerField,
        1, HARD_MAX_FREEZE_FX_PARTICLES_PER_FIELD);
    ChronosWorkBudget.Allocation regions = ChronosWorkBudget.allocate(
        fieldCount, regionGlobal, regionPerField, fieldScanRotation);
    ChronosWorkBudget.Allocation entities = ChronosWorkBudget.allocate(
        fieldCount, entityGlobal, entityPerField, fieldScanRotation);
    ChronosWorkBudget.Allocation particles = ChronosWorkBudget.allocate(
        fieldCount, fxGlobal, fxPerField, fieldScanRotation);
    fieldScanRotation = Math.floorMod(fieldScanRotation + 1, fieldCount);

    for (int i = 0; i < fieldCount; i++) {
      TemporalField field = dueFields.get(i);
      int regionGrant = regions.grant(i);
      int entityGrant = entities.grant(i);
      if (regionGrant <= 0 || entityGrant <= 0) {
        continue;
      }
      FieldPulseState pulse = new FieldPulseState(entityGrant, particles.grant(i));
      scheduleFieldRegions(field, regionGrant, pulse, now);
    }
  }

  private void scheduleFieldRegions(TemporalField field, int regionGrant, FieldPulseState pulse, long now) {
    WorldRef world = field.center().world();
    if (!world.isLoaded()) {
      return;
    }

    int minChunkX = ((int) Math.floor(field.center().x() - field.radius())) >> 4;
    int maxChunkX = ((int) Math.floor(field.center().x() + field.radius())) >> 4;
    int minChunkZ = ((int) Math.floor(field.center().z() - field.radius())) >> 4;
    int maxChunkZ = ((int) Math.floor(field.center().z() + field.radius())) >> 4;
    int width = (maxChunkX - minChunkX) + 1;
    int depth = (maxChunkZ - minChunkZ) + 1;
    long regionCountLong = (long) width * depth;
    if (width <= 0 || depth <= 0 || regionCountLong <= 0L || regionCountLong > Integer.MAX_VALUE) {
      return;
    }

    int regionCount = (int) regionCountLong;
    int scanCount = Math.min(regionGrant, regionCount);
    int start = field.claimRegionStart(regionCount, scanCount);
    for (int i = 0; i < scanCount; i++) {
      int index = (start + i) % regionCount;
      int chunkX = minChunkX + (index % width);
      int chunkZ = minChunkZ + (index / width);
      Loc regionCenter = new Loc(world, (chunkX << 4) + 8, field.center().y(), (chunkZ << 4) + 8);
      AdaptApi.scheduler().runAt(regionCenter, () -> scanFieldRegion(field, world, chunkX, chunkZ, pulse, now));
    }
  }

  private void scanFieldRegion(TemporalField field, WorldRef world, int chunkX, int chunkZ,
                               FieldPulseState pulse, long now) {
    if (!isFieldActive(field, now)) {
      return;
    }

    if (!AdaptApi.scheduler().owns(world, chunkX, chunkZ) || !world.isChunkLoaded(chunkX, chunkZ)) {
      return;
    }

    List<EntityRef> chunkEntities = world.chunkEntities(chunkX, chunkZ);
    int entityLimit = ChronosWorkBudget.bounded(getConfig().maxEntitiesPerRegion,
        1, HARD_MAX_ENTITIES_PER_REGION);
    int scheduled = 0;
    for (EntityRef entity : chunkEntities) {
      if (!fieldCandidate(field, entity)) {
        continue;
      }
      if (scheduled >= entityLimit || !pulse.tryClaimEntity()) {
        break;
      }
      scheduled++;
      AdaptApi.scheduler().runEntity(entity, () -> evaluateFieldEntity(field, entity, pulse, System.currentTimeMillis()));
    }
  }

  /**
   * Whether the scan spends entity budget on {@code entity}. The fallback sand dome stands dozens of displays on the
   * centre; counting them used up the budget before the scan reached any mob.
   */
  private boolean fieldCandidate(TemporalField field, EntityRef entity) {
    return field.contains(entity.location())
        && (entity.uuid().equals(field.owner()) || !isProtectedFriendlyOwned(field.owner(), entity));
  }

  private void reconcileFrozenPlayers(long now) {
    int limit = Math.min(frozenPlayers.size(), ChronosWorkBudget.bounded(getConfig().maxFrozenPlayersPerTick,
        1, HARD_MAX_FROZEN_PLAYERS_PER_TICK));
    for (int processed = 0; processed < limit; processed++) {
      if (!frozenPlayerCursor.hasNext()) {
        frozenPlayerCursor = frozenPlayers.entrySet().iterator();
        if (!frozenPlayerCursor.hasNext()) {
          return;
        }
      }

      Map.Entry<UUID, FrozenPlayerState> entry = frozenPlayerCursor.next();
      UUID playerId = entry.getKey();
      FrozenPlayerState state = entry.getValue();
      PlayerRef player = host().player(playerId);
      if (player == null) {
        frozenPlayers.remove(playerId, state);
        continue;
      }
      AdaptApi.scheduler().runEntity(player, () -> reconcileFrozenPlayer(player, state, now));
    }
  }

  private void reconcileFrozenPlayer(PlayerRef player, FrozenPlayerState state, long now) {
    UUID playerId = player.uuid();
    if (frozenPlayers.get(playerId) != state) {
      return;
    }
    if (!player.isOnline() || player.isDead()) {
      frozenPlayers.remove(playerId, state);
      TemporalFreezeRegistry.forget(playerId);
      return;
    }

    Loc location = player.location();
    state.retainFields(fieldId -> isAuthorizedFieldAt(fieldId, location, now));
    if (state.hasFields()) {
      maintainFrozenPlayer(player);
      return;
    }
    unfreezePlayer(player, state);
    frozenPlayers.remove(playerId, state);
  }

  private void reconcileFrozenEntities(long now) {
    int limit = Math.min(frozenEntities.size(), ChronosWorkBudget.bounded(getConfig().maxFrozenEntitiesPerTick,
        1, HARD_MAX_FROZEN_ENTITIES_PER_TICK));
    for (int processed = 0; processed < limit; processed++) {
      if (!frozenEntityCursor.hasNext()) {
        frozenEntityCursor = frozenEntities.entrySet().iterator();
        if (!frozenEntityCursor.hasNext()) {
          return;
        }
      }

      Map.Entry<UUID, FrozenEntityState> entry = frozenEntityCursor.next();
      UUID entityId = entry.getKey();
      FrozenEntityState state = entry.getValue();
      EntityRef entity = host().entity(entityId);
      if (entity == null) {
        continue;
      }
      AdaptApi.scheduler().runEntity(entity, () -> reconcileFrozenEntity(entity, state, now));
    }
  }

  private void reconcileFrozenEntity(EntityRef entity, FrozenEntityState state, long now) {
    UUID entityId = entity.uuid();
    if (frozenEntities.get(entityId) != state) {
      return;
    }
    if (entity.isDead() || !entity.isValid()) {
      frozenEntities.remove(entityId, state);
      TemporalFreezeRegistry.forget(entityId);
      return;
    }

    Loc location = entity.location();
    state.retainFields(fieldId -> isAuthorizedFieldAt(fieldId, location, now));
    if (state.hasFields()) {
      if (getConfig().accumulateFrozenImpulse) {
        state.captureImpulse(entity.velocity(), getConfig().frozenImpulseMinMagnitude,
            getConfig().frozenImpulseSampleCap);
      }
      maintainFrozenEntity(entity);
      return;
    }
    unfreezeEntity(entity, state);
    frozenEntities.remove(entityId, state);
  }

  private void cleanupBombProjectiles(long now) {
    activeBombProjectiles.expire(now);
  }

  private static PlatformHost host() {
    return AdaptApi.platform().host();
  }

  private int claimBudget(AtomicInteger budget, int requested) {
    int current = budget.get();
    while (current >= requested) {
      if (budget.compareAndSet(current, current - requested)) {
        return requested;
      }
      current = budget.get();
    }
    return 0;
  }

  @ConfigDescription("Throw a crafted chrono bomb that creates a temporal field, slowing entities and freezing projectiles.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Play Clock Sounds for the Chronos Time Bomb adaptation.", impact = "True enables this behavior and false disables it.")
    boolean playClockSounds = true;
    @ConfigDoc(value = "Base temporal-field radius in blocks.", impact = "Level scaling can expand the field up to the hard 16-block radius limit.")
    double baseRadius = 6;
    @ConfigDoc(value = "Additional temporal-field radius per adaptation level.", impact = "Higher values reach the hard 16-block radius limit sooner.")
    double radiusPerLevel = 1.5;
    @ConfigDoc(value = "Controls Base Duration Ticks for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int baseDurationTicks = 60;
    @ConfigDoc(value = "Controls Duration Per Level Ticks for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int durationPerLevelTicks = 25;
    @ConfigDoc(value = "Controls Cooldown Millis for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long cooldownMillis = 15000;
    @ConfigDoc(value = "Controls Field Center YOffset for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fieldCenterYOffset = 1.25;
    @ConfigDoc(value = "Controls Slowness Amplifier for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int slownessAmplifier = 2;
    @ConfigDoc(value = "Controls Caster Slowness Amplifier for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int casterSlownessAmplifier = 1;
    @ConfigDoc(value = "Controls Fatigue Amplifier for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int fatigueAmplifier = 1;
    @ConfigDoc(value = "Controls Freeze Players In Air for the Chronos Time Bomb adaptation.", impact = "True enables this behavior and false disables it.")
    boolean freezePlayersInAir = true;
    @ConfigDoc(value = "Controls Accumulate Frozen Impulse for the Chronos Time Bomb adaptation.", impact = "True enables this behavior and false disables it.")
    boolean accumulateFrozenImpulse = true;
    @ConfigDoc(value = "Controls Frozen Impulse Min Magnitude for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double frozenImpulseMinMagnitude = 0.03;
    @ConfigDoc(value = "Controls Frozen Impulse Sample Cap for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double frozenImpulseSampleCap = 2.8;
    @ConfigDoc(value = "Controls Frozen Impulse Release Cap for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double frozenImpulseReleaseCap = 7.5;
    @ConfigDoc(value = "Controls Effect Refresh Ticks for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int effectRefreshTicks = 24;
    @ConfigDoc(value = "Controls Show Field Sphere for the Chronos Time Bomb adaptation.", impact = "True enables this behavior and false disables it.")
    boolean showFieldSphere = true;
    @ConfigDoc(value = "Controls Field Sphere Particle Count for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int fieldSphereParticleCount = 280;
    @ConfigDoc(value = "Controls Field Sphere Refresh Millis for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long fieldSphereRefreshMillis = 100;
    @ConfigDoc(value = "Controls Field Tick Sound Interval Millis for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int fieldTickSoundIntervalMillis = 325;
    @ConfigDoc(value = "Controls Field Tick Min Interval Millis for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    int fieldTickMinIntervalMillis = 70;
    @ConfigDoc(value = "Controls Field Tick Pitch Start for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fieldTickPitchStart = 0.42;
    @ConfigDoc(value = "Controls Field Tick Pitch End for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fieldTickPitchEnd = 1.96;
    @ConfigDoc(value = "Controls Field Tick Pitch Curve Exponent for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fieldTickPitchCurveExponent = 3.75;
    @ConfigDoc(value = "Controls Field Tick Acceleration Factor for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double fieldTickAccelerationFactor = 0.82;
    @ConfigDoc(value = "Maximum concurrent temporal fields processed by this server.", impact = "Bounds active field state and replaces the field nearest expiry when full.")
    int maxActiveFields = 32;
    @ConfigDoc(value = "Interval between temporal field entity scans.", impact = "Values are constrained to 200-250 milliseconds to preserve feel while bounding scan frequency.")
    long fieldScanIntervalMillis = 250;
    @ConfigDoc(value = "Maximum loaded-region scans shared by all temporal fields per scan cycle.", impact = "Bounds region scheduler and chunk-query work.")
    int maxRegionScansPerCycle = 64;
    @ConfigDoc(value = "Maximum loaded-region scans assigned to one temporal field per scan cycle.", impact = "Prevents one large field from monopolizing scan work.")
    int maxRegionScansPerField = 8;
    @ConfigDoc(value = "Maximum entities scheduled for temporal field evaluation per scan cycle.", impact = "Bounds aggregate entity scheduler work.")
    int maxEntitiesPerScanCycle = 512;
    @ConfigDoc(value = "Maximum entities assigned to one temporal field per scan cycle.", impact = "Shares entity work fairly across concurrent fields.")
    int maxEntitiesPerField = 64;
    @ConfigDoc(value = "Maximum entities read from one owned loaded region during a field scan.", impact = "Bounds burst work in entity-dense chunks.")
    int maxEntitiesPerRegion = 64;
    @ConfigDoc(value = "Maximum frozen non-player entities reconciled per tick.", impact = "Bounds retained-state checks and release work.")
    int maxFrozenEntitiesPerTick = 256;
    @ConfigDoc(value = "Maximum frozen players reconciled per tick.", impact = "Bounds player-owned retained-state checks and release work.")
    int maxFrozenPlayersPerTick = 128;
    @ConfigDoc(value = "Maximum field presentation particles shared by all temporal fields per tick.", impact = "Bounds aggregate field and thaw visual effects.")
    int maxFieldFxParticlesPerTick = 512;
    @ConfigDoc(value = "Maximum field presentation particles assigned to one temporal field per tick.", impact = "Prevents one field from monopolizing visual effects.")
    int maxFieldFxParticlesPerField = 48;
    @ConfigDoc(value = "Maximum grains emitted by one field refresh.", impact = "Bounds the visible lattice while retaining full field scale.")
    int maxFieldSphereParticlesPerField = 36;
    @ConfigDoc(value = "Maximum freeze-impact particles shared by all temporal fields per scan cycle.", impact = "Bounds combat visual effect work.")
    int maxFreezeFxParticlesPerScan = 256;
    @ConfigDoc(value = "Maximum freeze-impact particles assigned to one temporal field per scan cycle.", impact = "Shares combat visual effects fairly across fields.")
    int maxFreezeFxParticlesPerField = 24;
    @ConfigDoc(value = "Controls Xp On Cast for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpOnCast = 28;
    @ConfigDoc(value = "Controls Xp Per Level for the Chronos Time Bomb adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerLevel = 3;

    @ConfigDoc(value = "Speed in blocks per tick a bomb leaves the hand at; 1.5 is a snowball's.", impact = "Higher values throw the bomb further.")
    double thrownVelocity = 1.5;
    @ConfigDoc(value = "Extra damage enemies inside the field take from every source, as a fraction; overlapping fields do not stack.", impact = "0.25 means +25%; 0 turns it off.")
    double damageTakenBonus = 0.25;
    @ConfigDoc(value = "Extra damage a projectile deals to an enemy of the thrower once it has been inside the field, as a fraction; applies to its first hit.", impact = "0.25 means +25%; 0 turns it off.")
    double projectileDamageBonus = 0.25;
    @ConfigDoc(value = "Ticks enemies keep the damage taken bonus after the field ends or they leave it.", impact = "Higher values leave a longer window to follow up.")
    int lingerTicks = 30;

    public Config() {
      baseCost = 5;
      costFactor = 0.6;
      initialCost = 3;
    }
  }

  private static final class TemporalField {
    private final UUID id;
    private final UUID owner;
    private boolean clockSounds = true;
    private boolean privateVisuals;
    private volatile ChronosSandDome rig;
    private volatile ChronosFieldDamage.Zone zone;
    private final Loc center;
    private final double radius;
    private final long expiresAt;
    private final long durationMillis;
    private final int level;
    private volatile long nextScanAt;
    private volatile long nextTickSoundAt;
    private volatile long nextVisualAt;
    private int regionCursor;

    private TemporalField(UUID owner, Loc center, double radius, long expiresAt, int level,
                          long nextScanAt, long nextTickSoundAt, long nextVisualAt) {
      this.id = UUID.randomUUID();
      this.owner = owner;
      this.center = center;
      this.radius = radius;
      this.expiresAt = expiresAt;
      this.durationMillis = expiresAt - nextScanAt;
      this.level = level;
      this.nextScanAt = nextScanAt;
      this.nextTickSoundAt = nextTickSoundAt;
      this.nextVisualAt = nextVisualAt;
    }

    private UUID id() {
      return id;
    }

    private UUID owner() {
      return owner;
    }

    private Loc center() {
      return center;
    }

    private double radius() {
      return radius;
    }

    private long expiresAt() {
      return expiresAt;
    }

    private int level() {
      return level;
    }

    private long nextScanAt() {
      return nextScanAt;
    }

    private void setNextScanAt(long nextScanAt) {
      this.nextScanAt = nextScanAt;
    }

    private long nextTickSoundAt() {
      return nextTickSoundAt;
    }

    private void setNextTickSoundAt(long nextTickSoundAt) {
      this.nextTickSoundAt = nextTickSoundAt;
    }

    private long nextVisualAt() {
      return nextVisualAt;
    }

    private void setNextVisualAt(long nextVisualAt) {
      this.nextVisualAt = nextVisualAt;
    }

    private boolean contains(Loc location) {
      return location != null
          && center.world().isLoaded()
          && center.sameWorld(location)
          && center.distanceSquared(location) <= radius * radius;
    }

    private synchronized int claimRegionStart(int regionCount, int scanCount) {
      if (regionCount <= 0) {
        return 0;
      }
      int start = Math.floorMod(regionCursor, regionCount);
      regionCursor = (start + Math.max(0, scanCount)) % regionCount;
      return start;
    }
  }

  private static final class FrozenEntityState {
    private final TemporalFreezeRegistry.Lease lease;
    private final Vec3 originalVelocity;
    private final boolean gravity;
    private final Boolean hadAi;
    private final Set<UUID> fieldIds;
    private Vec3 impulseDirectionAccumulator;
    private double impulseMagnitudeAccumulator;
    private int impulseSamples;

    private FrozenEntityState(TemporalFreezeRegistry.Lease lease) {
      this.lease = lease;
      this.originalVelocity = lease.snapshot().velocity();
      this.gravity = lease.snapshot().gravity();
      this.hadAi = lease.snapshot().hadAi();
      this.impulseDirectionAccumulator = Vec3.ZERO;
      this.fieldIds = ConcurrentHashMap.newKeySet();
      this.impulseMagnitudeAccumulator = 0D;
      this.impulseSamples = 0;
    }

    private boolean gravity() {
      return gravity;
    }

    private Boolean hadAi() {
      return hadAi;
    }

    private void addField(UUID fieldId) {
      fieldIds.add(fieldId);
    }

    private void retainFields(Predicate<UUID> retain) {
      for (UUID fieldId : fieldIds) {
        if (!retain.test(fieldId)) {
          fieldIds.remove(fieldId);
        }
      }
    }

    private boolean hasFields() {
      return !fieldIds.isEmpty();
    }

    private void captureImpulse(Vec3 currentVelocity, double minMagnitude, double sampleCap) {
      if (currentVelocity == null) {
        return;
      }

      Vec3 sample = currentVelocity;
      double magnitude = sample.length();
      if (magnitude < Math.max(0D, minMagnitude)) {
        return;
      }

      if (sampleCap > 0D && magnitude > sampleCap) {
        sample = sample.normalize().multiply(sampleCap);
        magnitude = sampleCap;
      }

      if (magnitude <= 0D) {
        return;
      }

      impulseDirectionAccumulator = impulseDirectionAccumulator.add(sample);
      impulseMagnitudeAccumulator += magnitude;
      impulseSamples++;
    }

    private Vec3 buildReleaseVelocity(double releaseCap) {
      Vec3 release = originalVelocity;
      if (impulseSamples <= 0
          || impulseMagnitudeAccumulator <= 0D
          || impulseDirectionAccumulator.lengthSquared() <= 1.0E-6D) {
        return release;
      }

      double magnitude = impulseMagnitudeAccumulator;
      if (releaseCap > 0D) {
        magnitude = Math.min(magnitude, releaseCap);
      }

      Vec3 direction = impulseDirectionAccumulator.normalize();
      return release.add(direction.multiply(magnitude));
    }
  }

  private static final class FrozenPlayerState {
    private final TemporalFreezeRegistry.Lease lease;
    private final boolean allowFlight;
    private final boolean flying;
    private final boolean gravity;
    private final Set<UUID> fieldIds;

    private FrozenPlayerState(TemporalFreezeRegistry.Lease lease) {
      this.lease = lease;
      this.allowFlight = lease.snapshot().flight().allowFlight();
      this.flying = lease.snapshot().flight().flying();
      this.gravity = lease.snapshot().gravity();
      this.fieldIds = ConcurrentHashMap.newKeySet();
    }

    private boolean allowFlight() {
      return allowFlight;
    }

    private boolean flying() {
      return flying;
    }

    private boolean gravity() {
      return gravity;
    }

    private void addField(UUID fieldId) {
      fieldIds.add(fieldId);
    }

    private void retainFields(Predicate<UUID> retain) {
      for (UUID fieldId : fieldIds) {
        if (!retain.test(fieldId)) {
          fieldIds.remove(fieldId);
        }
      }
    }

    private boolean hasFields() {
      return !fieldIds.isEmpty();
    }
  }

  private static final class FieldPulseState {
    private final AtomicInteger remainingEntities;
    private final AtomicInteger remainingFxParticles;
    private final AtomicInteger slowedEntities;
    private final AtomicBoolean crowdAwarded;

    private FieldPulseState(int entityBudget, int fxParticleBudget) {
      this.remainingEntities = new AtomicInteger(Math.max(0, entityBudget));
      this.remainingFxParticles = new AtomicInteger(Math.max(0, fxParticleBudget));
      this.slowedEntities = new AtomicInteger();
      this.crowdAwarded = new AtomicBoolean();
    }

    private boolean tryClaimEntity() {
      int current = remainingEntities.get();
      while (current > 0) {
        if (remainingEntities.compareAndSet(current, current - 1)) {
          return true;
        }
        current = remainingEntities.get();
      }
      return false;
    }

    private int claimFxParticles(int requested) {
      if (requested <= 0) {
        return 0;
      }
      int current = remainingFxParticles.get();
      while (current >= requested) {
        if (remainingFxParticles.compareAndSet(current, current - requested)) {
          return requested;
        }
        current = remainingFxParticles.get();
      }
      return 0;
    }

    private boolean recordSlowed() {
      return slowedEntities.incrementAndGet() >= 8 && crowdAwarded.compareAndSet(false, true);
    }
  }
}
