package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.content.skill.KineticsDeclarations;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.architect.ArchitectSurfaces;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Kinetics leading Architect, second ability: at the top of a sneak hop a scaffold block appears under your feet. */
public final class SteppingHop extends PairAbility<SteppingHop.Config> {
  private static final Id CUE_STEP = Id.adapt("kinetics/stepping_hop");
  private static final long CLIMB_MILLIS = 10_000L;
  private static final Id SURFACE = Id.adapt("kinetics/stepping_hop");
  private static final int CLIMB_SURFACE_TICKS = 60;
  private final Map<UUID, Climb> climbs = playerState();

  public SteppingHop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(KineticsMoonJump.ID, ArchitectScaffolder.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().lifeTicks * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    if (!holdsHop(p) || getActiveLevel(p) <= 0 || !placeable(p.inventory().mainHand())
        || KineticsKit.learned(KineticsMoonJump.ID, p) <= 0 || KineticsKit.learned(ArchitectScaffolder.ID, p) <= 0) {
      return;
    }
    Climb climb = climbs.get(p.uuid());
    if (climb != null && climb.left() > 0 && climb.until() >= System.currentTimeMillis()) {
      predict(p);
      AdaptApi.scheduler().runEntity(p, () -> step(p), getConfig().peakTicks);
    } else {
      fire(p, null, p.location(), false);
    }
  }

  /** Whether the player holds the hop: sneak while the binding follows it, else the binding on its own key. */
  private static boolean holdsHop(PlayerRef p) {
    return BindingRoute.vanilla(p, KineticsDeclarations.STEPPING_HOP) ? p.isSneaking()
        : BindingRoute.down(p, KineticsDeclarations.STEPPING_HOP);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    climbs.put(p.uuid(), new Climb(byLevel(getConfig().blocksByLevel, use.level()), System.currentTimeMillis() + CLIMB_MILLIS));
    predict(p);
    AdaptApi.scheduler().runEntity(p, () -> step(p), getConfig().peakTicks);
    return Outcome.INSTANT;
  }

  /**
   * Makes the cell the hop will step onto solid on the player's own client at once, so the landing is exact whatever
   * tick the server places the step on.
   */
  private void predict(PlayerRef p) {
    if (!SurfacePort.current().available() || !placeable(p.inventory().mainHand())) {
      return;
    }
    Surface surface = SurfacePort.current().of(p, SURFACE)
        .filter(Surface::active)
        .or(() -> SurfacePort.current().grant(p, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.CELLS, 0D,
            CLIMB_SURFACE_TICKS)))
        .orElse(null);
    if (surface != null) {
      surface.add(p.world().blockAt(p.location()).pos());
    }
  }

  private void step(PlayerRef p) {
    Climb climb = climbs.get(p.uuid());
    ItemRef hand = p.inventory().mainHand();
    if (climb == null || climb.left() <= 0 || !p.isOnline()) {
      return;
    }
    BlockRef under = p.world().blockAt(p.location()).relative(BlockFace.DOWN);
    if (!under.isAir() || !placeable(hand) || !canBlockPlace(p, under.location())) {
      return;
    }
    if (Declarations.registered() && foundation(p, under)) {
      if (climb.left() <= 1) {
        climbs.remove(p.uuid());
      } else {
        climbs.put(p.uuid(), new Climb(climb.left() - 1, climb.until()));
      }
      return;
    }
    Id type = hand.type();
    under.setType(type, true);
    TemporaryBlocks.hold(under);
    ItemRef refund = hand.copyWithAmount(1);
    hand.setAmount(hand.amount() - 1);
    p.inventory().setMainHand(hand.amount() > 0 ? hand : AdaptApi.platform().host().items().empty());
    if (climb.left() <= 1) {
      climbs.remove(p.uuid());
    } else {
      climbs.put(p.uuid(), new Climb(climb.left() - 1, climb.until()));
    }
    AdaptApi.scheduler().runAt(under.location(), () -> {
      TemporaryBlocks.release(under);
      if (type.equals(under.type())) {
        under.setType(Id.minecraft("air"), true);
        ArchitectScaffolder.restitute(p, under.location(), List.of(refund), () -> { });
      }
    }, getConfig().lifeTicks);
  }

  /** A registered foundation step that removes itself, so nothing is spent or journaled. */
  private boolean foundation(PlayerRef p, BlockRef under) {
    int life = getConfig().lifeTicks;
    if (!ArchitectDeclarations.FOUNDATION.place(under, life)) {
      return false;
    }
    ArchitectDeclarations.FOUNDATION.setState(under, ArchitectDeclarations.VARIANT, ArchitectDeclarations.PLAIN);
    ArchitectDeclarations.FOUNDATION.setState(under, ArchitectDeclarations.PHASE, ArchitectDeclarations.FORMING);
    ArchitectSurfaces.add(p, under.pos());
    TemporaryBlocks.hold(under);
    Loc at = under.location();
    AdaptApi.scheduler().runAt(at, () -> phase(under, ArchitectDeclarations.SOLID), Math.min(3, life));
    AdaptApi.scheduler().runAt(at, () -> phase(under, ArchitectDeclarations.FLICKERING), Math.max(1, life - 20));
    AdaptApi.scheduler().runAt(at, () -> phase(under, ArchitectDeclarations.FADING), Math.max(1, life - 5));
    AdaptApi.scheduler().runAt(at, () -> {
      ArchitectSurfaces.remove(p, under.pos());
      TemporaryBlocks.release(under);
    }, life);
    cue(under.center(), KineticsKit.cue(CUE_STEP, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    return true;
  }

  private static void phase(BlockRef block, int value) {
    if (ArchitectDeclarations.FOUNDATION.is(block)) {
      ArchitectDeclarations.FOUNDATION.setState(block, ArchitectDeclarations.PHASE, value);
    }
  }

  private static boolean placeable(ItemRef item) {
    return item != null && !item.isEmpty() && AdaptApi.platform().host().items().isBlock(item.type());
  }

  private record Climb(int left, long until) {
  }

  @ConfigDescription("At the top of a Moon Jump sneak hop, a scaffold block from the stack you hold appears under your feet.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks per climb at levels 1, 2 and 3.", impact = "Higher values let you climb higher.")
    int[] blocksByLevel = {3, 5, 8};
    @ConfigDoc(value = "Ticks after the hop that the block appears, near the peak.", impact = "Tune to the hop height.")
    int peakTicks = 8;
    @ConfigDoc(value = "Ticks a stepping block lasts before it comes back to you.", impact = "Higher values leave the stairs up longer.")
    int lifeTicks = 100;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
