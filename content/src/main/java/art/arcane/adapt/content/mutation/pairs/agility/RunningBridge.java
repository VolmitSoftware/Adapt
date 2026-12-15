package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.architect.ArchitectSurfaces;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Architect, first ability: running off an edge at Slipstream's top speed lays a tinted glass path
 * under each step, and each pane cracks away a few seconds after you pass.
 */
public final class RunningBridge extends PairAbility<RunningBridge.Config> {
  private static final Id CUE_SLAB = Id.adapt("agility/bridge_slab");
  private static final Id CUE_FADE = Id.adapt("agility/bridge_fade");
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final Id AIR = Id.minecraft("air");
  private final Map<UUID, Boolean> wasOnGround = playerState();
  private final Map<UUID, Bridge> bridges = playerState();

  public RunningBridge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().panesByLevel, level)), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    UUID id = player.uuid();
    boolean ground = player.isOnGround();
    Boolean before = wasOnGround.put(id, ground);
    Bridge bridge = bridges.get(id);
    if (bridge != null) {
      lay(player, bridge, e.to());
      return;
    }
    // The server can still report ground contact as the runner crosses the lip. Waiting
    // for the first falling packet puts the pane one block too low and one step behind.
    boolean edge = ground && e.changedBlock() && e.from().blockY() == e.to().blockY();
    if ((!edge && (ground || !Boolean.TRUE.equals(before))) || !e.from().sameWorld(e.to())
        || e.to().y() - e.from().y() > getConfig().maxLeaveVelocity
        || player.velocity().y() > getConfig().maxLeaveVelocity
        || getActiveLevel(player) <= 0 || !AgilityMoves.atTopSpeed(player)) {
      return;
    }
    Loc step = e.to().withY(e.from().blockY());
    if (player.world().blockAt(step.add(0, -1, 0)).isAir()) {
      fire(player, null, step, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc step = use.at() == null ? player.location() : use.at();
    Bridge bridge = new Bridge(byLevel(getConfig().panesByLevel, use.level()), AgilityMoves.now(), step.blockY() - 1);
    bridges.put(player.uuid(), bridge);
    lay(player, bridge, step);
    if (bridge.laid == 0) {
      bridges.remove(player.uuid());
      return Outcome.MISSED;
    }
    return Outcome.INSTANT;
  }

  private void lay(PlayerRef player, Bridge bridge, Loc step) {
    if (bridge.laid >= bridge.panes || AgilityMoves.now() - bridge.startedAt > getConfig().maxBridgeTicks
        || !step.sameWorld(player.location()) || Math.abs(step.y() - (bridge.floor + 1)) > 0.5D) {
      bridges.remove(player.uuid());
      return;
    }
    BlockRef under = player.world().blockAt(step.withY(bridge.floor));
    if (!under.isAir()) {
      if (!GLASS.equals(under.type()) && !ArchitectDeclarations.FOUNDATION.is(under)) {
        bridges.remove(player.uuid());
      }
      return;
    }
    if (getActiveBlockPlaceLevel(player, under.location()) <= 0) {
      return;
    }
    if (Declarations.registered() && slab(player, under)) {
      bridge.laid++;
      cue(under.center(), AgilityMoves.cue(CUE_SLAB, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
      return;
    }
    under.setType(GLASS, false);
    TemporaryBlocks.hold(under);
    bridge.laid++;
    cue(under.center(), AgilityMoves.cue(CUE_SLAB, this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.BLOCK_GLASS_PLACE, 0.4F, 1.4F));
    AdaptApi.scheduler().runAt(under.location(), () -> crack(under, player), Math.max(1L, getConfig().paneTicks));
  }

  private void crack(BlockRef pane, PlayerRef player) {
    TemporaryBlocks.release(pane);
    if (!GLASS.equals(pane.type())) {
      return;
    }
    pane.setType(AIR, false);
    cue(pane.center(), AgilityMoves.cue(CUE_FADE, this), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.END_ROD, 1, -0.38, 0.35, 0.37, 0, 0.006)
        .particle(Particles.END_ROD, 1, 0.4, 0.15, -0.24, 0, 0.006)
        .sound(Sounds.BLOCK_GLASS_BREAK, 0.5F, 1.2F));
  }

  /** A registered foundation slab under the step; it flickers and fades on its own tick. */
  private boolean slab(PlayerRef player, BlockRef under) {
    int life = (int) Math.max(1L, getConfig().paneTicks);
    if (!ArchitectDeclarations.FOUNDATION.place(under, life)) {
      return false;
    }
    ArchitectDeclarations.FOUNDATION.setState(under, ArchitectDeclarations.VARIANT, ArchitectDeclarations.PLAIN);
    ArchitectDeclarations.FOUNDATION.setState(under, ArchitectDeclarations.PHASE, ArchitectDeclarations.SOLID);
    ArchitectSurfaces.add(player, under.pos());
    TemporaryBlocks.hold(under);
    AdaptApi.scheduler().runAt(under.location(), () -> phase(under, ArchitectDeclarations.FLICKERING), Math.max(1, life - 20));
    AdaptApi.scheduler().runAt(under.location(), () -> phase(under, ArchitectDeclarations.FADING), Math.max(1, life - 5));
    AdaptApi.scheduler().runAt(under.location(), () -> {
      ArchitectSurfaces.remove(player, under.pos());
      TemporaryBlocks.release(under);
      cue(under.center(), AgilityMoves.cue(CUE_FADE, this), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
    }, life);
    return true;
  }

  private static void phase(BlockRef block, int value) {
    if (ArchitectDeclarations.FOUNDATION.is(block)) {
      ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, value);
    }
  }

  private static final class Bridge {
    private final int panes;
    private final long startedAt;
    private final int floor;
    private int laid;

    private Bridge(int panes, long startedAt, int floor) {
      this.panes = panes;
      this.startedAt = startedAt;
      this.floor = floor;
    }
  }

  @ConfigDescription("Running off an edge at top speed lays a short tinted glass path that cracks away behind you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Glass panes one bridge can lay at levels 1, 2 and 3.", impact = "Higher values let a bridge span wider gaps.")
    int[] panesByLevel = {6, 9, 12};
    @ConfigDoc(value = "Ticks each pane stays before it cracks away.", impact = "Higher values leave the path longer for anyone following.")
    long paneTicks = 60L;
    @ConfigDoc(value = "Ticks a bridge keeps laying glass at most.", impact = "Higher values let one bridge run longer.")
    long maxBridgeTicks = 100L;
    @ConfigDoc(value = "Most upward speed leaving the edge may have and still count, in blocks per tick.", impact = "Higher values let jumps off an edge start a bridge too.")
    double maxLeaveVelocity = 0.05D;

    public Config() {
      cooldownMillisByLevel = new long[]{30_000L, 24_000L, 18_000L};
    }
  }
}
