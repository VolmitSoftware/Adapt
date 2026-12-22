package art.arcane.adapt.content.adaptation.stealth.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.stealth.StealthCore;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.StealthExecution;
import art.arcane.adapt.content.adaptation.stealth.StealthFx;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.StealthSmoke;
import art.arcane.adapt.content.adaptation.stealth.StealthSwap;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.List;

import org.jetbrains.annotations.Nullable;

/**
 * Shadow Decoy, Decoy Swap and Smoke Pellet fused: a double sneak spends a Smoke Pellet to leave a decoy, and the swap
 * hands key trades places with it for as long as it stands. Using a pellet while unseen Shadow Steps: you vanish in
 * smoke and land behind the creature you look at, and your next hit on it within the window is a Death Mark opening.
 */
public class PhantomDecoy extends SkillUpgrade<PhantomDecoy.Config> {
  public static final Id ID = Id.adapt("stealth/upgrade/phantom_decoy");

  private static final long DOUBLE_TAP_MILLIS = 350L;
  private static final double HOOK_DECOY_AGGRO_RADIUS = 16D;
  private static final int HARD_MAX_REDIRECTS = 1_024;
  private static final List<DecoyListener> DECOY_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<StruckListener> STRUCK_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, EntityRef>> END_LISTENERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, Loc>> DOUBLE_LISTENERS = new CopyOnWriteArrayList<>();
  private static final Map<Id, Predicate<ToolUse>> STEP_CLAIMS = new ConcurrentHashMap<>();
  private static final Map<Id, Placement> PLACEMENTS = new ConcurrentHashMap<>();
  private static final Map<Id, BiFunction<PlayerRef, EntityRef, EntityRef>> SWAP_TARGETS = new ConcurrentHashMap<>();
  private static final Map<UUID, Redirect> REDIRECTS = new ConcurrentHashMap<>();

  public final StealthSmoke smoke = new StealthSmoke(this);
  private final Cooldowns decoyCooldowns = cooldowns();
  private final Cooldowns swapCooldowns = cooldowns();
  private final Cooldowns stepCooldowns = cooldowns();
  private final Cooldowns emptyCooldowns = cooldowns();
  private final Set<UUID> stepsInFlight = ConcurrentHashMap.newKeySet();
  private final SmokePellet pellet;
  private final Map<UUID, Long> lastSneakPress = playerState();
  private Subscription decoyKey = Subscription.NONE;
  private Subscription swapKey = Subscription.NONE;
  private Subscription decoyEvents = Subscription.NONE;
  private final Map<UUID, EntityRef> swapAnchors = playerState();
  private final Map<UUID, EntityRef> hookDecoys = playerState();
  private final Set<UUID> endedEarly = ConcurrentHashMap.newKeySet();
  private final StealthSwap swap = new StealthSwap(this, "Phantom Decoy", (PlayerRef player, Loc from, Loc to) -> {
    swapCooldowns.mark(player.uuid(), getConfig().swapCooldownMillis);
    addStat(player, "stealth.phantom-decoy.swaps", 1);
    StealthFx.swapped(this, player, from, to);
    EntityRef swapped = swapAnchors.remove(player.uuid());
    if (swapped != null) {
      for (DecoyListener listener : DECOY_LISTENERS) {
        listener.swapped(player, swapped, from, to);
      }
      endedEarly.add(swapped.uuid());
      for (BiConsumer<PlayerRef, EntityRef> listener : END_LISTENERS) {
        listener.accept(player, swapped);
      }
    }
  });

  public PhantomDecoy() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("armor_stand"));
    pellet = registerTool(new SmokePellet(this));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.duration(getDecoyTicks(level) * 50D, 1), 1);
    statLore(v, Format.f(getSmokeRadius(level), 1), 2);
    statLore(v, Format.duration(getCooldownMillis(level), 1), 3);
    statLore(v, Format.f(getStepRange(level), 0), 4);
    statLore(v, Format.duration(getStepCooldownMillis(level), 1), 5);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() || !BindingRoute.vanilla(player, StealthDeclarations.SHADOW_DECOY)) {
      return;
    }

    long now = AdaptApi.clock().millis();
    Long last = lastSneakPress.put(player.uuid(), now);
    if (last == null || now - last > DOUBLE_TAP_MILLIS) {
      return;
    }
    lastSneakPress.remove(player.uuid());
    leaveDecoy(player, false);
  }

  private void leaveDecoy(PlayerRef player, boolean keyed) {
    int level = getActiveLevel(player);
    long cooldown = getCooldownMillis(level);
    StealthShadowDecoy shadowDecoy = StealthShadowDecoy.of(getSkill());
    if (level <= 0 || shadowDecoy == null || !decoyCooldowns.isReady(player.uuid(), cooldown)) {
      return;
    }

    SmokePellet.Spent spent = pellet.take(player);
    if (spent == null) {
      if (emptyCooldowns.isReady(player.uuid(), 700L)) {
        emptyCooldowns.mark(player.uuid());
        refuse(player, "no_pellet");
        if (keyed) {
          fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
              .sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.3F, 0.6F);
        }
      }
      return;
    }
    int durationTicks = getDecoyTicks(level);
    EntityRef anchor = shadowDecoy.spawnDecoy(this, player, decoySpot(player), durationTicks, getConfig().aggroRadius,
        (PlayerRef owner) -> addStat(owner, "stealth.phantom-decoy.mobs-distracted", 1));
    if (anchor == null) {
      pellet.refund(player, spent);
      return;
    }
    announceSpawn(player, anchor, spent.kind());

    decoyCooldowns.mark(player.uuid(), cooldown);
    addStat(player, "stealth.phantom-decoy.decoys", 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (BindingRoute.vanilla(player, StealthDeclarations.DECOY_SWAP) && swapWithDecoy(player)) {
      e.setCancelled(true);
    }
  }

  /** Trades places with the standing decoy; true when one stands, whether or not the swap was ready. */
  private boolean swapWithDecoy(PlayerRef player) {
    StealthShadowDecoy shadowDecoy = StealthShadowDecoy.of(getSkill());
    EntityRef anchor = getActiveLevel(player) <= 0 || shadowDecoy == null
        ? null : shadowDecoy.activeDecoyAnchor(player.uuid());
    if (anchor == null) {
      return false;
    }

    if (swapCooldowns.isReady(player.uuid(), getConfig().swapCooldownMillis)) {
      for (BiFunction<PlayerRef, EntityRef, EntityRef> pick : SWAP_TARGETS.values()) {
        EntityRef picked = pick.apply(player, anchor);
        if (picked != null) {
          anchor = picked;
        }
      }
      swapAnchors.put(player.uuid(), anchor);
      swap.swap(player, anchor, swapRange(player));
    }
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    decoyKey = BindingRoute.on(this, StealthDeclarations.SHADOW_DECOY, (PlayerRef player) -> leaveDecoy(player, true));
    swapKey = BindingRoute.on(this, StealthDeclarations.DECOY_SWAP, this::swapWithDecoy);
    decoyEvents = StealthShadowDecoy.listen(new StealthShadowDecoy.DecoyEvents() {
      @Override
      public void struck(Adaptation<?> source, UUID owner, LivingRef attacker, EntityRef anchor) {
        PlayerRef player = source == PhantomDecoy.this ? AdaptApi.platform().host().player(owner) : null;
        if (player != null) {
          for (StruckListener listener : STRUCK_LISTENERS) {
            listener.struck(player, attacker, anchor);
          }
        }
      }

      @Override
      public void ended(Adaptation<?> source, PlayerRef owner, EntityRef anchor, boolean brief) {
        if (source != PhantomDecoy.this) {
          return;
        }
        hookDecoys.remove(owner.uuid(), anchor);
        if (!brief && !endedEarly.remove(anchor.uuid())) {
          for (DecoyListener listener : DECOY_LISTENERS) {
            listener.ended(owner, anchor);
          }
          for (BiConsumer<PlayerRef, EntityRef> listener : END_LISTENERS) {
            listener.accept(owner, anchor);
          }
        }
        if (brief) {
          endedEarly.remove(anchor.uuid());
        }
      }

      @Override
      public void spawned(Adaptation<?> source, PlayerRef owner, EntityRef anchor, boolean brief) {
        if (brief && source == PhantomDecoy.this) {
          for (BiConsumer<PlayerRef, Loc> listener : DOUBLE_LISTENERS) {
            listener.accept(owner, anchor.location());
          }
        }
      }
    });
  }

  private void announceSpawn(PlayerRef owner, EntityRef anchor, @Nullable Id pelletKind) {
    for (DecoyListener listener : DECOY_LISTENERS) {
      listener.spawned(owner, anchor, pelletKind);
    }
  }

  private Loc decoySpot(PlayerRef player) {
    for (Placement placement : PLACEMENTS.values()) {
      Loc spot = placement.spot(player);
      if (spot != null) {
        return spot;
      }
    }
    return player.location();
  }

  private double swapRange(PlayerRef player) {
    double range = getConfig().swapRange;
    for (Placement placement : PLACEMENTS.values()) {
      range = placement.swapRange(player, range);
    }
    return range;
  }

  /** Fires after each Phantom Decoy spawn, swap, Shadow Step landing and decoy end. */
  public static Subscription onDecoy(DecoyListener listener) {
    DECOY_LISTENERS.add(listener);
    return () -> DECOY_LISTENERS.remove(listener);
  }

  /** Fires when a creature attacks a player's Phantom Decoy. */
  public static Subscription onDecoyStruck(StruckListener listener) {
    STRUCK_LISTENERS.add(listener);
    return () -> STRUCK_LISTENERS.remove(listener);
  }

  /** Fires once when a decoy expires, is destroyed or is swapped with. */
  public static Subscription onDecoyEnd(BiConsumer<PlayerRef, EntityRef> listener) {
    END_LISTENERS.add(listener);
    return () -> END_LISTENERS.remove(listener);
  }

  /** Fires with the owner and the spot of each double Phantom Decoy puts up. */
  public static Subscription onDouble(BiConsumer<PlayerRef, Loc> listener) {
    DOUBLE_LISTENERS.add(listener);
    return () -> DOUBLE_LISTENERS.remove(listener);
  }

  /** Lets {@code claim} take a pellet use before Shadow Step picks its target; a true answer consumes the use. */
  public static Subscription onStepPress(Id source, Predicate<ToolUse> claim) {
    STEP_CLAIMS.put(source, claim);
    return () -> STEP_CLAIMS.remove(source, claim);
  }

  /** Lets an ability choose where the decoy stands and widen the swap range. */
  public static Subscription placement(Id source, Placement placement) {
    PLACEMENTS.put(source, placement);
    return () -> PLACEMENTS.remove(source, placement);
  }

  /** Lets an ability choose which decoy body a swap goes to; a null answer keeps the standing decoy. */
  public static Subscription swapTarget(Id source, BiFunction<PlayerRef, EntityRef, EntityRef> pick) {
    SWAP_TARGETS.put(source, pick);
    return () -> SWAP_TARGETS.remove(source, pick);
  }

  static boolean claimed(ToolUse use) {
    for (Predicate<ToolUse> claim : STEP_CLAIMS.values()) {
      if (claim.test(use)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Mobs within {@code radius} that target {@code owner} switch to {@code standIn}, and for {@code ticks} any mob
   * there that picks the owner is sent to the stand-in instead. Bosses and wardens ignore it. Returns the mobs
   * switched now.
   */
  public static int retargetTo(PlayerRef owner, LivingRef standIn, double radius, int ticks) {
    if (owner == null || standIn == null || radius <= 0D || ticks <= 0 || owner.uuid().equals(standIn.uuid())) {
      return 0;
    }
    long now = AdaptApi.clock().millis();
    if (REDIRECTS.size() >= HARD_MAX_REDIRECTS && !REDIRECTS.containsKey(owner.uuid())) {
      REDIRECTS.values().removeIf((Redirect old) -> old.until() <= now);
      if (REDIRECTS.size() >= HARD_MAX_REDIRECTS) {
        return 0;
      }
    }
    REDIRECTS.put(owner.uuid(), new Redirect(standIn, owner.location(), radius, now + (ticks * 50L)));
    int switched = 0;
    for (EntityRef entity : StealthCore.nearbyEntities(owner.location(), radius,
        (EntityRef candidate) -> candidate instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      LivingRef current = mob.target();
      if (!redirectable(mob) || current == null || !current.uuid().equals(owner.uuid())) {
        continue;
      }
      switched++;
      AdaptApi.scheduler().runEntity(mob, () -> mob.setTarget(standIn));
    }
    return switched;
  }

  private static boolean redirectable(MobRef mob) {
    return !TargetRules.isBoss(mob) && !mob.type().equals(Id.minecraft("warden")) && !LoseTarget.seesThrough(mob);
  }

  private static void redirect(EntityTargetEvent e) {
    if (REDIRECTS.isEmpty() || e.target() == null || !(e.entity() instanceof MobRef mob)) {
      return;
    }
    Redirect redirect = REDIRECTS.get(e.target().uuid());
    if (redirect == null) {
      return;
    }
    if (redirect.until() <= AdaptApi.clock().millis() || !redirect.standIn().isValid()) {
      REDIRECTS.remove(e.target().uuid(), redirect);
      return;
    }
    Loc at = mob.location();
    if (redirectable(mob) && at.sameWorld(redirect.center())
        && at.distanceSquared(redirect.center()) <= redirect.radius() * redirect.radius()) {
      e.setTarget(redirect.standIn());
    }
  }

  /**
   * A decoy standing at {@code at} for {@code lifeMillis} that mobs within 16 blocks retarget to, wearing the coat of
   * {@code skin} when given, and gone once it has taken {@code health} damage. It drops nothing and pays no XP. Null
   * when none could stand.
   */
  public @Nullable EntityRef spawnDecoy(PlayerRef owner, Loc at, double health, long lifeMillis, @Nullable BlockStateRef skin) {
    StealthShadowDecoy shadowDecoy = owner == null || at == null || lifeMillis <= 0L ? null : StealthShadowDecoy.of(getSkill());
    if (shadowDecoy == null || !owner.isOnline()) {
      return null;
    }
    int ticks = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, lifeMillis / 50L));
    EntityRef anchor = shadowDecoy.spawnDecoy(this, owner, at, ticks, HOOK_DECOY_AGGRO_RADIUS,
        (PlayerRef distracted) -> addStat(distracted, "stealth.phantom-decoy.mobs-distracted", 1));
    if (anchor == null) {
      return null;
    }
    if (health > 0D) {
      DoubleAdder taken = new DoubleAdder();
      shadowDecoy.watchDamage(anchor, (Double damage) -> {
        taken.add(damage);
        if (taken.sum() >= health) {
          shadowDecoy.dissolve(anchor);
        }
      });
    }
    Decoy registered = skin == null ? null : shadowDecoy.registeredDecoy(anchor);
    if (registered != null) {
      registered.coat(skin.type());
    }
    hookDecoys.put(owner.uuid(), anchor);
    announceSpawn(owner, anchor, null);
    return anchor;
  }

  /** A pellet used in the main hand: steps behind the creature looked at when it cannot see you. */
  void shadowStep(ToolUse use) {
    if (claimed(use)) {
      return;
    }
    PlayerRef player = use.player();
    StealthCore stealth = StealthCore.of(getSkill());
    if (stealth == null) {
      return;
    }
    if (!stepReady(player, use.level())) {
      refuse(player, "not_ready");
      return;
    }
    MobRef target = use.entity() instanceof MobRef clicked ? clicked : lookedAt(player, getStepRange(use.level()));
    if (target == null) {
      return;
    }
    if (!stealth.unseenBy(player, target)) {
      refuse(player, "seen");
    } else if (!stepBehind(player, target, use.level(), false)) {
      refuse(player, "no_room");
    }
  }

  private void refuse(PlayerRef player, String reason) {
    HudStatus.show(player, this, Text.key("adapt.upgrade.stealth.phantom_decoy." + reason));
  }

  private boolean stepReady(PlayerRef player, int level) {
    return !stepsInFlight.contains(player.uuid()) && stepCooldowns.isReady(player.uuid(), getStepCooldownMillis(level));
  }

  /** Whether {@link #stepBehind} could put the player behind {@code target} now, without moving them. */
  public boolean canStepBehind(PlayerRef player, LivingRef target, int level) {
    double range = getStepRange(level);
    Loc destination = stepReady(player, level) ? standBehind(player, target, range) : null;
    return destination != null && landable(player, player.location(), destination, range);
  }

  /** The safe stand behind {@code target} that Shadow Step would land on within {@code range}, or null. */
  public @Nullable Loc standBehind(PlayerRef player, LivingRef target, double range) {
    if (!reachable(player, target, range)
        || !RiftBlinkPath.hasClearSight(player.eyeLocation(), target.eyeLocation())) {
      return null;
    }
    return behind(player, target, range, true);
  }

  private @Nullable Loc standThrough(PlayerRef player, LivingRef target, double range, Predicate<BlockRef> passable,
                                     int maxBlocks) {
    if (!reachable(player, target, range) || !crossable(player.eyeLocation(), target.eyeLocation(), passable, maxBlocks)) {
      return null;
    }
    return behind(player, target, range, false);
  }

  private static boolean reachable(PlayerRef player, LivingRef target, double range) {
    if (target == null || !target.isValid() || target.isDead() || StealthShadowDecoy.isDecoy(target)) {
      return false;
    }
    Loc origin = player.location();
    return origin.sameWorld(target.location()) && origin.distanceSquared(target.location()) <= range * range;
  }

  /** Whether every solid block on the line between the eyes is accepted by {@code passable}, at most {@code maxBlocks} of them. */
  static boolean crossable(Loc from, Loc to, Predicate<BlockRef> passable, int maxBlocks) {
    Vec3 line = to.position().subtract(from.position());
    double length = line.length();
    if (length < 0.001D) {
      return true;
    }
    Vec3 step = line.normalize();
    Set<Long> crossed = new java.util.HashSet<>();
    for (double distance = 0D; distance <= length; distance += 0.25D) {
      Loc at = from.add(step.multiply(distance));
      BlockRef block = at.world().blockAt(at);
      if (block.isPassable()) {
        continue;
      }
      long key = (((long) Math.floor(at.x()) & 0x3FFFFFFL) << 38) | (((long) Math.floor(at.z()) & 0x3FFFFFFL) << 12)
          | ((long) Math.floor(at.y()) & 0xFFFL);
      if (crossed.add(key) && (!passable.test(block) || crossed.size() > maxBlocks)) {
        return false;
      }
    }
    return true;
  }

  /**
   * Shadow Steps the player behind {@code target} within the range of {@code level}, under the one Shadow Step cooldown
   * every caller shares. A free step spends no Smoke Pellet; any other takes one and refunds it if the step fails. True
   * when the step started.
   */
  public boolean stepBehind(PlayerRef player, LivingRef target, int level, boolean free) {
    return step(player, target, level, free, null, 0);
  }

  /**
   * A Shadow Step whose path may cross up to {@code maxBlocks} solid blocks that {@code passable} accepts, with no
   * sight check. The arrival is admitted as for any Shadow Step.
   */
  public boolean stepBehind(PlayerRef player, LivingRef target, int level, boolean free, Predicate<BlockRef> passable,
                             int maxBlocks) {
    return passable != null && maxBlocks >= 0 && step(player, target, level, free, passable, maxBlocks);
  }

  private boolean step(PlayerRef player, LivingRef target, int level, boolean free, @Nullable Predicate<BlockRef> passable,
                       int maxBlocks) {
    long cooldown = getStepCooldownMillis(level);
    if (!stepReady(player, level)) {
      return false;
    }
    double range = getStepRange(level);
    Loc origin = player.location();
    Loc destination = passable == null ? standBehind(player, target, range)
        : standThrough(player, target, range, passable, maxBlocks);
    if (destination != null) {
      destination = Integrations.announceTeleport(player, this, origin, destination).orElse(null);
    }
    if (destination == null || !landable(player, origin, destination, range)) {
      return false;
    }
    SmokePellet.Spent spent = free ? null : pellet.take(player);
    if (!free && spent == null) {
      return false;
    }
    Id pelletKind = spent == null ? null : spent.kind();

    Loc landing = destination;
    if (StealthFx.blink(player, landing)) {
      landed(player, target, origin, landing, level, cooldown, pelletKind);
      return true;
    }
    UUID id = player.uuid();
    stepsInFlight.add(id);
    CompletableFuture<Boolean> teleport;
    try {
      teleport = player.teleport(landing, TeleportCause.PLUGIN);
    } catch (RuntimeException failed) {
      stepsInFlight.remove(id);
      if (spent != null) {
        pellet.refund(player, spent);
      }
      return false;
    }
    teleport.whenComplete((Boolean moved, Throwable failure) -> {
      if (!AdaptApi.scheduler().runEntity(player, () -> {
        stepsInFlight.remove(id);
        if (failure != null || !Boolean.TRUE.equals(moved) || !isRuntimeRegistered()) {
          if (spent != null) {
            pellet.refund(player, spent);
          }
          return;
        }
        landed(player, target, origin, landing, level, cooldown, pelletKind);
      })) {
        stepsInFlight.remove(id);
      }
    });
    return true;
  }

  private void landed(PlayerRef player, LivingRef target, Loc origin, Loc landing, int level, long cooldown,
                      @Nullable Id pelletKind) {
    stepCooldowns.mark(player.uuid(), cooldown);
    smoke.release(player, origin.add(0, 1.0D, 0), getSmokeRadius(level), getConfig().stepSmokePulses);
    if (StealthExecution.isExecutable(player, target)) {
      for (Adaptation<?> upgrade : getSkill().getUpgrades()) {
        if (upgrade instanceof DeathMark mark) {
          mark.open(player, target, getConfig().openingWindowMillis);
        }
      }
    }
    cue(origin.add(0, 1.0D, 0), FxCue.of(StealthDeclarations.cue("shadow_step")), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.particle(Particles.SMOKE, 1, 0, -0.76D, 0, 0.06D, 0.005D));
    StealthFx.stepPulse(player);
    addStat(player, "stealth.phantom-decoy.shadow-steps", 1);
    for (DecoyListener listener : DECOY_LISTENERS) {
      listener.stepped(player, target, landing, pelletKind);
    }
  }

  private MobRef lookedAt(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    EntityRef hit = eye.world().rayTraceEntity(eye.position(), eye.direction(), range, 0.3D,
        (EntityRef entity) -> entity instanceof MobRef && !entity.uuid().equals(player.uuid()));
    return hit instanceof MobRef mob ? mob : null;
  }

  /** The first safe stand behind the target's back, facing the way it faces, or null. */
  private Loc behind(PlayerRef player, LivingRef target, double range, boolean sighted) {
    Loc at = target.location();
    double yaw = Math.toRadians(at.yaw());
    Vec3 facing = new Vec3(-Math.sin(yaw), 0D, Math.cos(yaw));
    double gap = Math.max(0.6D, getConfig().stepBehindDistance + (target.width() * 0.5D));
    for (double lift = 0D; lift <= 1D; lift += 1D) {
      Loc candidate = at.add(facing.multiply(-gap)).add(0D, lift, 0D).withRotation(at.yaw(), 0F);
      BlockRef floor = candidate.world().blockAt(candidate.add(0D, -0.5D, 0D));
      if (!floor.isPassable() && RiftBlinkPath.validCandidate(player, player.location(), candidate, range + gap + 1D, 0.5D)
          && (!sighted || RiftBlinkPath.hasClearSight(target.eyeLocation(), candidate.add(0D, player.height() * 0.5D, 0D)))) {
        return candidate;
      }
    }
    return null;
  }

  private boolean landable(PlayerRef player, Loc origin, Loc destination, double range) {
    return RiftBlinkPath.validCandidate(player, origin, destination, range + getConfig().stepBehindDistance + 2D, 0.5D)
        && canInteract(player, destination) && checkRegion(player, destination);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityTargetEvent e) {
    redirect(e);
    smoke.onTarget(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    smoke.forget(e.player());
    lastSneakPress.remove(e.player().uuid());
    stepsInFlight.remove(e.player().uuid());
    REDIRECTS.remove(e.player().uuid());
    swapAnchors.remove(e.player().uuid());
    dissolveHookDecoy(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    dissolveHookDecoy(e.player().uuid());
  }

  private void dissolveHookDecoy(UUID owner) {
    EntityRef anchor = hookDecoys.remove(owner);
    StealthShadowDecoy shadowDecoy = anchor == null ? null : StealthShadowDecoy.of(getSkill());
    if (shadowDecoy != null) {
      shadowDecoy.dissolve(anchor);
    }
  }

  @Override
  public void unregister() {
    decoyKey.cancel();
    swapKey.cancel();
    decoyEvents.cancel();
    hookDecoys.clear();
    swapAnchors.clear();
    endedEarly.clear();
    smoke.close();
    swap.clear();
    stepsInFlight.clear();
    super.unregister();
  }

  /** Spawns, swaps, Shadow Step landings and ends of Phantom Decoy; override only what you watch. */
  public interface DecoyListener {
    default void spawned(PlayerRef owner, EntityRef anchor, @Nullable Id pellet) {
    }

    default void swapped(PlayerRef owner, EntityRef anchor, Loc from, Loc to) {
    }

    default void stepped(PlayerRef owner, LivingRef target, Loc at, @Nullable Id pellet) {
    }

    default void ended(PlayerRef owner, EntityRef anchor) {
    }
  }

  /** A creature attacked the owner's decoy. */
  public interface StruckListener {
    void struck(PlayerRef owner, LivingRef attacker, EntityRef decoy);
  }

  /** Where the decoy stands and how far a swap reaches; the spot must already be admitted by the caller. */
  public interface Placement {
    @Nullable Loc spot(PlayerRef player);

    double swapRange(PlayerRef player, double base);
  }

  private record Redirect(LivingRef standIn, Loc center, double radius, long until) {
  }

  public int getDecoyTicks(int level) {
    return Math.max(20, getConfig().decoyTicksBase + (level * getConfig().decoyTicksPerLevel));
  }

  double getSmokeRadius(int level) {
    return getConfig().smokeRadiusBase + (level * getConfig().smokeRadiusPerLevel);
  }

  long getCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumCooldownMillis,
        getConfig().cooldownMillisBase - (level * getConfig().cooldownMillisPerLevel));
  }

  public double getStepRange(int level) {
    return getConfig().stepRangeBase + (level * getConfig().stepRangePerLevel);
  }

  long getStepCooldownMillis(int level) {
    return (long) Math.max(getConfig().minimumStepCooldownMillis,
        getConfig().stepCooldownMillisBase - (level * getConfig().stepCooldownMillisPerLevel));
  }

  @ConfigDescription("A Smoke Pellet leaves a decoy you can swap places with, or steps you behind a creature that cannot see you.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Decoy lifetime before level scaling, in ticks.", impact = "Higher values keep the decoy and its smoke longer.")
    int decoyTicksBase = 80;
    @ConfigDoc(value = "Decoy lifetime added per level, in ticks.", impact = "Higher values reward higher levels more.")
    int decoyTicksPerLevel = 40;
    @ConfigDoc(value = "Radius around the decoy that it pulls aggro from, in blocks.", impact = "Higher values pull mobs from farther away.")
    double aggroRadius = 12;
    @ConfigDoc(value = "Smoke cloud radius before level scaling, in blocks.", impact = "Higher values hide more around the decoy.")
    double smokeRadiusBase = 2.5;
    @ConfigDoc(value = "Smoke cloud radius added per level, in blocks.", impact = "Higher values reward higher levels more.")
    double smokeRadiusPerLevel = 0.75;
    @ConfigDoc(value = "Time between decoys before level scaling, in milliseconds.", impact = "Higher values make decoys rarer.")
    double cooldownMillisBase = 20000;
    @ConfigDoc(value = "Cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels spawn decoys more often.")
    double cooldownMillisPerLevel = 4000;
    @ConfigDoc(value = "Shortest time between decoys, in milliseconds.", impact = "Lower values allow more frequent decoys.")
    double minimumCooldownMillis = 6000;
    @ConfigDoc(value = "Farthest the decoy can be for a swap, in blocks.", impact = "Higher values let you swap from farther away.")
    double swapRange = 48;
    @ConfigDoc(value = "Time between two swaps, in milliseconds.", impact = "Lower values let you swap back and forth faster.")
    long swapCooldownMillis = 1000;
    @ConfigDoc(value = "Shadow Step range before level scaling, in blocks.", impact = "Higher values let you step to farther creatures.")
    double stepRangeBase = 4;
    @ConfigDoc(value = "Shadow Step range added per level, in blocks.", impact = "Higher values reward higher levels more.")
    double stepRangePerLevel = 4;
    @ConfigDoc(value = "Time between Shadow Steps before level scaling, in milliseconds.", impact = "Higher values make steps rarer.")
    double stepCooldownMillisBase = 25000;
    @ConfigDoc(value = "Shadow Step cooldown removed per level, in milliseconds.", impact = "Higher values let higher levels step more often.")
    double stepCooldownMillisPerLevel = 5000;
    @ConfigDoc(value = "Shortest time between Shadow Steps, in milliseconds.", impact = "Lower values allow more frequent steps.")
    double minimumStepCooldownMillis = 5000;
    @ConfigDoc(value = "Gap kept behind the target's back on landing, in blocks.", impact = "Higher values land you farther from the target.")
    double stepBehindDistance = 0.8;
    @ConfigDoc(value = "Smoke pulses left where you vanish.", impact = "Higher values keep the smoke longer.")
    int stepSmokePulses = 4;
    @ConfigDoc(value = "Time after a Shadow Step in which your first hit on the target is a Death Mark opening, in milliseconds.", impact = "Higher values give more time to strike.")
    long openingWindowMillis = 2000;
  }
}
