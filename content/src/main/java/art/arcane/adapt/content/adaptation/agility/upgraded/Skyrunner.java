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
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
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

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Wall Jump, Super Jump and Air Dash fused: leaving the ground fills the mid-air charges, spent by a wall jump, a
 * mid-air high jump, an air dash or a grapple of the {@link GrapplingLine}, and latching onto a wall gives one back a
 * few times before you land. Sneaking on the ground still charges a high jump. The wall latch needs the gravity
 * attribute and the high jump the jump strength attribute, which Adapt emulates where the server lacks them.
 */
public class Skyrunner extends SkillUpgrade<Skyrunner.Config> {
  public static final Id ID = Id.adapt("agility/upgrade/skyrunner");
  private static final Map<Id, Predicate<PlayerRef>> LATCH_YIELDS = new ConcurrentHashMap<>();

  public final Map<UUID, Integer> charges = playerState();
  private final Map<UUID, Boolean> groundGrapples = playerState();
  private final Map<UUID, Boolean> wasOnGround = playerState();
  public final Map<UUID, Integer> wallRefreshes = playerState();
  public final AgilityWallLatch latch = new AgilityWallLatch(this, playerState());
  private final GrapplingLine grapple;
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_SKYRUNNER);
  private final MotionGrant line = MotionGrant.of(AgilityMotionIds.KERNEL_GRAPPLE);
  private final Map<UUID, Bolt> hooks = playerState();
  private Subscription chargeKey = Subscription.NONE;

  public Skyrunner() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("feather"));
    needs(PlatformNeed.attribute(Attributes.GRAVITY), PlatformNeed.attribute(Attributes.JUMP_STRENGTH));
    grapple = registerTool(new GrapplingLine(this, playerState()));
    kernel.onAct(ID, this::kernelActed);
    line.onAct(ID, this::lineActed);
    pulseOwners(() -> 1000L, kernel::hasGrants, (UUID id) -> MotionGrant.live(), this::grantKernels);
  }

  @Override
  protected void onRuntimeActivated() {
    chargeKey = BindingRoute.hold(this, AgilityDeclarations.SUPER_JUMP,
        (PlayerRef p) -> withAdaptedPlayer(p, () -> chargeStart(p)), (PlayerRef p) -> AgilityHighJump.remove(this, p));
  }

  @Override
  public void unregister() {
    chargeKey.cancel();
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
    kernel.sync(p, ID, new MotionTuning(level, Map.of(
        "jump", getWallJumpVelocity(level),
        "airJump", AgilityHighJump.launchVelocity(getHighJumpHeight(level)),
        "speed", getDashForce(level),
        "lift", getConfig().dashUpwardLift)));
    line.sync(p, ID, new MotionTuning(level, Map.of(
        "range", getGrappleRange(level),
        "reel", getReelSpeed(level),
        "maxTicks", (double) getConfig().maxReelTicks)));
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
      if (charges.remove(id) != null) {
        HudStatus.clear(id, this, HudGlyph.CHARGES);
      }
      if (kernel.state(p).charges() != full) {
        kernel.charge(p, full, 0);
      }
    } else if (!charges.containsKey(id)) {
      setCharges(p, groundGrapples.remove(id) == null ? full : full - 1, full);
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
        setCharges(p, Math.min(full, charges.getOrDefault(id, 0) + 1), full);
      }
      return;
    }
    if (result.chargeSpend() <= 0) {
      return;
    }
    int left = Math.max(0, result.state().charges() - result.chargeSpend());
    charges.put(id, left);
    HudStatus.charges(id, this, left, full);
    cue(p, MutationCue.WORK);
    if (played.equals(AgilityMotionIds.CUE_WALL_KICK)) {
      addStat(p, "agility.skyrunner.wall-jumps", 1);
    } else if (played.equals(AgilityMotionIds.CUE_SKY_BEAT)) {
      p.setFallDistance(0F);
      addStat(p, "agility.skyrunner.air-jumps", 1);
    } else if (played.equals(AgilityMotionIds.CUE_DASH)) {
      AgilityStamina.spend(p, getConfig().dashHungerCost);
      addStat(p, "agility.skyrunner.dashes", 1);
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
    if (!spendGrappleCharge(p)) {
      grapple.refuse(p, GrapplingLine.NO_CHARGES);
      letGo(p);
      return;
    }
    damageHand(p, getConfig().grappleDurabilityCost);
    grappled(p);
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
      int full = getMidAirCharges(level);
      setCharges(p, groundGrapples.remove(id) == null ? full : full - 1, full);
    }
    if (p.isSneaking() && canLatch()) {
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

    if (!BindingRoute.vanilla(p, AgilityDeclarations.SUPER_JUMP)) {
      return;
    }
    if (MotionGrant.live()) {
      if (!e.isSneaking()) {
        AgilityHighJump.remove(this, p);
      } else {
        chargeStart(p);
      }
      return;
    }

    if (!e.isSneaking()) {
      if (p.isOnGround()) {
        AgilityHighJump.remove(this, p);
      } else if (latch.latched(p.uuid())) {
        wallJump(p, level);
      }
      return;
    }

    if (p.isOnGround()) {
      if (canHighJump()) {
        AgilityHighJump.apply(this, p, getHighJumpHeight(level));
        wings(p, true, false);
      }
      return;
    }

    if (!airborneEligible(p) || (canLatch() && hold(p))) {
      return;
    }
    if (canHighJump() && spend(p)) {
      double height = getHighJumpHeight(level);
      AgilityHighJump.airJump(p, height);
      wings(p, false, true);
      cue(p, MutationCue.WORK);
      addStat(p, "agility.skyrunner.air-jumps", 1);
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
      AgilityHighJump.apply(this, p, getHighJumpHeight(level));
      wings(p, true, false);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (AgilitySuperJump.charging(p) && canHighJump() && getActiveLevel(p) > 0) {
      wings(p, false, false);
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
    wasOnGround.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerTeleportEvent e) {
    lineOff(e.player());
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    lineOff(e.player());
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

  /** Fills an airborne holder's mid-air charges; false on the ground, without Skyrunner or with them already full. */
  public boolean refreshCharge(PlayerRef p) {
    int level = getActiveLevel(p);
    Integer left = charges.get(p.uuid());
    if (level <= 0 || p.isOnGround() || left == null || left >= getMidAirCharges(level)) {
      return false;
    }
    int full = getMidAirCharges(level);
    setCharges(p, full, full);
    return true;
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
    spend(p);

    AgilityStamina.spend(p, getConfig().dashHungerCost);
    AgilityDash.launch(this, p, direction, getDashForce(level), getConfig().dashUpwardLift);
    cue(p, MutationCue.WORK);
    addStat(p, "agility.skyrunner.dashes", 1);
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
    for (Predicate<PlayerRef> when : LATCH_YIELDS.values()) {
      if (when.test(p)) {
        return true;
      }
    }
    return false;
  }

  private boolean hold(PlayerRef p) {
    if (latchYielded(p)) {
      latch.release(p);
      return true;
    }
    BlockRef wall = latch.findWall(p);
    if (wall == null) {
      latch.release(p);
      return false;
    }
    if (latch.hold(p, wall) && wallRefreshes.getOrDefault(p.uuid(), 0) < getConfig().wallRefreshesPerJump) {
      wallRefreshes.merge(p.uuid(), 1, Integer::sum);
      int full = getMidAirCharges(getActiveLevel(p));
      setCharges(p, Math.min(full, charges.getOrDefault(p.uuid(), 0) + 1), full);
    }
    return true;
  }

  private void wallJump(PlayerRef p, int level) {
    BlockRef wall = latch.wall(p.uuid());
    latch.release(p);
    if (wall == null || !spend(p)) {
      return;
    }

    p.setVelocity(p.velocity().withY(getWallJumpVelocity(level)));
    latch.kick(p, wall, 1.2F);
    cue(p, MutationCue.WORK);
    addStat(p, "agility.skyrunner.wall-jumps", 1);
  }

  public void setCharges(PlayerRef p, int count, int full) {
    UUID id = p.uuid();
    int next = Math.max(0, count);
    Integer previous = charges.put(id, next);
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
    if (charges.remove(id) != null) {
      HudStatus.clear(id, this, HudGlyph.CHARGES);
    }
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
