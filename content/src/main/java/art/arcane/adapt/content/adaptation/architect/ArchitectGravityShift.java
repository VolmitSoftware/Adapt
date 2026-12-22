package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.GravityPort;
import art.arcane.adapt.api.motion.Orientation;
import art.arcane.adapt.api.motion.RestoreReason;
import art.arcane.adapt.api.motion.ShiftSpec;
import art.arcane.adapt.api.motion.Turn;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.BlockClicks;
import art.arcane.adapt.content.declare.GravityDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.EngineFeature;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.WorldRef;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Turns the player's own gravity onto a wall or the ceiling with the four gravity keys; the turn toward the world floor
 * returns to world gravity. Modded servers only. */
public class ArchitectGravityShift extends SimpleAdaptation<ArchitectGravityShift.Config> {
  public static final Id ID = Id.adapt("architect/gravity_shift");
  private static final String BUDGET_KEY = "gravity-budget";

  private final Map<UUID, Shift> shifts = playerState();
  private final List<Subscription> subscriptions = new ArrayList<>();
  private final ArchitectCeilingGravity ceiling = new ArchitectCeilingGravity(ID.toString());

  public ArchitectGravityShift() {
    super(ID);
    needs(PlatformNeed.partialFeature(EngineFeature.GRAVITY_FRAMES, "ceiling turns only, by sneak-clicking a ceiling"),
        PlatformNeed.partialAttribute(Attributes.GRAVITY, "no ceiling turns"));
    registerConfiguration(ArchitectGravityShift.Config.class);
    setIcon(Id.minecraft("ender_eye"));
    setInterval(250);
  }

  @Override
  public boolean scalesPastMaxLevel() {
    return false;
  }

  @Override
  public void addStats(int level, StatLines v) {
    if (ArchitectGravityShiftRules.unlimited(budgetSeconds(level))) {
      v.addLore(TextFormat.GREEN + text("unlimited").resolve());
    } else {
      statLore(v, TextFormat.GREEN, "", (int) budgetSeconds(level), 1);
    }
    statLore(v, TextFormat.GREEN, "", (int) graceBlocks(level), 2);
    v.addLore(TextFormat.GRAY + text("lore" + (2 + level)).resolve());
  }

  @Override
  protected void onRuntimeActivated() {
    subscriptions.forEach(Subscription::cancel);
    subscriptions.clear();
    for (Binding binding : GravityDeclarations.BINDINGS) {
      subscriptions.add(BindingRoute.edges(this, binding, (PlayerRef player, KeyEdge edge) -> {
        if (edge == KeyEdge.PRESS) {
          press(player, binding);
        }
      }));
    }
  }

  void press(PlayerRef player, Binding binding) {
    press(player, ArchitectGravityShiftRules.turn(binding));
  }

  /** The current gravity frames, or the ceiling flip where the platform has none. */
  private GravityPort gravity() {
    GravityPort frames = GravityPort.current();
    return frames.available() ? frames : ceiling;
  }

  /**
   * Without gravity frames there are no gravity keys: sneaking and right-clicking the underside of a block empty-handed
   * falls up onto it, and the same click while on the ceiling drops back to world gravity.
   */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (GravityPort.current().available() || e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND
        || !player.isSneaking() || !player.inventory().mainHand().isEmpty() || BlockClicks.opensBlock(e)
        || ceiling.depth(player) == 0 && e.clickedFace() != BlockFace.DOWN) {
      return;
    }
    e.setUseBlock(UseResult.DENY);
    press(player, Turn.AHEAD);
  }

  private void press(PlayerRef player, @Nullable Turn turn) {
    GravityPort port = gravity();
    int level = getActiveLevel(player);
    if (!port.available() || turn == null || level <= 0) {
      return;
    }
    if (player.vehicle() != null || player.isSleeping() || player.isDead()) {
      return;
    }
    Shift shift = shift(player);
    long now = System.currentTimeMillis();
    boolean unlimited = ArchitectGravityShiftRules.unlimited(budgetSeconds(level));
    boolean shifted = port.depth(player) > 0;
    if (now < shift.cooldownUntil || !unlimited && shift.budgetTicks < 1.0D || !permitted(player)) {
      refuse(player);
      return;
    }
    ShiftSpec spec = new ShiftSpec(getConfig().easeTicks, ArchitectGravityShiftRules.faceReach(level, getConfig().wallReach,
        getConfig().wallReachLevel2));
    if (!port.turn(player, turn, spec)) {
      refuse(player);
      return;
    }
    if (shifted && port.depth(player) == 0) {
      returned(player, false, getConfig().easeTicks);
      return;
    }
    player.setExhaustion(player.exhaustion() + (float) getConfig().exhaustionPerShift);
    landed(player, shift, FxPriority.GAMEPLAY);
    if (!unlimited) {
      HudStatus.duration(player.uuid(), this, now, (long) (shift.budgetTicks * 50.0D));
    }
  }

  @Override
  public void onTick() {
    GravityPort port = gravity();
    if (!port.available()) {
      return;
    }
    long now = System.currentTimeMillis();
    Set<UUID> ticked = new HashSet<>();
    for (PlayerProfile profile : learnedCandidates(now)) {
      PlayerRef player = profile.player();
      if (player != null && player.isOnline()) {
        ticked.add(player.uuid());
        tick(player, port, now);
      }
    }
    for (UUID id : shifts.keySet()) {
      if (ticked.contains(id)) {
        continue;
      }
      PlayerRef player = AdaptApi.platform().host().player(id);
      if (player != null && player.isOnline() && port.depth(player) > 0) {
        returnHome(player, RestoreReason.UNLEARNED, true);
      }
      shifts.remove(id);
    }
  }

  @Override
  public boolean hasTickDemand() {
    return super.hasTickDemand() || !shifts.isEmpty();
  }

  @Override
  public void unregister() {
    GravityPort port = gravity();
    if (port.available()) {
      for (UUID id : shifts.keySet()) {
        PlayerRef player = AdaptApi.platform().host().player(id);
        if (player != null && player.isOnline() && port.depth(player) > 0) {
          port.restore(player, RestoreReason.DISABLED);
        }
      }
    }
    super.unregister();
  }

  private void tick(PlayerRef player, GravityPort port, long now) {
    Shift shift = shift(player);
    double elapsed = shift.lastTick == 0L ? 0.0D : (now - shift.lastTick) / 50.0D;
    shift.lastTick = now;
    int level = getActiveLevel(player);
    boolean shifted = port.depth(player) > 0;
    boolean unlimited = ArchitectGravityShiftRules.unlimited(budgetSeconds(Math.max(1, level)));
    if (!unlimited) {
      double max = budgetSeconds(Math.max(1, level)) * 20.0D;
      shift.budgetTicks = ArchitectGravityShiftRules.budget(shift.budgetTicks, max, elapsed, shifted, getConfig().refillRate);
    }
    if (shift.grace && !player.isOnGround()) {
      shift.airborne = true;
    } else if (shift.grace && shift.airborne) {
      shift.grace = false;
    }
    Vec3 position = player.location().position();
    if (!shifted) {
      shift.unsupported = 0.0D;
      shift.lastPosition = position;
      return;
    }
    RestoreReason reason = forcedReturn(player, shift, port.of(player), level, unlimited, position);
    shift.lastPosition = position;
    if (reason != null) {
      returnHome(player, reason, true);
      return;
    }
    if (!unlimited && !shift.warned && shift.budgetTicks <= getConfig().warningSeconds * 20.0D) {
      shift.warned = true;
      cue(player, FxCue.of(GravityDeclarations.CUE_WARN), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
          (FxEmitter fx) -> fx.sound(Sounds.BLOCK_NOTE_BLOCK_BELL, 0.6F, 0.7F));
    }
  }

  private @Nullable RestoreReason forcedReturn(PlayerRef player, Shift shift, Orientation orientation, int level, boolean unlimited,
      Vec3 position) {
    if (level <= 0) {
      return RestoreReason.UNLEARNED;
    }
    if (!unlimited && shift.budgetTicks <= 0.0D) {
      return RestoreReason.BUDGET;
    }
    if (player.vehicle() != null) {
      return RestoreReason.MOUNTED;
    }
    if (player.isSleeping()) {
      return RestoreReason.SLEEPING;
    }
    if (!permitted(player)) {
      return RestoreReason.DISABLED;
    }
    if (player.isOnGround()) {
      shift.unsupported = 0.0D;
    } else if (shift.lastPosition != null) {
      shift.unsupported += ArchitectGravityShiftRules.fallAlong(shift.lastPosition, position, orientation.down());
    }
    if (shift.unsupported > getConfig().noFloorBlocks) {
      return RestoreReason.NO_FLOOR;
    }
    WorldRef world = player.world();
    Loc at = player.location();
    if (ArchitectGravityShiftRules.beyondBuildLimits(position.y(), world.minHeight(), world.maxHeight(), getConfig().buildLimitMargin)
        || !world.isInsideBorder(position) || !world.isChunkLoaded(at.chunkX(), at.chunkZ())) {
      return RestoreReason.WORLD_EDGE;
    }
    return null;
  }

  private void returnHome(PlayerRef player, RestoreReason reason, boolean grace) {
    gravity().restore(player, reason);
    returned(player, grace, 8);
  }

  private void returned(PlayerRef player, boolean grace, int ticks) {
    Shift shift = shift(player);
    long now = System.currentTimeMillis();
    boolean waits = !masterworked(player);
    if (waits) {
      shift.cooldownUntil = now + getConfig().cooldownMillis;
    }
    shift.grace = grace || shift.grace;
    shift.airborne = false;
    shift.unsupported = 0.0D;
    shift.warned = false;
    player.setFallDistance(0.0F);
    HudStatus.clear(player.uuid(), this, HudGlyph.DURATION);
    if (waits) {
      HudStatus.cooldown(player.uuid(), this, now, getConfig().cooldownMillis);
    }
    setStorage(player, BUDGET_KEY, shift.budgetTicks);
    cue(player, warp(GravityDeclarations.CUE_HOME, ticks), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.chord(Sounds.BLOCK_CONDUIT_DEACTIVATE, 0.4F, 0.65F, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.55F));
  }

  private static FxCue warp(Id id, int ticks) {
    return new FxCue(id, FxArgs.builder().integer("ticks", Math.max(1, Math.min(200, ticks))).build());
  }

  private void landed(PlayerRef player, Shift shift, FxPriority priority) {
    player.setFallDistance(0.0F);
    shift.grace = true;
    shift.airborne = false;
    shift.unsupported = 0.0D;
    cue(player, warp(GravityDeclarations.CUE_TURN, getConfig().easeTicks), priority, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.chord(Sounds.BLOCK_CONDUIT_ACTIVATE, 0.4F, 0.55F, Sounds.BLOCK_NOTE_BLOCK_BASS, 0.5F, 0.6F));
  }

  private void refuse(PlayerRef player) {
    cue(player, FxCue.of(GravityDeclarations.CUE_REFUSE), FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fx) -> fx.sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.6F, 0.6F));
  }

  private boolean permitted(PlayerRef player) {
    return !getConfig().disabledWorlds.contains(player.world().name())
        && allows(ProtectionCheck.REGION, player, player.location(), null);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Shift shift = shifts.get(player.uuid());
    if (shift == null || !shift.grace) {
      return;
    }
    shift.grace = false;
    double damage = ArchitectGravityShiftRules.graceDamage(e.damage(), graceBlocks(Math.max(1, getActiveLevel(player))));
    if (damage <= 0.0D) {
      e.setCancelled(true);
    } else {
      e.setDamage(damage);
    }
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    PlayerRef player = e.player();
    if (gravity().available() && gravity().depth(player) > 0) {
      returnHome(player, RestoreReason.DIMENSION, true);
    }
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    GravityPort port = gravity();
    if (port.available() && port.depth(e.player()) > 0) {
      port.restore(e.player(), RestoreReason.DEATH);
    }
    Shift shift = shifts.get(e.player().uuid());
    if (shift != null) {
      shift.grace = false;
      shift.warned = false;
      shift.unsupported = 0.0D;
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    GravityPort port = gravity();
    if (port.available() && port.depth(e.player()) > 0) {
      port.restore(e.player(), RestoreReason.HOME);
    }
    Shift shift = shifts.remove(e.player().uuid());
    if (shift != null) {
      setStorage(e.player(), BUDGET_KEY, shift.budgetTicks);
    }
  }

  private Shift shift(PlayerRef player) {
    return shifts.computeIfAbsent(player.uuid(), (UUID id) -> {
      Shift created = new Shift();
      Double saved = getStorage(player, BUDGET_KEY, null);
      double seconds = budgetSeconds(Math.max(1, getActiveLevel(player)));
      created.budgetTicks = saved == null ? Math.max(0.0D, seconds) * 20.0D : saved;
      return created;
    });
  }

  private double budgetSeconds(int level) {
    return ArchitectGravityShiftRules.byLevel(level, getConfig().budgetSecondsLevel1, getConfig().budgetSecondsLevel2,
        getConfig().budgetSecondsLevel3);
  }

  private double graceBlocks(int level) {
    return ArchitectGravityShiftRules.byLevel(level, getConfig().graceBlocksLevel1, getConfig().graceBlocksLevel2,
        getConfig().graceBlocksLevel3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  private static final class Shift {
    double budgetTicks;
    double unsupported;
    long cooldownUntil;
    long lastTick;
    boolean grace;
    boolean airborne;
    boolean warned;
    Vec3 lastPosition;
  }

  @ConfigDescription("Turn your own gravity onto a wall or the ceiling with the arrow keys.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Seconds outside world gravity at level 1.", impact = "Higher values let a player stay on walls longer.")
    double budgetSecondsLevel1 = 20;
    @ConfigDoc(value = "Seconds outside world gravity at level 2.", impact = "Higher values let a player stay on walls longer.")
    double budgetSecondsLevel2 = 45;
    @ConfigDoc(value = "Seconds outside world gravity at level 3; -1 means no limit.", impact = "Higher values let a player stay on walls longer; -1 lets them stay until they turn back toward the world floor or something sends them home.")
    double budgetSecondsLevel3 = -1;
    @ConfigDoc(value = "Budget refilled per tick spent in world gravity, as a fraction of a tick.", impact = "Higher values refill the budget faster.")
    double refillRate = 0.5;
    @ConfigDoc(value = "Seconds left when the warning plays.", impact = "Higher values warn earlier.")
    double warningSeconds = 3;
    @ConfigDoc(value = "Hunger exhaustion added by each shift.", impact = "Higher values make shifting cost more food.")
    double exhaustionPerShift = 1.5;
    @ConfigDoc(value = "Milliseconds before a player can shift again after returning to world gravity.", impact = "Higher values space out shifts.")
    long cooldownMillis = 3000;
    @ConfigDoc(value = "Blocks to the face a level 1 wall turn needs in the new down direction.", impact = "Higher values allow turns onto farther walls.")
    double wallReach = 3;
    @ConfigDoc(value = "Blocks to the face a level 2 turn needs in the new down direction.", impact = "Higher values allow turns onto farther faces.")
    double wallReachLevel2 = 8;
    @ConfigDoc(value = "Fall distance in blocks ignored on the first landing after a shift at level 1.", impact = "Higher values forgive longer falls.")
    double graceBlocksLevel1 = 6;
    @ConfigDoc(value = "Fall distance in blocks ignored on the first landing after a shift at level 2.", impact = "Higher values forgive longer falls.")
    double graceBlocksLevel2 = 12;
    @ConfigDoc(value = "Fall distance in blocks ignored on the first landing after a shift at level 3.", impact = "Higher values forgive longer falls.")
    double graceBlocksLevel3 = 24;
    @ConfigDoc(value = "Blocks of unsupported fall outside world gravity before the player returns to it.", impact = "Higher values allow longer falls across open air.")
    double noFloorBlocks = 64;
    @ConfigDoc(value = "Blocks past the build height limits before the player returns to world gravity.", impact = "Higher values let a player go farther past the limits.")
    double buildLimitMargin = 16;
    @ConfigDoc(value = "Ticks the camera and model ease over on each turn.", impact = "Higher values make turns slower and smoother.")
    int easeTicks = 8;
    @ConfigDoc(value = "Worlds where Gravity Shift is off, by name.", impact = "Listed worlds refuse every shift.")
    List<String> disabledWorlds = new ArrayList<>();

    public Config() {
      maxLevel = ArchitectGravityShiftRules.MAX_LEVEL;
      baseCost = 3;
      initialCost = 2;
      costFactor = 0.6;
    }
  }
}
