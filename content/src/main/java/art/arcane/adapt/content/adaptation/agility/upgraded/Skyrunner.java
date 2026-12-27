package art.arcane.adapt.content.adaptation.agility.upgraded;

import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.AgilityDeclarations;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.adaptation.agility.AgilityAirDash;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.adaptation.agility.AgilityStamina;
import art.arcane.adapt.content.adaptation.agility.AgilitySuperJump;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.agility.WallJumpKernel;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerGameModeChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Wall Jump, Super Jump and Air Dash fused: leaving the ground fills the mid-air charges, spent by a wall jump, a
 * mid-air high jump, an air dash or a grapple of the {@link GrapplingLine}, and latching onto a wall gives one back a
 * few times before you land. Sneaking on the ground still charges a high jump. The wall latch needs the gravity
 * attribute and the high jump the jump strength attribute, which Adapt emulates where the server lacks them.
 */
public class Skyrunner extends SkillUpgrade<Skyrunner.Config> {
  public static final Id ID = Id.adapt("agility/upgrade/skyrunner");
  private static final Map<Id, Predicate<PlayerRef>> LATCH_YIELDS = new ConcurrentHashMap<>();
  private static final Map<Id, Predicate<PlayerRef>> LATCH_HOLDS = new ConcurrentHashMap<>();
  private static final Map<Id, Predicate<PlayerRef>> WALL_JUMP_CLAIMS = new ConcurrentHashMap<>();
  private static final Map<Id, GrappleHook> GRAPPLE_HOOKS = new ConcurrentHashMap<>();
  private static final Map<Id, ToIntFunction<PlayerRef>> CHARGE_SOURCES = new ConcurrentHashMap<>();
  private static final List<LatchSource> LATCH_SOURCES = new CopyOnWriteArrayList<>();
  private static final List<Consumer<PlayerRef>> RELEASE_WATCHERS = new CopyOnWriteArrayList<>();
  private static final List<BiConsumer<PlayerRef, Move>> MOVE_WATCHERS = new CopyOnWriteArrayList<>();
  private static final List<Consumer<PlayerRef>> DASH_WATCHERS = new CopyOnWriteArrayList<>();

  public final Map<UUID, Integer> charges = playerState();
  private final Map<UUID, Sourced> sourced = playerState();
  private final Map<UUID, Boolean> groundGrapples = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  public final Map<UUID, Integer> wallRefreshes = playerState();
  public final AgilityWallLatch latch = new AgilityWallLatch(this, playerState());
  private final GrapplingLine grapple;
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER);
  private final MotionGrant line = MotionGrant.of(AgilityMotionIds.KERNEL_GRAPPLE);
  private final Map<UUID, Bolt> hooks = playerState();
  private final Map<UUID, BankedCharges> banked = playerState();
  private final Map<UUID, Long> freeHungerUntil = playerState();
  private Subscription chargeKey = Subscription.NONE;
  private Subscription wallKey = Subscription.NONE;

  public Skyrunner() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("feather"));
    needs(PlatformNeed.attribute(Attributes.GRAVITY), PlatformNeed.attribute(Attributes.JUMP_STRENGTH));
    grapple = registerTool(new GrapplingLine(this, playerState()));
    grapple.tieredForms().forEach(this::registerGiveItem);
    kernel.onAct(ID, this::kernelActed);
    line.onAct(ID, this::lineActed);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernels);
  }

  @Override
  protected void onRuntimeActivated() {
    chargeKey = BindingRoute.hold(this, AgilityDeclarations.SUPER_JUMP,
        (PlayerRef p) -> withAdaptedPlayer(p, () -> chargeStart(p)), (PlayerRef p) -> AgilityHighJump.remove(this, p));
    wallKey = BindingRoute.hold(this, AgilityDeclarations.WALL_JUMP, (PlayerRef p) -> {
      if (!MotionGrant.live() && !p.isOnGround() && airborneEligible(p) && canLatch()) {
        hold(p);
      }
    }, (PlayerRef p) -> {
      if (!MotionGrant.live() && latch.latched(p.uuid())) {
        int level = getActiveLevel(p);
        if (level > 0 && !p.isOnGround() && airborneEligible(p)) {
          wallJump(p, level);
        } else {
          latch.release(p);
        }
      }
    });
  }

  @Override
  public void unregister() {
    chargeKey.cancel();
    wallKey.cancel();
    super.unregister();
    kernel.clear(ID);
    line.clear(ID);
    for (Bolt hook : hooks.values()) {
      hook.remove();
    }
    hooks.clear();
  }

  private void grantKernels(PlayerRef p) {
    int level = getActiveLevel(p);
    Map<String, Double> scalars = new HashMap<>(WallJumpKernel.scalars(p));
    scalars.put("jump", getWallJumpVelocity(level));
    scalars.put("airJump", AgilityHighJump.launchVelocity(getHighJumpHeight(level)));
    scalars.put("speed", getDashForce(level));
    scalars.put("lift", getConfig().dashUpwardLift);
    scalars.put("yieldSneak", AgilityDash.yielded(p) ? 1.0D : 0.0D);
    scalars.put("plantLatch", LATCH_SOURCES.isEmpty() ? 0.0D : 1.0D);
    scalars.put("holdLatch", latchHeld(p) ? 1.0D : 0.0D);
    AgilityDash.homingScalars(p, scalars);
    kernel.sync(p, ID, new MotionTuning(level, scalars));
    line.sync(p, ID, new MotionTuning(level, Map.of(
        "range", getGrappleRange(level) + reachBonus(p),
        "reel", getReelSpeed(level),
        "maxTicks", (double) getConfig().maxReelTicks)));
  }

  /** Sends the player's predicted Skyrunner tuning again now; nothing while the kernel is not granted. */
  public void regrant(PlayerRef p) {
    if (kernel.granted(p.uuid())) {
      grantKernels(p);
    }
  }

  private void kernelMove(PlayerRef p) {
    UUID id = p.uuid();
    int level = getActiveLevel(p);
    if (level <= 0 || !kernel.granted(id)) {
      return;
    }
    int full = getMidAirCharges(level);
    if (p.isOnGround()) {
      wallRefreshes.remove(id);
      dropCharges(id);
      if (kernel.state(p).charges() != full) {
        kernel.charge(p, full, 0);
      }
    } else if (!charges.containsKey(id)) {
      takeOff(p, full);
    }
    int lineCharge = grapple.is(p.inventory().mainHand()) && (p.isOnGround() || charges.getOrDefault(id, 0) > 0)
        ? 1 : 0;
    if (line.state(p).charges() != lineCharge && line.state(p).phase() != AgilityKernels.SWINGING) {
      line.charge(p, lineCharge, 0);
    }
  }

  private void kernelActed(PlayerRef p, MotionResult result) {
    UUID id = p.uuid();
    int level = getActiveLevel(p);
    if (level <= 0 || result.cue() == null) {
      return;
    }
    Id played = result.cue().id();
    int full = getMidAirCharges(level);
    if (played.equals(AgilityMotionIds.CUE_WALL_LATCH)) {
      if (wallRefreshes.getOrDefault(id, 0) < getConfig().wallRefreshesPerJump) {
        wallRefreshes.merge(id, 1, Integer::sum);
        regain(p, 1);
      }
      // A hold that began since the last pulse must reach the kernel before the latch slips or the kick spends.
      grantKernels(p);
      return;
    }
    if (played.equals(AgilityMotionIds.CUE_WALL_KICK) && result.chargeSpend() <= 0) {
      addStat(p, "agility.skyrunner.wall-jumps", 1);
      released(p);
      moved(p, Move.WALL_JUMP);
      return;
    }
    if (result.chargeSpend() <= 0) {
      return;
    }
    int left = Math.max(0, result.state().charges() - result.chargeSpend());
    store(id, left);
    HudStatus.charges(id, this, left, full);
    cue(p, MutationCue.WORK);
    if (played.equals(AgilityMotionIds.CUE_WALL_KICK)) {
      addStat(p, "agility.skyrunner.wall-jumps", 1);
      released(p);
      moved(p, Move.WALL_JUMP);
    } else if (played.equals(AgilityMotionIds.CUE_SKY_BEAT)) {
      p.setFallDistance(0F);
      addStat(p, "agility.skyrunner.air-jumps", 1);
      moved(p, Move.AIR_JUMP);
    } else if (played.equals(AgilityMotionIds.CUE_DASH)) {
      spendDashHunger(p);
      addStat(p, "agility.skyrunner.dashes", 1);
      moved(p, Move.DASH);
      Vec3 thrown = result.velocity() == null ? Vec3.ZERO : result.velocity().withY(0);
      AgilityDash.dashed(p, thrown.lengthSquared() > 1.0E-6D ? thrown.normalize() : Vec3.ZERO, true);
    }
  }

  private void lineActed(PlayerRef p, MotionResult result) {
    if (result.cue() == null || getActiveLevel(p) <= 0) {
      return;
    }
    UUID id = p.uuid();
    if (result.cue().id().equals(AgilityMotionIds.CUE_GRAPPLE_RELEASE)) {
      Bolt hook = hooks.remove(id);
      if (hook != null) {
        hook.remove();
      }
      return;
    }
    if (!result.cue().id().equals(AgilityMotionIds.CUE_GRAPPLE_FIRE)) {
      return;
    }
    Vec3 anchor = result.state().memory();
    if (!grapple.is(p.inventory().mainHand())) {
      letGo(p);
      return;
    }
    if (!grapple.mayHook(p, anchor, p.world().blockAt(new Loc(p.world(), anchor.x(), anchor.y(), anchor.z())))) {
      grapple.refuse(p, GrapplingLine.PROTECTED);
      letGo(p);
      return;
    }
    if (!freeHook(p) && !spendGrappleCharge(p)) {
      grapple.refuse(p, GrapplingLine.NO_CHARGES);
      letGo(p);
      return;
    }
    if (!skipDurability(p, p.inventory().mainHand())) {
      damageHand(p, getConfig().grappleDurabilityCost);
    }
    grappled(p);
    reelStarted(p, new Loc(p.world(), anchor.x(), anchor.y(), anchor.z()));
    p.setFallDistance(0F);
    Loc eye = p.eyeLocation();
    Vec3 toward = anchor.subtract(eye.position());
    double distance = toward.length();
    if (distance > 1.0E-3D) {
      BoltPort.current().fire(p, eye, toward.multiply(Math.min(3.0D, distance) / distance),
          BoltSpec.builder(AdaptIds.EntityStyles.HOOK).gravity(0.0D).drag(0.0D).pins()
              .lifetimeTicks(getConfig().maxReelTicks + 20).build())
          .ifPresent((Bolt hook) -> {
            Bolt before = hooks.put(id, hook);
            if (before != null) {
              before.remove();
            }
          });
    }
  }

  /** Ends a kernel swing the server refused or that no longer applies, with no line charge left behind. */
  private void letGo(PlayerRef p) {
    line.charge(p, 0, 0);
    MotionLedger.port().enter(p, AgilityMotionIds.KERNEL_GRAPPLE, AgilityKernels.IDLE, Vec3.ZERO);
    Bolt hook = hooks.remove(p.uuid());
    if (hook != null) {
      hook.remove();
    }
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.f(getHighJumpHeight(level), 2), 1);
    statLore(v, Format.f(getDashForce(level) * 20D, 1), 2);
    statLore(v, Format.f(getWallJumpVelocity(level), 2), 3);
    statLore(v, getMidAirCharges(level), 4);
    statLore(v, Format.f(getGrappleRange(level), 0), 5);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (MotionGrant.live()) {
      kernelMove(p);
      return;
    }
    UUID id = p.uuid();
    boolean groundNow = p.isOnGround();
    Boolean previousGround = wasOnGround.put(id, groundNow);
    boolean groundBefore = previousGround == null ? groundNow : previousGround;
    if (groundNow) {
      if (!groundBefore || charges.containsKey(id) || latch.latched(id)) {
        land(p);
      }
      return;
    }

    if (!airborneEligible(p)) {
      return;
    }
    int level = getActiveLevel(p);
    if (level <= 0) {
      land(p);
      return;
    }
    if (groundBefore) {
      wallRefreshes.remove(id);
      takeOff(p, getMidAirCharges(level));
    }
    boolean holdingWall = BindingRoute.vanilla(p, AgilityDeclarations.WALL_JUMP)
        ? p.isSneaking() : BindingRoute.down(p, AgilityDeclarations.WALL_JUMP);
    if (holdingWall && canLatch()) {
      hold(p);
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }

    boolean jump = BindingRoute.vanilla(p, AgilityDeclarations.SUPER_JUMP);
    if (MotionGrant.live() || p.isOnGround()) {
      if (jump) {
        if (e.isSneaking()) {
          chargeStart(p);
        } else {
          AgilityHighJump.remove(this, p);
        }
      }
      return;
    }

    boolean wall = BindingRoute.vanilla(p, AgilityDeclarations.WALL_JUMP);
    if (!e.isSneaking()) {
      if (wall && latch.latched(p.uuid())) {
        wallJump(p, level);
      }
      return;
    }

    if (!airborneEligible(p) || (wall && canLatch() && hold(p)) || !jump || latch.latched(p.uuid())
        || KineticsMeteorCadence.claimsSneak(p)) {
      return;
    }
    if (canHighJump() && spend(p)) {
      double height = getHighJumpHeight(level);
      AgilityHighJump.airJump(p, height);
      wings(p, false, true);
      cue(p, MutationCue.WORK);
      addStat(p, "agility.skyrunner.air-jumps", 1);
      moved(p, Move.AIR_JUMP);
    }
  }

  private void wings(PlayerRef player, boolean fold, boolean air) {
    Vec3 velocity = player.velocity().withY(0);
    Vec3 facing = velocity.lengthSquared() > 0.001 ? velocity.normalize() : AgilityDash.direction(player);
    Vec3 forward = facing == null ? new Vec3(0, 0, 1) : facing;
    FxCue effect = new FxCue(fold ? AgilityMotionIds.CUE_SKY_FOLD : AgilityMotionIds.CUE_SKY_BEAT,
        FxArgs.builder().vector("direction", forward).flag("air", air).build());
    Fx.cue(this, player, effect, FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, fx -> {
      Vec3 side = forward.cross(Vec3.UP);
      for (int sign : new int[]{-1, 1}) {
        for (int i = 0; i < (fold ? 2 : 4); i++) {
          double reach = fold ? 0.14 + i * 0.07 : 0.2 + i * 0.16;
          Vec3 tip = side.multiply(sign * reach).subtract(forward.multiply(0.12 + i * 0.1));
          fx.particle(Particles.END_ROD, 1, tip.x(), 0.1 + i * i * 0.035, tip.z(), 0, 0);
        }
      }
      fx.sound(fold ? Sounds.ITEM_ARMOR_EQUIP_ELYTRA : Sounds.ENTITY_PHANTOM_FLAP, 0.23F, air ? 1.75F : 1.4F);
    });
  }

  /** The ground charge of the mid-air high jump, which sneak or the Super Jump binding starts. */
  private void chargeStart(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level > 0 && p.isOnGround() && canHighJump()) {
      AgilityHighJump.apply(this, p, AgilitySuperJump.scaledHeight(p, getHighJumpHeight(level)));
      wings(p, true, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (AgilitySuperJump.charging(p) && canHighJump() && getActiveLevel(p) > 0) {
      wings(p, false, false);
      moved(p, Move.HIGH_JUMP);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (e.action() != InteractAction.LEFT_CLICK_AIR || MotionGrant.live()) {
      return;
    }

    PlayerRef p = e.player();
    withAdaptedPlayer(p, () -> dash(p));
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    land(e.player());
    grapple.release(e.player());
    forget(e.player().uuid());
  }

  private void forget(UUID id) {
    wasOnGround.remove(id);
    banked.remove(id);
    freeHungerUntil.remove(id);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    lineOff(e.player());
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    lineOff(e.player());
    banked.remove(e.player().uuid());
  }

  /** A teleport or world change ends any grapple: the hook stays where it was. */
  private void lineOff(PlayerRef p) {
    grapple.release(p);
    if (MotionGrant.live() && line.state(p).phase() == AgilityKernels.SWINGING) {
      letGo(p);
    }
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    land(e.player());
    grapple.release(e.player());
    banked.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerGameModeChangeEvent e) {
    GameMode mode = e.newGameMode();
    if (mode != GameMode.SURVIVAL && mode != GameMode.ADVENTURE) {
      land(e.player());
      grapple.release(e.player());
    }
  }

  /**
   * Spends a charge for a grapple: from the ground the next airtime starts one charge short, in the air one charge is
   * spent; false when none is left.
   */
  boolean spendGrappleCharge(PlayerRef p) {
    if (p.isOnGround()) {
      groundGrapples.put(p.uuid(), true);
      return true;
    }
    return spend(p);
  }

  /** Fills the normal mid-air charges wherever the player is; one who holds more than the maximum keeps them. */
  public void fillCharges(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    int full = getMidAirCharges(level);
    if (charges.containsKey(p.uuid())) {
      regain(p, full);
    } else {
      startAirtime(p, full, full);
    }
  }

  /** Fills an airborne holder's mid-air charges; false on the ground, without Skyrunner or with them already full. */
  public boolean refreshCharge(PlayerRef p) {
    int level = getActiveLevel(p);
    return level > 0 && !p.isOnGround() && charges.containsKey(p.uuid()) && regain(p, getMidAirCharges(level));
  }

  /** Gives back one airborne holder's mid-air charge up to full; false on the ground, without Skyrunner or when full. */
  public boolean refundCharge(PlayerRef p) {
    return getActiveLevel(p) > 0 && !p.isOnGround() && charges.containsKey(p.uuid()) && regain(p, 1);
  }

  /** Adds one mid-air charge up to full; false on the ground, without Skyrunner or when already full. */
  public boolean grantCharge(PlayerRef p) {
    return refundCharge(p);
  }

  /**
   * Banks {@code extra} charges above {@link #getMidAirCharges} for the player's next take-off before
   * {@code untilMillis}; death, logout and a world change drop them.
   */
  public void bonusCharges(PlayerRef p, int extra, long untilMillis) {
    if (extra <= 0) {
      banked.remove(p.uuid());
      return;
    }
    banked.put(p.uuid(), new BankedCharges(extra, untilMillis));
  }

  /**
   * Adds what {@code extra} returns above {@link #getMidAirCharges} at every take-off; report a change to
   * {@link AgilityDash#extraChargesChanged}.
   */
  public static Subscription chargeSource(Id source, ToIntFunction<PlayerRef> extra) {
    CHARGE_SOURCES.put(source, extra);
    return () -> CHARGE_SOURCES.remove(source, extra);
  }

  /** Moves an airborne player's charges by what their sources gained or lost and sends the predicted tuning again. */
  public void recountSources(PlayerRef p) {
    UUID id = p.uuid();
    int extra = fromSources(p);
    Sourced before = sourced.getOrDefault(id, Sourced.NONE);
    Integer held = charges.get(id);
    if (held != null && extra != before.given() && !p.isOnGround()) {
      int change = Math.max(extra - before.given(), -before.left());
      sourced.put(id, new Sourced(extra, before.left() + change));
      setCharges(p, held + change, getMidAirCharges(getActiveLevel(p)));
    }
    regrant(p);
  }

  private static int fromSources(PlayerRef p) {
    int extra = 0;
    for (ToIntFunction<PlayerRef> source : CHARGE_SOURCES.values()) {
      extra += Math.max(0, source.applyAsInt(p));
    }
    return extra;
  }

  private void takeOff(PlayerRef p, int full) {
    UUID id = p.uuid();
    startAirtime(p, (groundGrapples.remove(id) == null ? full : full - 1) + takeBanked(id), full);
  }

  private void startAirtime(PlayerRef p, int normal, int full) {
    int extra = fromSources(p);
    sourced.put(p.uuid(), new Sourced(extra, extra));
    setCharges(p, normal + extra, full);
  }

  /**
   * Gives back up to {@code count} normal charges without lowering what the player holds; false when that adds none.
   * Extras standing in for a charge given back turn into normal ones, so it stays when their source ends.
   */
  private boolean regain(PlayerRef p, int count) {
    UUID id = p.uuid();
    int full = getMidAirCharges(getActiveLevel(p));
    int held = charges.getOrDefault(id, 0);
    int next = Math.max(held, Math.min(full, held + count));
    sourced.computeIfPresent(id, (UUID key, Sourced from) -> {
      int normal = held - from.left();
      return new Sourced(from.given(), next - Math.max(normal, Math.min(full, normal + count)));
    });
    if (next == held) {
      return false;
    }
    setCharges(p, next, full);
    return true;
  }

  /** Normal charges are spent before the extras, so no more extras are left than charges are held. */
  private @Nullable Integer store(UUID id, int held) {
    sourced.computeIfPresent(id, (UUID key, Sourced from) -> new Sourced(from.given(), Math.min(from.left(), held)));
    return charges.put(id, held);
  }

  private void dropCharges(UUID id) {
    sourced.remove(id);
    if (charges.remove(id) != null) {
      HudStatus.clear(id, this, HudGlyph.CHARGES);
    }
  }

  private int takeBanked(UUID id) {
    BankedCharges bank = banked.remove(id);
    return bank == null || System.currentTimeMillis() >= bank.untilMillis() ? 0 : bank.extra();
  }

  /** Air dashes cost the player no hunger until {@code untilMillis}. */
  public void freeHunger(UUID player, long untilMillis) {
    freeHungerUntil.put(player, untilMillis);
  }

  private void spendDashHunger(PlayerRef p) {
    Long until = freeHungerUntil.get(p.uuid());
    if (until != null && System.currentTimeMillis() < until) {
      return;
    }
    freeHungerUntil.remove(p.uuid());
    AgilityStamina.spend(p, getConfig().dashHungerCost);
  }

  void grappled(PlayerRef p) {
    cue(p, MutationCue.WORK);
    addStat(p, "agility.skyrunner.grapples", 1);
  }

  private void dash(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level <= 0 || !AgilityDash.eligible(p) || latch.latched(p.uuid())) {
      return;
    }

    Vec3 direction = AgilityDash.direction(p);
    if (direction == null || charges.getOrDefault(p.uuid(), 0) <= 0) {
      return;
    }
    if (p.foodLevel() <= 0) {
      AgilityAirDash.refuseHungry(this, p);
      return;
    }
    if (AgilityDash.yielded(p)) {
      return;
    }
    spend(p);

    spendDashHunger(p);
    AgilityDash.launch(this, p, direction, getDashForce(level), getConfig().dashUpwardLift);
    cue(p, MutationCue.WORK);
    addStat(p, "agility.skyrunner.dashes", 1);
    moved(p, Move.DASH);
    AgilityDash.dashed(p, direction, true);
  }

  /** Has the latch give way to {@code owner} while {@code when} holds for the player; a null {@code when} ends it. */
  public static void yieldLatch(Id owner, @Nullable Predicate<PlayerRef> when) {
    if (when == null) {
      LATCH_YIELDS.remove(owner);
    } else {
      LATCH_YIELDS.put(owner, when);
    }
  }

  private static boolean latchYielded(PlayerRef p) {
    return anyAccepts(LATCH_YIELDS, p);
  }

  /**
   * While {@code when} holds for the player the latch never slips off its wall and a jump off it spends no charge; a
   * null {@code when} ends it. With kernels live the predicted latch keeps its phase without touching the velocity, so
   * the owner drives vertical motion; the kernel reads the hold at each latch and on the regular pulse.
   */
  public static void holdLatch(Id owner, @Nullable Predicate<PlayerRef> when) {
    if (when == null) {
      LATCH_HOLDS.remove(owner);
    } else {
      LATCH_HOLDS.put(owner, when);
    }
  }

  private static boolean latchHeld(PlayerRef p) {
    return anyAccepts(LATCH_HOLDS, p);
  }

  /**
   * Hands a jump off the latch to {@code claim} instead of Skyrunner's wall jump; the claimer launches the player itself.
   * Server path only: a predicted wall kick cannot be taken back.
   */
  public static Subscription claimWallJump(Id source, Predicate<PlayerRef> claim) {
    WALL_JUMP_CLAIMS.put(source, claim);
    return () -> WALL_JUMP_CLAIMS.remove(source, claim);
  }

  /** Adds latch surfaces beside the solid blocks the latch already takes. */
  public static Subscription latchSource(LatchSource source) {
    LATCH_SOURCES.add(source);
    return () -> LATCH_SOURCES.remove(source);
  }

  private static boolean latchSourceAccepts(PlayerRef p, BlockRef block) {
    for (LatchSource source : LATCH_SOURCES) {
      if (source.latches(p, block)) {
        return true;
      }
    }
    return false;
  }

  /** Called when the player lets go of the wall latch by a jump or a release, never on damage or a world change. */
  public static Subscription onLatchRelease(Consumer<PlayerRef> watcher) {
    RELEASE_WATCHERS.add(watcher);
    return () -> RELEASE_WATCHERS.remove(watcher);
  }

  /** Calls {@code watcher} on the player's thread when a Skyrunner air dash starts, on the server and kernel paths. */
  public static Subscription onDash(Consumer<PlayerRef> watcher) {
    DASH_WATCHERS.add(watcher);
    return () -> DASH_WATCHERS.remove(watcher);
  }

  /** Called as a Skyrunner wall jump, mid-air or ground high jump, or air dash starts, on the kernel and the server path. */
  public static Subscription onMove(BiConsumer<PlayerRef, Move> watcher) {
    MOVE_WATCHERS.add(watcher);
    return () -> MOVE_WATCHERS.remove(watcher);
  }

  /** Registers {@code hook} as {@code owner}'s extension of the grappling line; a null hook removes it. */
  public static void grappleHook(Id owner, @Nullable GrappleHook hook) {
    if (hook == null) {
      GRAPPLE_HOOKS.remove(owner);
    } else {
      GRAPPLE_HOOKS.put(owner, hook);
    }
  }

  static double reachBonus(PlayerRef p) {
    double bonus = 0D;
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      bonus += Math.max(0D, hook.reachBonus(p));
    }
    return bonus;
  }

  static boolean freeHook(PlayerRef p) {
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      if (hook.freeHook(p)) {
        return true;
      }
    }
    return false;
  }

  static boolean skipDurability(PlayerRef p, ItemRef line) {
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      if (hook.skipDurability(p, line)) {
        return true;
      }
    }
    return false;
  }

  static boolean hooksEntity(PlayerRef p, LivingRef target) {
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      if (hook.hookEntity(p, target)) {
        return true;
      }
    }
    return false;
  }

  static boolean rehooks(PlayerRef p) {
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      if (hook.rehook(p)) {
        return true;
      }
    }
    return false;
  }

  static void reelStarted(PlayerRef p, Loc arrival) {
    for (GrappleHook hook : GRAPPLE_HOOKS.values()) {
      hook.reelStarted(p, arrival);
    }
  }

  private static boolean anyAccepts(Map<Id, Predicate<PlayerRef>> predicates, PlayerRef p) {
    if (predicates.isEmpty()) {
      return false;
    }
    for (Predicate<PlayerRef> when : predicates.values()) {
      if (when.test(p)) {
        return true;
      }
    }
    return false;
  }

  private static void released(PlayerRef p) {
    for (Consumer<PlayerRef> watcher : RELEASE_WATCHERS) {
      AdaptApi.scheduler().runEntity(p, () -> watcher.accept(p));
    }
  }

  private static void moved(PlayerRef p, Move move) {
    if (move == Move.DASH) {
      for (Consumer<PlayerRef> watcher : DASH_WATCHERS) {
        AdaptApi.scheduler().runEntity(p, () -> watcher.accept(p));
      }
    }
    for (BiConsumer<PlayerRef, Move> watcher : MOVE_WATCHERS) {
      AdaptApi.scheduler().runEntity(p, () -> watcher.accept(p, move));
    }
  }

  private boolean hold(PlayerRef p) {
    if (latchYielded(p)) {
      latch.release(p);
      return true;
    }
    BlockRef wall = latch.findWall(p, (BlockRef block) -> latchSourceAccepts(p, block));
    if (wall == null && latchHeld(p)) {
      wall = latch.wall(p.uuid());
    }
    if (wall == null) {
      latch.release(p);
      return false;
    }
    if (latch.hold(p, wall) && wallRefreshes.getOrDefault(p.uuid(), 0) < getConfig().wallRefreshesPerJump) {
      wallRefreshes.merge(p.uuid(), 1, Integer::sum);
      regain(p, 1);
    }
    return true;
  }

  private void wallJump(PlayerRef p, int level) {
    BlockRef wall = latch.wall(p.uuid());
    double scale = latch.releaseScale(p);
    boolean held = latchHeld(p);
    if (latch.release(p)) {
      released(p);
    }
    if (wall == null || anyAccepts(WALL_JUMP_CLAIMS, p) || (!held && !spend(p))) {
      return;
    }

    p.setVelocity(p.velocity().withY(getWallJumpVelocity(level) * scale));
    latch.kick(p, wall, 1.2F);
    cue(p, MutationCue.WORK);
    addStat(p, "agility.skyrunner.wall-jumps", 1);
    moved(p, Move.WALL_JUMP);
  }

  public void setCharges(PlayerRef p, int count, int full) {
    UUID id = p.uuid();
    int next = Math.max(0, count);
    Integer previous = store(id, next);
    kernel.charge(p, next, 0);
    HudStatus.charges(id, this, next, full);
    if (previous != null && next > previous) {
      cue(p, MutationCue.BOON);
    }
  }

  private boolean spend(PlayerRef p) {
    UUID id = p.uuid();
    int left = charges.getOrDefault(id, 0);
    if (left <= 0) {
      return false;
    }
    grapple.release(p);
    setCharges(p, left - 1, getMidAirCharges(getActiveLevel(p)));
    return true;
  }

  private void land(PlayerRef p) {
    UUID id = p.uuid();
    latch.release(p);
    wallRefreshes.remove(id);
    if (!p.isOnGround()) {
      groundGrapples.remove(id);
    }
    dropCharges(id);
  }

  private static boolean airborneEligible(PlayerRef p) {
    GameMode mode = p.gameMode();
    return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)
        && !p.isFlying() && !p.isGliding() && !p.isSwimming() && p.vehicle() == null;
  }

  private static boolean canLatch() {
    return PlatformNeed.usable(AgilityWallLatch.NEEDS);
  }

  private static boolean canHighJump() {
    return PlatformNeed.usable(List.of(PlatformNeed.attribute(Attributes.JUMP_STRENGTH)));
  }

  double getHighJumpHeight(int level) {
    return getConfig().highJumpHeightBase + (level * getConfig().highJumpHeightPerLevel);
  }

  double getDashForce(int level) {
    return getConfig().dashForceBase + (level * getConfig().dashForcePerLevel);
  }

  double getWallJumpVelocity(int level) {
    return getConfig().wallJumpVelocityBase + (level * getConfig().wallJumpVelocityPerLevel);
  }

  public int getMidAirCharges(int level) {
    return Math.max(1, Math.min(getConfig().maxMidAirCharges,
        getConfig().midAirChargesBase + (Math.max(1, level) - 1) * getConfig().midAirChargesPerLevel));
  }

  double getGrappleRange(int level) {
    return getConfig().grappleRangeBase + (level * getConfig().grappleRangePerLevel);
  }

  double getReelSpeed(int level) {
    return getConfig().reelSpeedBase + (Math.max(1, level) * getConfig().reelSpeedPerLevel);
  }

  /** A Skyrunner move a pair can watch through {@link #onMove}; HIGH_JUMP is the charged jump off the ground. */
  public enum Move { WALL_JUMP, AIR_JUMP, HIGH_JUMP, DASH }

  /** An extra surface the wall latch takes, such as a plant block. */
  @FunctionalInterface
  public interface LatchSource {
    boolean latches(PlayerRef player, BlockRef block);
  }

  /**
   * A pair's extension of the grappling line. Hook points keep Skyrunner's claim and sight checks; an entity hook adds
   * the entity as an anchor where it would otherwise block or miss.
   */
  public interface GrappleHook {
    default double reachBonus(PlayerRef p) {
      return 0D;
    }

    default boolean freeHook(PlayerRef p) {
      return false;
    }

    default boolean skipDurability(PlayerRef p, ItemRef line) {
      return false;
    }

    default boolean hookEntity(PlayerRef p, LivingRef target) {
      return false;
    }

    default boolean rehook(PlayerRef p) {
      return false;
    }

    default void reelStarted(PlayerRef p, Loc arrival) {
    }
  }

  private record BankedCharges(int extra, long untilMillis) {
  }

  /** What the charge sources gave this airtime and how much of it the player still holds. */
  private record Sourced(int given, int left) {
    private static final Sourced NONE = new Sourced(0, 0);
  }

  @ConfigDescription("Wall jump, high jump and air dash share one mid-air charge that a wall refreshes a few times per jump.")
  public static class Config extends SkillUpgrade.ToolConfig {
    @ConfigDoc(value = "High jump apex in blocks before level scaling.", impact = "Higher values make ground and mid-air high jumps rise further.")
    double highJumpHeightBase = 2.0;
    @ConfigDoc(value = "High jump apex in blocks added per level.", impact = "Higher values reward higher levels more.")
    double highJumpHeightPerLevel = 0.6;
    @ConfigDoc(value = "Upward velocity of a wall jump before level scaling, in blocks per tick.", impact = "Higher values push off walls higher.")
    double wallJumpVelocityBase = 0.7;
    @ConfigDoc(value = "Wall jump velocity added per level, in blocks per tick.", impact = "Higher values reward higher levels more.")
    double wallJumpVelocityPerLevel = 0.1;
    @ConfigDoc(value = "Air dash velocity before level scaling, in blocks per tick.", impact = "Higher values throw the dash further.")
    double dashForceBase = 0.9;
    @ConfigDoc(value = "Air dash velocity added per level, in blocks per tick.", impact = "Higher values reward higher levels more.")
    double dashForcePerLevel = 0.15;
    @ConfigDoc(value = "Upward velocity added to every air dash.", impact = "Higher values keep dashes airborne longer.")
    double dashUpwardLift = 0.12;
    @ConfigDoc(value = "Saturation and hunger spent per air dash.", impact = "Higher values make dashing drain stamina faster.")
    double dashHungerCost = 1.5;
    @ConfigDoc(value = "Walls that give back a mid-air charge before you touch the ground again.", impact = "Higher values let you climb higher up a wall.")
    int wallRefreshesPerJump = 3;
    @ConfigDoc(value = "Mid-air charges at level 1.", impact = "Higher values allow more air moves per jump.")
    int midAirChargesBase = 1;
    @ConfigDoc(value = "Mid-air charges added per level above 1.", impact = "Higher values reward higher levels more.")
    int midAirChargesPerLevel = 1;
    @ConfigDoc(value = "Most mid-air charges at any level.", impact = "Higher values allow longer chains of air moves.")
    int maxMidAirCharges = 2;
    @ConfigDoc(value = "Grappling line reach in blocks before level scaling.", impact = "Higher values hook blocks further away.")
    double grappleRangeBase = 8;
    @ConfigDoc(value = "Grappling line reach in blocks added per level.", impact = "Higher values reward higher levels more.")
    double grappleRangePerLevel = 8;
    @ConfigDoc(value = "Reel speed in blocks per tick before level scaling.", impact = "Higher values pull you to the hook faster.")
    double reelSpeedBase = 0.8;
    @ConfigDoc(value = "Reel speed in blocks per tick added per level.", impact = "Higher values reward higher levels more.")
    double reelSpeedPerLevel = 0.1;
    @ConfigDoc(value = "Share of your own momentum kept on each reel tick.", impact = "Higher values make the reel swing wider instead of pulling straight.")
    double reelMomentumCarry = 0.35;
    @ConfigDoc(value = "Upward velocity added on each reel tick while far from the hook, in blocks per tick.", impact = "Higher values arc the reel higher over ledges.")
    double reelArcLift = 0.08;
    @ConfigDoc(value = "Longest a reel pulls, in ticks.", impact = "Higher values let a reel run longer before it lets go.")
    int maxReelTicks = 60;
    @ConfigDoc(value = "Durability spent per grapple.", impact = "Higher values wear the line out faster.")
    int grappleDurabilityCost = 1;
  }
}
