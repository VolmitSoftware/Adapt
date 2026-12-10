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

package art.arcane.adapt.content.adaptation.stealth;

import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.MinionKind;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyHit;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.AdaptationDamageTargets;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.service.ServiceRegistration;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ArmorStandStyle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.viewer.VirtualPlayer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

public class StealthShadowDecoy extends SimpleAdaptation<StealthShadowDecoy.Config> {
  public static final Id ID = Id.adapt("stealth/shadow_decoy");
  public static final PlayerPreference<Gesture> GESTURE = PlayerPreference.of("gesture", Gesture.class, Gesture.RELEASE, List.of(
          new PlayerPreference.Choice<>(Gesture.RELEASE, Text.key("adapt.stealthshadowdecoy.preferences.preference_gesture_release"), Id.minecraft("leather_boots"), 1),
          new PlayerPreference.Choice<>(Gesture.DOUBLE, Text.key("adapt.stealthshadowdecoy.preferences.preference_gesture_double"), Id.minecraft("rabbit_foot"), 1),
          new PlayerPreference.Choice<>(Gesture.ARMED_RELEASE, Text.key("adapt.stealthshadowdecoy.preferences.preference_gesture_armed_release"), Id.minecraft("shield"), 1))).labelled(Text.key("adapt.stealthshadowdecoy.preferences.preference_gesture"));
  private static final double REGISTERED_WANDER = 1.5D;
  private static final Id WARDEN = Id.minecraft("warden");
  static final long MIN_TRAIL_INTERVAL_MILLIS = 400L;
  static final int MAX_TRAIL_PARTICLES = 1;
  public static final MinionKind MINION_KIND = new DecoyMinionKind();
  private final ServiceRegistration minionKind = Minions.register(MINION_KIND);

  private final Map<UUID, Long> lastGesturePress = playerState();
  private final Map<UUID, Boolean> armedRelease = playerState();
  private final Map<UUID, Long> gestureSpawnEvents = playerState();
  private Subscription decoyKey = Subscription.NONE;
  private static final DataKey<String> DECOY_OWNER_KEY = DataKey.adapt("shadow_decoy_owner", DataCodecs.STRING);
  private static final EquipmentSlot[] BODY_SLOTS = {
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND
  };

  private final Cooldowns decoyCooldowns = cooldowns();
  private final StealthSmoke dissolveSmoke = new StealthSmoke(this, this::dissolveSmokeFx);
  private final Map<UUID, DecoySession> activeDecoys = new ConcurrentHashMap<>();
  private final Map<UUID, UUID> anchorOwners = new ConcurrentHashMap<>();
  /** The capstone's earlier decoys of each owner, oldest first; the newest stays in {@link #activeDecoys}. */
  private final Map<UUID, List<DecoySession>> heldDecoys = new ConcurrentHashMap<>();
  private final Map<UUID, Integer> swapTurns = new ConcurrentHashMap<>();

  public static StealthShadowDecoy of(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof StealthShadowDecoy found) {
        return found;
      }
    }
    return null;
  }

  public StealthShadowDecoy() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("player_head"));
    setInterval(5);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("armor_stand"))
        .key("challenge_stealth_decoy_100")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("armor_stand"))
        .key("challenge_stealth_decoy_distract_500")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_stealth_decoy_100", "stealth.shadow-decoy.decoys-spawned", 100, 300);
    registerMilestone("challenge_stealth_decoy_distract_500", "stealth.shadow-decoy.mobs-distracted", 500, 1000);
  }

  public static boolean isDecoy(EntityRef target) {
    if (target == null) {
      return false;
    }
    if (target.has(EntityTrait.ARMOR_STAND) && target.data().has(DECOY_OWNER_KEY)) {
      return true;
    }
    return DecoyPort.current().of(target).isPresent();
  }

  public EntityRef activeDecoyAnchor(UUID ownerId) {
    if (ownerId == null) {
      return null;
    }

    DecoySession state = activeDecoys.get(ownerId);
    if (!isActive(state, System.currentTimeMillis())) {
      return null;
    }

    return state.anchor;
  }

  public boolean hasActiveDecoy(UUID ownerId) {
    return ownerId != null && isActive(activeDecoys.get(ownerId), System.currentTimeMillis());
  }

  /**
   * Where Decoy Swap takes the owner: the standing decoy, or with the capstone each standing decoy in turn, oldest
   * first. Null when none stands.
   */
  public EntityRef swapAnchor(UUID ownerId) {
    List<DecoySession> held = heldDecoys.get(ownerId);
    if (held == null || held.isEmpty()) {
      return activeDecoyAnchor(ownerId);
    }
    long now = System.currentTimeMillis();
    List<DecoySession> standing = new ArrayList<>();
    for (DecoySession state : held) {
      if (isActive(state, now)) {
        standing.add(state);
      }
    }
    DecoySession current = activeDecoys.get(ownerId);
    if (isActive(current, now)) {
      standing.add(current);
    }
    if (standing.isEmpty()) {
      return null;
    }
    int turn = swapTurns.merge(ownerId, 1, Integer::sum) - 1;
    return standing.get(turn % standing.size()).anchor;
  }

  static boolean isActive(DecoySession state, long now) {
    return state != null
        && state.active.get()
        && state.anchor != null
        && state.expiresAt > now;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return BindingRoute.preferences(List.of(CommonPreferences.ENABLED, GESTURE), GESTURE);
  }

  @Override
  public void onPlayerPreferencesChanged(PlayerProfile player) {
    PlayerRef p = player.player();
    lastGesturePress.remove(p.uuid());
    armedRelease.remove(p.uuid());
    gestureSpawnEvents.remove(p.uuid());
    if (!isPlayerEnabled(p)) {
      terminateAll(p.uuid(), true);
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getDecoyTicks(level) * 50D, 1), 1);
    statLore(v, Format.f(getDecoyRadius(level), 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getCooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    terminateAll(e.player().uuid(), false);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    UUID ownerId = anchorOwners.get(e.entity().uuid());
    if (ownerId == null || registeredDecoy(ownerId)) {
      return;
    }

    e.setCancelled(true);
    if (!(e instanceof EntityDamageByEntityEvent hit)
        || !e.entity().has(EntityTrait.ARMOR_STAND)
        || !(hit.damager() instanceof LivingRef attacker)) {
      return;
    }

    DecoySession state = sessionOf(e.entity().uuid());
    if (state == null) {
      return;
    }

    reactToDecoyHit(state, e.entity(), attacker.location());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerAnimationEvent e) {
    PlayerRef attacker = e.player();
    if (activeDecoys.isEmpty()) {
      return;
    }

    Loc eye = attacker.eyeLocation();
    EntityRef hit = attacker.world().rayTraceEntity(
        eye.position(),
        eye.direction(),
        Math.max(1.0, getConfig().decoySwingDetectionReach),
        0.0D,
        entity -> anchorOwners.containsKey(entity.uuid())
    );

    if (hit == null || !hit.has(EntityTrait.ARMOR_STAND)) {
      return;
    }

    UUID ownerId = anchorOwners.get(hit.uuid());
    if (ownerId == null || registeredDecoy(ownerId)) {
      return;
    }

    DecoySession state = sessionOf(hit.uuid());
    if (state == null) {
      return;
    }

    Loc source = attacker.location();
    AdaptApi.scheduler().runEntity(hit, () -> reactToDecoyHit(state, hit, source));
  }

  private void reactToDecoyHit(DecoySession state, EntityRef stand, Loc source) {
    if (!state.active.get()) {
      return;
    }
    if (state.packetDecoy != null) {
      state.packetDecoy.hitFrom(source);
    }

    Vec3 push = stand.location().position().subtract(source.position()).withY(0);
    if (push.lengthSquared() < 1.0E-6) {
      Vec3 sourceHorizontal = source.direction().withY(0);
      push = sourceHorizontal.lengthSquared() < 1.0E-6 ? new Vec3(0, 0, 1) : sourceHorizontal.multiply(-1);
    }

    push = push.normalize().multiply(Math.max(0, getConfig().decoyHitKnockback)).withY(Math.max(0, getConfig().decoyHitLift));
    if (state.registered == null) {
      stand.setVelocity(push);
    }
    cue(stand.location().add(0, 1.2D, 0), new FxCue(StealthDeclarations.cue("decoy_flinch"), FxArgs.builder()
            .vector("direction", push).build()), FxPriority.COMBAT, FxKind.AESTHETIC, state.owner, (FxEmitter fx) -> fx
        .burst(Particles.SMOKE, 6, 0.25D)
        .burst(Particles.CRIT, 3, 0.2D)
        .chord(Sounds.ENTITY_PLAYER_HURT, 0.6F, 1.2F, Sounds.BLOCK_SCULK_SENSOR_CLICKING, 0.3F, 1.4F));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (!BindingRoute.vanilla(p, StealthDeclarations.SHADOW_DECOY)) {
      return;
    }
    Gesture gesture = BindingRoute.input(this, p, GESTURE);
    if (gesture == Gesture.DOUBLE) {
      if (!e.isSneaking() || reservingSwap(p) != null) {
        return;
      }
      long now = System.currentTimeMillis();
      Long last = lastGesturePress.put(p.uuid(), now);
      if (last == null || now - last > 350L) {
        return;
      }
      lastGesturePress.remove(p.uuid());
    } else {
      if (e.isSneaking()) {
        return;
      }
      if (gesture == Gesture.ARMED_RELEASE && armedRelease.remove(p.uuid()) == null) {
        return;
      }
      StealthDecoySwap swap = reservingSwap(p);
      if (swap != null) {
        leaveDecoyUnlessSwapped(p, swap);
        return;
      }
    }

    if (gesture == Gesture.DOUBLE && getActiveLevel(p) > 0
        && decoyCooldowns.isReady(p.uuid(), getCooldownMillis(getActiveLevel(p)))) {
      gestureSpawnEvents.put(p.uuid(), e.dispatchId());
    }
    leaveDecoy(p, p.location());
  }

  /**
   * Decides a release while Decoy Swap acts on a double press: the release that ends Swap's second press stays Swap's,
   * any other casts at the release spot once Swap's window has closed without a second press.
   */
  private void leaveDecoyUnlessSwapped(PlayerRef p, StealthDecoySwap swap) {
    Long press = swap.unpairedPress(p);
    if (press == null) {
      return;
    }
    Loc at = p.location();
    long waitMillis = press + swap.doubleTapWindowMillis() - System.currentTimeMillis();
    int waitTicks = (int) Math.max(1L, (waitMillis + 49L) / 50L);
    AdaptApi.scheduler().runEntity(p, () -> {
      if (press.equals(swap.unpairedPress(p))) {
        leaveDecoy(p, at);
      }
    }, waitTicks);
  }

  private void leaveDecoy(PlayerRef p, Loc at) {
    if (placeDecoy(p, at)) {
      xp(p, getConfig().xpOnDecoy);
      addStat(p, "stealth.shadow-decoy.decoys-spawned", 1);
    }
  }

  /** Leaves the player's decoy at {@code at} when Shadow Decoy is learned and off cooldown; true when it did. */
  boolean placeDecoy(PlayerRef p, Loc at) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }

    UUID id = p.uuid();
    long cooldownMillis = getCooldownMillis(level);
    if (!decoyCooldowns.isReady(id, cooldownMillis)) {
      return false;
    }

    spawnDecoy(this, p, at, getDecoyTicks(level), getDecoyRadius(level),
        (PlayerRef owner) -> addStat(owner, "stealth.shadow-decoy.mobs-distracted", 1));
    decoyCooldowns.mark(id, cooldownMillis);
    return true;
  }

  public boolean spawnedOn(PlayerToggleSneakEvent event) {
    Long spawnedOn = gestureSpawnEvents.get(event.player().uuid());
    return spawnedOn != null && spawnedOn == event.dispatchId();
  }

  /** Decoy Swap while it acts on the player's double sneak press over a standing decoy; else null. */
  private StealthDecoySwap reservingSwap(PlayerRef player) {
    for (Adaptation<?> candidate : getSkill().getAdaptations()) {
      if (candidate instanceof StealthDecoySwap swap && swap.reservesDoubleSneak(player)) {
        return swap;
      }
    }
    return null;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if (e.hand() == Hand.MAIN_HAND && e.action() == InteractAction.RIGHT_CLICK_AIR
        && p.isSneaking() && p.inventory().mainHand().type().isAir()
        && BindingRoute.input(this, p, GESTURE) == Gesture.ARMED_RELEASE && hasActiveAdaptation(p)
        && BindingRoute.vanilla(p, StealthDeclarations.SHADOW_DECOY)) {
      armedRelease.put(p.uuid(), true);
    }
  }

  /**
   * Spawns a decoy for {@code owner} that lasts {@code durationTicks} and pulls aggro within {@code radius}, replacing
   * any decoy they had. {@code source} owns its duration glyph and decides whether the owner still wants it;
   * {@code onDistract} runs on the owner's thread for each mob it newly distracts. Returns its anchor, or null.
   */
  public EntityRef spawnDecoy(Adaptation<?> source, PlayerRef owner, int durationTicks, double radius,
                              Consumer<PlayerRef> onDistract) {
    return spawnDecoy(source, owner, owner.location(), durationTicks, radius, onDistract);
  }

  /** As {@link #spawnDecoy(Adaptation, PlayerRef, int, double, Consumer)}, standing at {@code at}. */
  public EntityRef spawnDecoy(Adaptation<?> source, PlayerRef owner, Loc at, int durationTicks, double radius,
                              Consumer<PlayerRef> onDistract) {
    return spawnDecoy(source, owner, at, durationTicks, radius, onDistract, (DecoySpec.Builder spec) -> {
    });
  }

  /** As {@link #spawnDecoy(Adaptation, PlayerRef, int, double, Consumer)}, with {@code style} shaping the registered decoy. */
  public EntityRef spawnDecoy(Adaptation<?> source, PlayerRef owner, int durationTicks, double radius,
                              Consumer<PlayerRef> onDistract, Consumer<DecoySpec.Builder> style) {
    return spawnDecoy(source, owner, owner.location(), durationTicks, radius, onDistract, style);
  }

  /** As {@link #spawnDecoy(Adaptation, PlayerRef, int, double, Consumer)}, standing at {@code at} and shaped by {@code style}. */
  public EntityRef spawnDecoy(Adaptation<?> source, PlayerRef owner, Loc at, int durationTicks, double radius,
                              Consumer<PlayerRef> onDistract, Consumer<DecoySpec.Builder> style) {
    DecoySession previous = activeDecoys.get(owner.uuid());
    int kept = getSkill() instanceof SkillStealth stealth ? stealth.keptDecoys(owner) : 1;
    if (previous != null && kept > 1) {
      hold(previous, kept);
    } else if (previous != null) {
      terminateDecoy(previous, false);
    }

    Loc location = at;
    Decoy registered = null;
    PacketPlayerDecoy packetDecoy = null;
    boolean legacyVisual = false;
    EntityRef anchor;
    AtomicReference<DecoySession> session = new AtomicReference<>();
    if (DecoyPort.current().available()) {
      registered = DecoyPort.current().spawn(owner, location, registeredSpec(owner, durationTicks, radius, session, style))
          .orElse(null);
      anchor = registered == null ? null : registered.entity();
      if (anchor != null) {
        anchor.data().set(DECOY_OWNER_KEY, owner.uuid().toString());
      }
    } else {
      VirtualPlayer nativePlayer = AdaptApi.platform().viewers().createVirtualPlayer(owner, location, getConfig().decoySkinLayerMask);
      packetDecoy = nativePlayer == null ? null : new PacketPlayerDecoy(nativePlayer, getConfig().tabListRemoveDelayTicks);
      legacyVisual = packetDecoy == null && getConfig().legacyFallbackEnabled;
      anchor = spawnAnchor(owner, location, legacyVisual);
    }
    if (anchor == null) {
      return null;
    }
    anchorOwners.put(anchor.uuid(), owner.uuid());

    if (legacyVisual) {
      configureLegacyVisual(anchor, owner);
    }

    long now = System.currentTimeMillis();
    long expiresAt = now + (durationTicks * 50L);
    UUID ownerId = owner.uuid();
    DecoySession state = new DecoySession(source, owner, anchor, packetDecoy, registered, expiresAt, radius,
        onDistract);
    session.set(state);
    activeDecoys.put(ownerId, state);
    HudStatus.duration(ownerId, source, now, expiresAt - now);

    refreshOwner(state);
    if (registered != null) {
      cue(location, FxCue.of(StealthDeclarations.cue("decoy_split")), FxPriority.TRANSITION,
          FxKind.AESTHETIC, owner, (FxEmitter fx) -> {
          });
      return anchor;
    }
    fx(owner.location().add(0, 1.0D, 0), FxPriority.TRANSITION, FxKind.AESTHETIC, owner)
        .burst(Particles.REVERSE_PORTAL, 12, 0.3D)
        .chord(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.6F, 1.7F, Sounds.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.5F, 1.0F);
    timeline(anchor, FxKind.AESTHETIC, owner).duration(8).priority(FxPriority.TRANSITION).cullRadius(32)
        .frame((fx, tick, progress) -> {
          fx.column(Particles.SMOKE, 2, 1.8D);
          fx.particle(Particles.SOUL, 1, 0, 0.2D + (progress * 1.5D), 0, 0.08D, 0.02D);
        }).start();
    return anchor;
  }

  /**
   * The registered {@code adapt:shadow_decoy}: wearing the owner's skin and gear, luring within {@code radius} through
   * its own target goal and never broken by hits, reporting hits and its end to the session.
   */
  private DecoySpec registeredSpec(PlayerRef owner, int durationTicks, double radius,
                                   AtomicReference<DecoySession> session, Consumer<DecoySpec.Builder> style) {
    DecoySpec.Builder spec = DecoySpec.builder(AdaptIds.EntityStyles.SHADOW_DECOY)
        .lifetimeTicks(durationTicks)
        .wander(REGISTERED_WANDER)
        .mimicEquipment()
        .lureRadius(radius, lures(this, owner))
        .hitsToBreak(Integer.MAX_VALUE)
        .onHit((DecoyHit hit) -> {
          DecoySession state = session.get();
          if (state != null && hit.attacker() != null) {
            reactToDecoyHit(state, hit.decoy().entity(), hit.attacker().location());
          }
        })
        .onEnd((Decoy ended) -> {
          DecoySession state = session.get();
          if (state != null) {
            terminateDecoy(state, true);
          }
        });
    style.accept(spec);
    return spec.build();
  }

  /** The capstone: keeps {@code previous} standing beside the next decoy, ending the oldest past {@code kept}. */
  private void hold(DecoySession previous, int kept) {
    List<DecoySession> held = heldDecoys.computeIfAbsent(previous.ownerId, (UUID id) -> new CopyOnWriteArrayList<>());
    activeDecoys.remove(previous.ownerId, previous);
    held.add(previous);
    while (held.size() > kept - 1) {
      terminateDecoy(held.remove(0), false);
    }
    swapTurns.remove(previous.ownerId);
  }

  private DecoySession sessionOf(UUID anchorId) {
    UUID ownerId = anchorOwners.get(anchorId);
    if (ownerId == null) {
      return null;
    }
    DecoySession current = activeDecoys.get(ownerId);
    if (current != null && current.anchor.uuid().equals(anchorId)) {
      return current;
    }
    List<DecoySession> held = heldDecoys.get(ownerId);
    if (held != null) {
      for (DecoySession state : held) {
        if (state.anchor.uuid().equals(anchorId)) {
          return state;
        }
      }
    }
    return null;
  }

  private boolean tracked(DecoySession state) {
    List<DecoySession> held = heldDecoys.get(state.ownerId);
    return activeDecoys.get(state.ownerId) == state || held != null && held.contains(state);
  }

  private void terminateAll(UUID ownerId, boolean feedback) {
    List<DecoySession> held = heldDecoys.remove(ownerId);
    if (held != null) {
      for (DecoySession state : held) {
        terminateDecoy(state, feedback);
      }
    }
    DecoySession state = activeDecoys.get(ownerId);
    if (state != null) {
      terminateDecoy(state, feedback);
    }
    swapTurns.remove(ownerId);
  }

  private boolean registeredDecoy(UUID ownerId) {
    DecoySession state = activeDecoys.get(ownerId);
    return state != null && state.registered != null;
  }

  /** The registered decoy that {@code anchor} is, when Shadow Decoy spawned one; null for the Bukkit stand. */
  public Decoy registeredDecoy(EntityRef anchor) {
    DecoySession state = anchor == null ? null : sessionOf(anchor.uuid());
    return state == null ? null : state.registered;
  }

  /**
   * Stretches the owner's standing decoy so it lasts at least {@code ticks} from now, keeping it where it stands;
   * null when none stands.
   */
  public EntityRef extendDecoy(UUID ownerId, int ticks) {
    DecoySession state = activeDecoys.get(ownerId);
    long now = System.currentTimeMillis();
    if (!isActive(state, now)) {
      return null;
    }
    if (state.registered != null) {
      long remaining = (state.expiresAt - now) / 50L;
      state.registered.extend((int) Math.max(0L, ticks - remaining));
    }
    state.expiresAt = Math.max(state.expiresAt, now + (ticks * 50L));
    HudStatus.duration(ownerId, state.source, now, state.expiresAt - now);
    return state.anchor;
  }

  EntityRef spawnAnchor(PlayerRef owner, Loc location, boolean legacyVisual) {
    return location.world().spawnArmorStand(location, ArmorStandStyle.bare().withCollidable(true).withArms(legacyVisual).withLocked(true), stand -> {
      stand.data().set(DECOY_OWNER_KEY, owner.uuid().toString());
      Integrations.excludeFromStacking(stand);
      stand.setPersistent(false);
      AdaptApi.platform().viewers().setVisibleByDefault(stand, false);
      if (stand instanceof LivingRef living) {
        living.setInvisible(false);
      }
      stand.setGravity(true);
      stand.setInvulnerable(false);
      stand.setSilent(true);
    });
  }

  void configureLegacyVisual(EntityRef stand, PlayerRef owner) {
    AdaptApi.platform().viewers().setVisibleByDefault(stand, true);
    if (!(stand instanceof LivingRef living)) {
      return;
    }
    living.setInvisible(false);
    living.setCustomName(TextFormat.GRAY + owner.name(), true);

    PlayerInventoryRef inventory = owner.inventory();
    living.setEquipment(EquipmentSlot.HEAD, AdaptApi.platform().host().items().playerHead(owner));
    living.setEquipment(EquipmentSlot.CHEST, inventory.armor(EquipmentSlot.CHEST));
    living.setEquipment(EquipmentSlot.LEGS, inventory.armor(EquipmentSlot.LEGS));
    living.setEquipment(EquipmentSlot.FEET, inventory.armor(EquipmentSlot.FEET));
    living.setEquipment(EquipmentSlot.MAIN_HAND, inventory.mainHand());
    living.setEquipment(EquipmentSlot.OFF_HAND, inventory.offHand());
  }

  private void redirectAggro(DecoySession state, Loc ownerEyeLocation) {
    if (!state.active.get()) {
      return;
    }

    PlayerRef owner = state.owner;
    UUID ownerId = state.ownerId;
    EntityRef target = state.anchor;
    if (!(target instanceof LivingRef decoy)) {
      return;
    }
    double radius = state.radius;
    Loc decoyLocation = target.location();
    SkillStealth stealth = getSkill() instanceof SkillStealth skill ? skill : null;
    double strikeDamage = stealth == null ? 0D : stealth.decoyStrikeDamage(owner);
    int remaining = Math.max(1, getConfig().maxAggroEntitiesPerScan);
    for (EntityRef entity : target.nearbyEntities(radius, radius, radius)) {
      if (!(entity instanceof MobRef mob)) {
        continue;
      }

      AdaptApi.scheduler().runEntity(mob, () -> {
        if (!state.active.get() || protectedFriendlyOf(this, ownerId, mob)) {
          return;
        }

        LivingRef current = mob.target();
        if (strikeDamage > 0D && current != null && current.uuid().equals(decoy.uuid())) {
          strike(state, stealth, mob, decoy, strikeDamage);
        }
        if (hunts(mob, ownerId, ownerEyeLocation)) {
          boolean newlyDistracted = current == null || !current.uuid().equals(decoy.uuid());
          mob.setTarget(decoy);
          if (newlyDistracted) {
            AdaptApi.scheduler().runEntity(owner, () -> state.onDistract.accept(owner));
            Loc eye = mob.eyeLocation();
            cue(eye, new FxCue(StealthDeclarations.cue("decoy_lure"), StealthFx.toward(eye,
                    decoyLocation.add(0, 1.0D, 0)).build()), FxPriority.TRAIL, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
                .line(Particles.SMOKE, decoyLocation.x(), decoyLocation.y() + 1.0D, decoyLocation.z(), 4));
          }
        }
      });
      remaining--;
      if (remaining <= 0) {
        return;
      }
    }
  }

  /** Masterwork perk: the decoy hits a mob it has drawn, once per strike interval for each mob in its reach. */
  private void strike(DecoySession state, SkillStealth stealth, MobRef mob, LivingRef decoy, double damage) {
    long now = System.currentTimeMillis();
    Long last = state.strikes.get(mob.uuid());
    double reach = stealth.decoyStrikeReach();
    if ((last != null && now - last < stealth.decoyStrikeMillis())
        || mob.location().distanceSquared(decoy.location()) > reach * reach || !canDamageTarget(state.owner, mob)) {
      return;
    }
    state.strikes.put(mob.uuid(), now);
    mob.damage(damage, decoy);
    fx(mob.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.FUNCTIONAL, state.owner)
        .particle(Particles.SMOKE, 6, 0, 0, 0, 0.25D, 0.02D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 0.7F);
  }

  /**
   * The mobs a decoy {@code source} leaves for {@code owner} draws, as Shadow Decoy draws them: what {@link #hunts}
   * names, never the owner's own pets or a protected friendly.
   */
  public static Predicate<MobRef> lures(Adaptation<?> source, PlayerRef owner) {
    UUID ownerId = owner.uuid();
    return (MobRef mob) -> !protectedFriendlyOf(source, ownerId, mob) && hunts(mob, ownerId, owner.eyeLocation());
  }

  /** A mob hunting the owner, or one hostile by default with a clear line to the owner's eye at {@code ownerEye}. */
  private static boolean hunts(MobRef mob, UUID ownerId, Loc ownerEye) {
    LivingRef current = mob.target();
    return (current != null && current.uuid().equals(ownerId)) || (huntsUnprovoked(mob) && hasClearPath(mob, ownerEye));
  }

  /** Hostile by default; a warden only hunts what it has noticed, so it counts only once it targets the owner. */
  private static boolean huntsUnprovoked(MobRef mob) {
    return !WARDEN.equals(mob.type()) && AdaptationDamageTargets.allows(mob, true);
  }

  private static boolean hasClearPath(LivingRef entity, Loc target) {
    Loc eye = entity.eyeLocation();
    if (!eye.sameWorld(target)) {
      return false;
    }
    Vec3 direction = target.position().subtract(eye.position());
    double distance = direction.length();
    if (distance < 1.0e-6) {
      return true;
    }
    return eye.world().rayTraceBlockHit(eye.position(), direction, distance, false) == null;
  }

  private void refreshOwner(DecoySession state) {
    PlayerRef owner = state.owner;
    long now = System.currentTimeMillis();
    if (!state.active.get()
        || !tracked(state)
        || !owner.isOnline() || !state.source.isPlayerEnabled(owner)
        || state.expiresAt <= now) {
      terminateDecoy(state, true);
      return;
    }

    applyOwnerInvisibility(state);
    syncOwnerEquipmentHidden(state, now);
    if (now >= state.ownerTrailNextAt) {
      spawnOwnerTrail(owner);
      state.ownerTrailNextAt = now + trailIntervalMillis(getConfig().ownerTrailIntervalMillis);
    }

    Loc ownerEyeLocation = owner.eyeLocation();
    if (!AdaptApi.scheduler().runEntity(state.anchor, () -> refreshAnchor(state, now, ownerEyeLocation))) {
      terminateDecoy(state, true);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(owner, () -> refreshOwner(state), 1)) {
      terminateDecoy(state, false);
    }
  }

  private void refreshAnchor(DecoySession state, long now, Loc ownerEyeLocation) {
    EntityRef anchor = state.anchor;
    if (!state.active.get() || !anchor.isValid()) {
      terminateDecoy(state, true);
      return;
    }

    PacketPlayerDecoy packetDecoy = state.packetDecoy;
    if (packetDecoy != null) {
      Loc location = anchor.location();
      packetDecoy.refresh(
          location,
          anchor.isOnGround(),
          AdaptApi.platform().viewers().chunkViewers(location.world(), location.chunkX(), location.chunkZ()),
          Math.max(1, getConfig().maxPacketViewers),
          Math.max(1, getConfig().maxViewerAddsPerRefresh),
          Math.max(1, getConfig().maxViewerLookUpdatesPerRefresh),
          getConfig().decoyEyeHeight
      );
    }

    if (now >= state.ownerAggroNextAt) {
      redirectAggro(state, ownerEyeLocation);
      state.ownerAggroNextAt = now + Math.max(25L, getConfig().aggroRedirectIntervalMillis);
    }
  }

  private static boolean protectedFriendlyOf(Adaptation<?> source, UUID ownerId, MobRef mob) {
    return source.isProtectedFriendly(null, mob)
        || (ownerId.equals(mob.tameOwner()) && AdaptApi.platform().host().animals().isTamed(mob));
  }

  private void applyOwnerInvisibility(DecoySession state) {
    PlayerRef owner = state.owner;
    int duration = Math.max(20, getConfig().ownerInvisibilityRefreshTicks);
    EffectInstance current = owner.effect(StealthFx.hide());
    if (current != null && current.durationTicks() > duration + 5) {
      state.ownerInvisibilityApplied = false;
      return;
    }

    owner.addEffect(EffectInstance.of(StealthFx.hide(), duration, getConfig().ownerInvisibilityAmplifier).withParticles(false).withIcon(false));
    state.ownerInvisibilityApplied = true;
  }

  static long trailIntervalMillis(long configured) {
    return Math.max(MIN_TRAIL_INTERVAL_MILLIS, configured);
  }

  static int trailParticles(int configured) {
    return Math.max(1, Math.min(MAX_TRAIL_PARTICLES, configured));
  }

  private void spawnOwnerTrail(PlayerRef owner) {
    int particles = trailParticles(getConfig().ownerTrailParticles);
    cue(owner.location().add(0, getConfig().ownerTrailYOffset, 0), new FxCue(StealthDeclarations.cue("owner_trail"),
            FxArgs.builder().integer("count", particles)
                .number("spread", Math.max(0, getConfig().ownerTrailHorizontalSpread)).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
            .particle(
                Particles.SMOKE,
                particles,
                0, 0, 0,
                Math.max(0, getConfig().ownerTrailHorizontalSpread),
                Math.max(0, getConfig().ownerTrailSpeed)));
  }

  private void syncOwnerEquipmentHidden(DecoySession state, long now) {
    if (now < state.ownerEquipmentNextAt) {
      return;
    }

    sendOwnerEquipment(state.owner, true, Math.max(1, getConfig().maxPacketViewers));
    state.ownerEquipmentNextAt = now + Math.max(100L, getConfig().ownerEquipmentHideResendMillis);
  }

  private void restoreOwnerState(DecoySession state, boolean feedback) {
    PlayerRef owner = state.owner;
    if (!owner.isOnline()) {
      return;
    }

    if (state.ownerInvisibilityApplied) {
      EffectInstance current = owner.effect(StealthFx.hide());
      int duration = Math.max(20, getConfig().ownerInvisibilityRefreshTicks);
      if (current != null
          && current.amplifier() == getConfig().ownerInvisibilityAmplifier
          && current.durationTicks() <= duration + 5) {
        owner.removeEffect(StealthFx.hide());
      }
    }
    state.ownerInvisibilityApplied = false;
    sendOwnerEquipment(owner, false, Math.max(1, getConfig().maxPacketViewers));
    if (feedback) {
      cue(owner.location().add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("veil_break")), FxPriority.TRANSITION,
          FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx
          .ring(Particles.END_ROD, 0.6D, 6, 1.0D)
          .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.3F, 1.0F));
    }
  }

  private void terminateDecoy(DecoySession state, boolean feedback) {
    if (!state.active.compareAndSet(true, false)) {
      return;
    }

    boolean current = activeDecoys.remove(state.ownerId, state);
    List<DecoySession> held = heldDecoys.get(state.ownerId);
    if (held != null) {
      held.remove(state);
    }
    if (current && held != null && !held.isEmpty()) {
      DecoySession promoted = held.remove(held.size() - 1);
      activeDecoys.put(state.ownerId, promoted);
      long now = System.currentTimeMillis();
      HudStatus.duration(state.ownerId, promoted.source, now, Math.max(0L, promoted.expiresAt - now));
    } else if (current) {
      HudStatus.clear(state.ownerId, state.source, HudGlyph.DURATION);
    }
    if (held != null && held.isEmpty()) {
      heldDecoys.remove(state.ownerId, held);
    }
    anchorOwners.remove(state.anchor.uuid(), state.ownerId);
    if (state.packetDecoy != null) {
      state.packetDecoy.destroy();
    }

    AdaptApi.scheduler().runEntity(state.owner, () -> {
      if (!hasActiveDecoy(state.ownerId)) {
        restoreOwnerState(state, feedback);
      }
    });
    AdaptApi.scheduler().runEntity(state.anchor, () -> {
      Loc decoyLocation = state.anchor.location();
      if (state.registered != null) {
        state.registered.remove();
      } else if (state.anchor.isValid()) {
        state.anchor.remove();
      }

      if (feedback) {
        cue(decoyLocation.add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("decoy_dissolve")), FxPriority.TRANSITION, FxKind.AESTHETIC,
            state.owner, (FxEmitter fx) -> fx
            .burst(Particles.SMOKE, 10, 0.3D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.4F, 0.8F));
        if (masterworked(state.owner)) {
          dissolveSmoke.release(state.owner, decoyLocation, getConfig().masterworkSmokeRadius,
              Math.max(1, getConfig().masterworkSmokePulses));
        }
      }
    });
  }

  private void dissolveSmokeFx(PlayerRef cause, Loc center, double radius, int pulsesLeft) {
    fx(center, FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, cause)
        .particle(Particles.SMOKE, (int) Math.max(8, radius * 6), 0, 0, 0, radius * 0.55D, 0.01D)
        .particle(Particles.CAMPFIRE_COSY_SMOKE, (int) Math.max(2, radius), 0, 0, 0, radius * 0.5D, 0.005D);
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = BindingRoute.on(this, StealthDeclarations.SHADOW_DECOY, (PlayerRef p) -> leaveDecoy(p, p.location()));
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    dissolveSmoke.close();
    super.unregister();
    minionKind.withdraw();
    for (List<DecoySession> held : heldDecoys.values()) {
      for (DecoySession state : held) {
        terminateDecoy(state, false);
      }
    }
    for (DecoySession state : activeDecoys.values()) {
      terminateDecoy(state, false);
    }
    activeDecoys.clear();
    heldDecoys.clear();
    swapTurns.clear();
    anchorOwners.clear();
  }

  private long getCooldownMillis(int level) {
    return Math.max(1000L, (long) Math.round(getConfig().cooldownMillisBase - (getLevelPercent(level) * getConfig().cooldownMillisFactor)));
  }

  private int getDecoyTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().decoyTicksBase + (getLevelPercent(level) * getConfig().decoyTicksFactor)));
  }

  public double getDecoyRadius(int level) {
    return getConfig().decoyRadiusBase + (getLevelPercent(level) * getConfig().decoyRadiusFactor);
  }

  @ConfigDescription("Stopping sneak spawns a short-lived shadow decoy that pulls your current aggro.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base cooldown after creating a decoy, in milliseconds.", impact = "Higher values mean longer time between activations.")
    double cooldownMillisBase = 18000;
    @ConfigDoc(value = "How much cooldown is reduced by leveling.", impact = "Higher values reduce cooldown more at higher levels.")
    double cooldownMillisFactor = 12000;
    @ConfigDoc(value = "Base active duration in ticks.", impact = "Higher values keep decoys active longer.")
    double decoyTicksBase = 60;
    @ConfigDoc(value = "Duration scaling from level, in ticks.", impact = "Higher values extend duration more per level.")
    double decoyTicksFactor = 80;
    @ConfigDoc(value = "Base aggro redirect radius.", impact = "Higher values pull aggro from farther away.")
    double decoyRadiusBase = 8;
    @ConfigDoc(value = "Aggro radius scaling from level.", impact = "Higher values expand pull range more per level.")
    double decoyRadiusFactor = 10;
    @ConfigDoc(value = "Visual eye height used for fake player facing.", impact = "Adjust if head rotation appears too high or too low.")
    double decoyEyeHeight = 1.62;
    @ConfigDoc(value = "Delay before removing the skinned fake player from tab list, in ticks.", impact = "The default two seconds lets clients resolve the owner's skin before the entry is hidden; negative values keep it listed.")
    int tabListRemoveDelayTicks = 40;
    @ConfigDoc(value = "Allows armor stand visual fallback if packet NPC creation fails.", impact = "Turn off to disable fallback visuals on incompatible server builds; disabling leaves an invisible decoy when the packet bridge fails.")
    boolean legacyFallbackEnabled = true;
    @ConfigDoc(value = "Refresh duration for owner invisibility while a decoy is active.", impact = "Higher values keep invisibility active longer between refreshes.")
    int ownerInvisibilityRefreshTicks = 30;
    @ConfigDoc(value = "Amplifier for the temporary invisibility effect.", impact = "Most servers should leave this at 0.")
    int ownerInvisibilityAmplifier = 0;
    @ConfigDoc(value = "Smoke particles in each owner trail puff while a decoy is active, at most 1.", impact = "0 or 1; the trail stays one faint mote per puff.")
    int ownerTrailParticles = 1;
    @ConfigDoc(value = "Horizontal spread for owner smoke trail.", impact = "Higher values make the trail wider.")
    double ownerTrailHorizontalSpread = 0.18;
    @ConfigDoc(value = "Vertical spread for owner smoke trail.", impact = "Higher values make the trail taller.")
    double ownerTrailVerticalSpread = 0.05;
    @ConfigDoc(value = "Vertical offset for smoke trail spawn location.", impact = "Adjust to move trail closer to feet or torso.")
    double ownerTrailYOffset = 0.1;
    @ConfigDoc(value = "Particle speed for owner smoke trail.", impact = "Higher values make trail movement more turbulent.")
    double ownerTrailSpeed = 0.01;
    @ConfigDoc(value = "Milliseconds between owner trail puffs while a decoy is active, at least 400.", impact = "Higher values make the trail sparser.")
    long ownerTrailIntervalMillis = 450;
    @ConfigDoc(value = "How often owner equipment-hide packets are resent while invisible, in milliseconds.", impact = "Lower values keep visuals tighter for joining viewers, higher values reduce packet traffic.")
    long ownerEquipmentHideResendMillis = 250;
    @ConfigDoc(value = "Milliseconds between aggro redirect scans while a decoy is active.", impact = "Lower values pull mobs more aggressively; higher values reduce nearby-entity scan cost.")
    long aggroRedirectIntervalMillis = 150;
    @ConfigDoc(value = "Maximum mobs dispatched by each decoy aggro scan.", impact = "Caps scheduler pressure in dense farms while preserving frequent nearby redirects.")
    int maxAggroEntitiesPerScan = 32;
    @ConfigDoc(value = "Maximum players sent fake-decoy and equipment packets for one decoy.", impact = "Bounds packet fanout in very dense hubs; tracked viewers beyond the cap rely on the armor-stand fallback state.")
    int maxPacketViewers = 64;
    @ConfigDoc(value = "Maximum newly tracked viewers initialized during each decoy refresh.", impact = "Spreads join and tracking bursts across ticks instead of producing one large packet spike.")
    int maxViewerAddsPerRefresh = 8;
    @ConfigDoc(value = "Maximum viewer-facing rotations sent during each decoy refresh.", impact = "Bounds look packet work while keeping the fake player responsive to nearby viewers.")
    int maxViewerLookUpdatesPerRefresh = 16;
    @ConfigDoc(value = "Horizontal knockback applied when the decoy is hit.", impact = "Higher values make the decoy react more dramatically when struck.")
    double decoyHitKnockback = 0.28;
    @ConfigDoc(value = "Vertical lift applied when the decoy is hit.", impact = "Higher values make impacts pop the decoy upward more.")
    double decoyHitLift = 0.08;
    @ConfigDoc(value = "Swing ray distance used to detect decoy hits.", impact = "Higher values make swings connect from farther away.")
    double decoySwingDetectionReach = 4.5;
    @ConfigDoc(value = "Bitmask for visible skin layers on the fake player decoy.", impact = "127 enables all standard skin layers (hat, jacket, sleeves, pants).")
    int decoySkinLayerMask = 127;
    @ConfigDoc(value = "Experience granted on each decoy spawn.", impact = "Higher values level the adaptation faster.")
    double xpOnDecoy = 18;
    @ConfigDoc(value = "Masterworked: radius of the smoke cloud a dissolving decoy leaves.", impact = "Higher values shake off mobs across a wider area.")
    double masterworkSmokeRadius = 4.0;
    @ConfigDoc(value = "Masterworked: pulses of that smoke cloud, half a second each.", impact = "Higher values keep the cloud up longer.")
    int masterworkSmokePulses = 6;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      initialCost = 2;
    }
  }

  private static class DecoySession {
    private final Adaptation<?> source;
    private final PlayerRef owner;
    private final UUID ownerId;
    private final EntityRef anchor;
    private final PacketPlayerDecoy packetDecoy;
    private final Decoy registered;
    private volatile long expiresAt;
    private final double radius;
    private final Consumer<PlayerRef> onDistract;
    private final AtomicBoolean active = new AtomicBoolean(true);
    private long ownerEquipmentNextAt;
    private long ownerTrailNextAt;
    private long ownerAggroNextAt;
    private boolean ownerInvisibilityApplied;
    private final Map<UUID, Long> strikes = new ConcurrentHashMap<>();

    private DecoySession(Adaptation<?> source, PlayerRef owner, EntityRef anchor, PacketPlayerDecoy packetDecoy,
                         Decoy registered, long expiresAt, double radius, Consumer<PlayerRef> onDistract) {
      this.source = source;
      this.owner = owner;
      ownerId = owner.uuid();
      this.anchor = anchor;
      this.packetDecoy = packetDecoy;
      this.registered = registered;
      this.expiresAt = expiresAt;
      this.radius = radius;
      this.onDistract = onDistract;
    }
  }

  private void sendOwnerEquipment(PlayerRef owner, boolean hidden, int maxViewers) {
    if (!owner.isOnline()) {
      return;
    }
    Map<EquipmentSlot, ItemRef> items = ownerEquipment(owner, hidden);
    ViewerHost viewers = AdaptApi.platform().viewers();
    int remaining = Math.max(1, maxViewers);
    for (PlayerRef viewer : viewers.trackingPlayers(owner)) {
      if (viewer.uuid().equals(owner.uuid())) {
        continue;
      }
      AdaptApi.scheduler().runEntity(viewer, () -> {
        if (viewer.isOnline()) {
          viewers.sendEquipment(viewer, owner, items);
        }
      });
      if (--remaining == 0) {
        return;
      }
    }
  }

  private static Map<EquipmentSlot, ItemRef> ownerEquipment(PlayerRef owner, boolean hidden) {
    Map<EquipmentSlot, ItemRef> items = new EnumMap<>(EquipmentSlot.class);
    PlayerInventoryRef inventory = owner.inventory();
    for (EquipmentSlot slot : BODY_SLOTS) {
      if (hidden) {
        items.put(slot, AdaptApi.platform().host().items().empty());
      } else if (slot == EquipmentSlot.MAIN_HAND) {
        items.put(slot, inventory.mainHand());
      } else if (slot == EquipmentSlot.OFF_HAND) {
        items.put(slot, inventory.offHand());
      } else {
        items.put(slot, inventory.armor(slot));
      }
    }
    return items;
  }

  private static final class DecoyMinionKind implements MinionKind {
    @Override
    public boolean matches(EntityRef entity) {
      return isDecoy(entity);
    }

    @Override
    public UUID ownerOf(EntityRef entity) {
      String raw = entity.data().get(DECOY_OWNER_KEY);
      if (raw == null) {
        return null;
      }
      try {
        return UUID.fromString(raw);
      } catch (IllegalArgumentException ignored) {
        return null;
      }
    }
  }

  public enum Gesture { RELEASE, DOUBLE, ARMED_RELEASE }
}
