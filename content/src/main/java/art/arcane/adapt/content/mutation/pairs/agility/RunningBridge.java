package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Agility leading Architect, first ability: sprinting off an edge without jumping lays a path ahead of each step. A
 * full block in the off hand makes it permanent, one block per step; an empty off hand lays tinted glass that cracks
 * away behind the runner. Looking up or down builds a stair, walked up through a raised step height.
 */
public final class RunningBridge extends PairAbility<RunningBridge.Config> {
  private static final Id CUE_LAY = Id.adapt("agility/bridge_slab");
  private static final Id CUE_CRACK = Id.adapt("agility/bridge_fade");
  private static final Id KERNEL_OWNER = Id.adapt("agility/running_bridge");
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final String STEP_SLOT = "bridge-step";
  /** The step modifier's own expiry, in case no end ever reaches it; a bridge always ends well before. */
  private static final long STEP_SAFETY_TICKS = 1_200L;
  private static final double TICK_MILLIS = 50D;
  private static final long TUNE_MILLIS = 1_000L;
  private static final int PERMANENT_CUE_TICKS = 8;
  private static final int STORAGE_SLOTS = 36;
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Bridge> bridges = playerState();
  private final Map<UUID, Long> glassReadyTick = playerState();
  /** Runners whose bridge reached its length; a new one waits until they let go of sprint. */
  private final Map<UUID, Boolean> capped = playerState();
  private final MotionGrant kernel = MotionGrant.of(AgilityMotionIds.KERNEL_BRIDGE);
  private final ArchitectTemporaryBlocks glass = new ArchitectTemporaryBlocks(this, "agility-running-bridge",
      List.of(GLASS), this::cracked).breakable(true);

  public RunningBridge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    requires(Slipstream.ID);
    needs(PlatformNeed.partialAttribute(Attributes.STEP_HEIGHT, "a rising stair is jumped, not walked"));
    setInterval(TUNE_MILLIS);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    glass.recoverLoadedChunks();
    kernel.onAct(KERNEL_OWNER, this::predicted);
  }

  @Override
  public void unregister() {
    kernel.clear(KERNEL_OWNER);
    glass.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().glassLengthByLevel, level)), 2);
    statLore(v, Format.duration(byLevel(getConfig().glassCooldownMillisByLevel, level), 0), 3);
  }

  @Override
  public void onTick() {
    if (!MotionGrant.live()) {
      return;
    }
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> tune(player));
      }
    }
  }

  /** The client reports the block ahead itself on the tick it steps, so the kernel needs no ping lead. */
  private void tune(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      kernel.sync(player, KERNEL_OWNER, new MotionTuning(0, Map.of()));
      return;
    }
    kernel.sync(player, KERNEL_OWNER, new MotionTuning(level, Map.of("lead", 1D, "cooldown", 1D)));
    kernel.arm(player, true);
  }

  private void predicted(PlayerRef player, MotionResult result) {
    Vec3 cell = result.state().memory();
    Bridge bridge = bridges.get(player.uuid());
    if (bridge != null) {
      walk(player, bridge, (int) Math.floor(cell.x()), (int) Math.floor(cell.z()), player.location().pitch());
    } else if (player.isSprinting() && getActiveLevel(player) > 0) {
      fire(player, null, new Loc(player.world(), cell.x() + 0.5D, cell.y() + 1D, cell.z() + 0.5D, 0F, 0F), false);
    }
    kernel.arm(player, true);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(id, ground);
    Bridge bridge = bridges.get(id);
    if (bridge != null) {
      follow(player, bridge, e.from(), e.to());
      return;
    }
    if (capped.containsKey(id)) {
      if (!player.isSprinting()) {
        capped.remove(id);
      }
      return;
    }
    // The server can still report ground contact as the runner crosses the lip; waiting for the first falling packet
    // starts the path one block low and one step behind.
    boolean edge = ground && e.changedBlock() && e.from().blockY() == e.to().blockY();
    if ((!edge && (ground || !Boolean.TRUE.equals(before))) || !e.from().sameWorld(e.to())
        || e.to().y() - e.from().y() > getConfig().maxLeaveVelocity || player.velocity().y() > getConfig().maxLeaveVelocity
        || !player.isSprinting() || player.isFlying() || player.isGliding() || getActiveLevel(player) <= 0) {
      return;
    }
    Loc step = e.to().withY(e.from().blockY());
    if (player.world().blockAt(step.add(0, -1, 0)).isAir()) {
      fire(player, null, step, false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerQuitEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    glass.on(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc step = use.at() == null ? player.location() : use.at();
    ItemRef off = player.inventory().offHand();
    boolean permanent = ArchitectPlacement.placeable(off);
    if (!permanent && ((off != null && !off.isEmpty())
        || AgilityMoves.now() < glassReadyTick.getOrDefault(player.uuid(), Long.MIN_VALUE))) {
      return Outcome.MISSED;
    }
    int cap = byLevel(permanent ? getConfig().lengthByLevel : getConfig().glassLengthByLevel, use.level());
    PlayerMoveEvent move = context(PlayerMoveEvent.class);
    Vec3 heading = move == null ? player.location().direction() : move.to().position().subtract(move.from().position());
    Bridge bridge = new Bridge(permanent ? off.copyWithAmount(1) : null, cap, use.level(), step.blockX(),
        step.blockY() - 1, step.blockZ(), heading.withY(0D));
    if (lay(player, bridge, player.world().blockAt(bridge.x, bridge.deck, bridge.z)) != Lay.PLACED) {
      return Outcome.MISSED;
    }
    bridges.put(player.uuid(), bridge);
    AdaptAttributeService.get().applyTimed(player, getId().toString(), STEP_SLOT, Attributes.STEP_HEIGHT,
        getConfig().stepHeightBonus, AttributeOperation.ADD_VALUE, STEP_SAFETY_TICKS);
    if (move != null) {
      follow(player, bridge, move.from(), move.to());
    }
    return Outcome.QUIET;
  }

  /** Lays the cells up to the runner's projected feet, {@code lead} blocks ahead by speed and ping. */
  private void follow(PlayerRef player, Bridge bridge, Loc from, Loc to) {
    if (!player.isSprinting() || !from.sameWorld(to) || to.y() < bridge.deck - getConfig().fallBlocks) {
      end(player);
      return;
    }
    Vec3 motion = to.position().subtract(from.position()).withY(0D);
    if (motion.lengthSquared() > 1.0E-6D) {
      bridge.heading = motion.normalize();
    }
    double ticksAhead = (player.pingMillis() + TICK_MILLIS) / TICK_MILLIS;
    double lead = Math.max(1D, Math.min(getConfig().maxLeadBlocks, Math.ceil(motion.length() * ticksAhead)));
    walk(player, bridge, (int) Math.floor(to.x() + bridge.heading.x() * lead),
        (int) Math.floor(to.z() + bridge.heading.z() * lead), to.pitch());
  }

  /** Steps the bridge's last cell towards the target one cell at a time, so every laid cell touches the one before. */
  private void walk(PlayerRef player, Bridge bridge, int targetX, int targetZ, float pitch) {
    int rise = pitch <= -getConfig().rampPitch ? 1 : pitch >= getConfig().rampPitch ? -1 : 0;
    int budget = getConfig().maxLeadBlocks + 1;
    while ((bridge.x != targetX || bridge.z != targetZ) && budget-- > 0) {
      int dx = targetX - bridge.x;
      int dz = targetZ - bridge.z;
      if (Math.abs(dx) >= Math.abs(dz)) {
        bridge.x += Integer.signum(dx);
      } else {
        bridge.z += Integer.signum(dz);
      }
      bridge.run = rise == 0 ? 0 : bridge.run + 1;
      if (rise != 0 && bridge.run >= getConfig().stepsPerRise) {
        bridge.deck += rise;
        bridge.run = 0;
      }
      Lay laid = lay(player, bridge, player.world().blockAt(bridge.x, bridge.deck, bridge.z));
      if (laid != Lay.PLACED || bridge.laid >= bridge.cap) {
        if (bridge.laid >= bridge.cap) {
          capped.put(player.uuid(), true);
        }
        end(player);
        return;
      }
    }
  }

  private Lay lay(PlayerRef player, Bridge bridge, BlockRef cell) {
    if (bridge.cells.contains(cell.pos())) {
      return Lay.PLACED;
    }
    if (!cell.isAir() && !cell.isReplaceable()) {
      return Lay.LAND;
    }
    if (bridge.laid >= bridge.cap || !canBlockPlace(player, cell.location())) {
      return Lay.REFUSED;
    }
    boolean placed;
    int ticks;
    if (bridge.unit != null) {
      ArchitectPlacement placement = ArchitectBuilds.find(ArchitectPlacement.ID, ArchitectPlacement.class);
      placed = placement != null && placement.place(player, cell, bridge.unit);
      ticks = PERMANENT_CUE_TICKS;
      refillOffHand(player, bridge.unit);
    } else {
      ticks = getConfig().glassLifeTicks;
      placed = groundBelow(cell) && glass.raise(player, cell, ticks, GLASS);
    }
    if (!placed) {
      return Lay.REFUSED;
    }
    bridge.laid++;
    bridge.cells.add(cell.pos());
    BlockStateRef state = cell.state();
    boolean glassy = bridge.unit == null;
    FxCue lay = new FxCue(CUE_LAY, AgilityMoves.args(this).id("block", cell.type()).flag("glass", glassy)
        .vector("heading", bridge.heading).integer("ticks", ticks).build());
    cue(cell.center(), lay, FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(state), 4, 0D, 0.55D, 0D, 0.25D, 0D)
        .sound(glassy ? Sounds.BLOCK_GLASS_PLACE : Sounds.BLOCK_STONE_PLACE, 0.35F, 1.1F));
    return Lay.PLACED;
  }

  /** Puts the next matching stack in an emptied off hand, from the inventory first, as Supply Line does for a hand. */
  private static void refillOffHand(PlayerRef player, ItemRef unit) {
    ItemRef off = player.inventory().offHand();
    if (off != null && !off.isEmpty()) {
      return;
    }
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef stack = player.inventory().item(slot);
      if (stack != null && !stack.isEmpty() && stack.isSimilar(unit)) {
        player.inventory().clear(slot);
        player.inventory().setOffHand(stack);
        return;
      }
    }
  }

  private boolean groundBelow(BlockRef cell) {
    int floor = cell.world().minHeight();
    for (int depth = 1; depth <= getConfig().glassGroundDepth && cell.y() - depth >= floor; depth++) {
      if (cell.relative(0, -depth, 0).isSolid()) {
        return true;
      }
    }
    return false;
  }

  private void cracked(BlockRef pane) {
    cue(pane.center(), AgilityMoves.cue(CUE_CRACK, this), FxPriority.TRANSITION, FxKind.AESTHETIC, null,
        (FxEmitter fx) -> fx
            .particle(Particles.WHITE_ASH, 3, 0D, 0.4D, 0D, 0.3D, 0.01D)
            .sound(Sounds.BLOCK_GLASS_BREAK, 0.4F, 1.3F));
  }

  private void end(PlayerRef player) {
    Bridge bridge = bridges.remove(player.uuid());
    if (bridge == null) {
      return;
    }
    AdaptAttributeService.get().remove(player, getId().toString(), STEP_SLOT, Attributes.STEP_HEIGHT);
    if (bridge.unit == null) {
      long cooldown = byLevel(getConfig().glassCooldownMillisByLevel, bridge.level);
      glassReadyTick.put(player.uuid(), AgilityMoves.now() + cooldown / 50L);
      HudStatus.cooldown(player, this, cooldown);
    }
  }

  private enum Lay { PLACED, LAND, REFUSED }

  private static final class Bridge {
    private final @Nullable ItemRef unit;
    private final int cap;
    private final int level;
    private final Set<BlockPos> cells = new HashSet<>();
    private Vec3 heading;
    private int x;
    private int deck;
    private int z;
    private int run;
    private int laid;

    private Bridge(@Nullable ItemRef unit, int cap, int level, int x, int deck, int z, Vec3 heading) {
      this.unit = unit;
      this.cap = cap;
      this.level = level;
      this.x = x;
      this.deck = deck;
      this.z = z;
      this.heading = heading.lengthSquared() > 1.0E-6D ? heading.normalize() : new Vec3(0D, 0D, 1D);
    }
  }

  @ConfigDescription("Sprinting off an edge lays a path ahead of each step from your off-hand block, or short-lived glass.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks a permanent path lays at most at levels 1, 2 and 3.", impact = "Higher values build longer causeways in one run.")
    int[] lengthByLevel = {16, 32, 64};
    @ConfigDoc(value = "Blocks a glass path lays at most at levels 1, 2 and 3.", impact = "Higher values cross wider gaps without blocks.")
    int[] glassLengthByLevel = {12, 16, 24};
    @ConfigDoc(value = "Milliseconds before another glass path at levels 1, 2 and 3, counted from when one ends.", impact = "Lower values lay glass paths more often.")
    long[] glassCooldownMillisByLevel = {20_000L, 15_000L, 10_000L};
    @ConfigDoc(value = "Blocks below a glass cell that must hold something solid.", impact = "Higher values let glass cross deeper drops.")
    int glassGroundDepth = 24;
    @ConfigDoc(value = "Ticks each glass cell stands before it cracks.", impact = "Higher values leave the glass longer for anyone following.")
    int glassLifeTicks = 120;
    @ConfigDoc(value = "Degrees of look up or down that build a stair instead of a flat path.", impact = "Lower values build stairs from a gentler look.")
    double rampPitch = 20D;
    @ConfigDoc(value = "Cells laid per block of rise or fall on a stair.", impact = "Lower values build steeper stairs.")
    int stepsPerRise = 2;
    @ConfigDoc(value = "Step height added while a path runs, in blocks.", impact = "Higher values walk up taller steps.")
    double stepHeightBonus = 0.5D;
    @ConfigDoc(value = "Most blocks a path is laid ahead of the runner's feet.", impact = "Higher values cover more lag but show the path earlier.")
    int maxLeadBlocks = 3;
    @ConfigDoc(value = "Blocks the runner may drop below the path before it ends.", impact = "Higher values keep a path going after a stumble.")
    double fallBlocks = 2D;
    @ConfigDoc(value = "Most upward speed leaving the edge may have and still count, in blocks per tick.", impact = "Higher values let jumps off an edge start a path too.")
    double maxLeaveVelocity = 0.05D;
  }
}
