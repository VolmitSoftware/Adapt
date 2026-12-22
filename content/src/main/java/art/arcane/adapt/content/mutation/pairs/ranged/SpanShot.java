package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Ranged leading Architect, first ability: a sneaking bow shot with a full block in the off hand lays a one-wide path
 * of that block from the block under the archer's feet to where the arrow lands, paid block for block, as a staircase
 * where the line climbs steeply.
 */
public final class SpanShot extends PairAbility<SpanShot.Config> {
  private static final ProjectileMemo<Shot> SHOTS = ProjectileMemo.create();

  public SpanShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_stairs"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().maxLengthByLevel, level), 1);
    statLore(v, Math.round(getConfig().stairSlopeDegrees) + "°", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || !player.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef off = player.inventory().offHand();
    if (!ArchitectPlacement.placeable(off)) {
      return;
    }
    BlockPos feet = player.location().blockPos();
    SHOTS.set(ArrowShots.arrow(e), new Shot(new BlockPos(feet.x(), feet.y() - 1, feet.z()), off.copyWithAmount(1)));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || e.hitBlock() == null) {
      return;
    }
    Shot shot = SHOTS.get(e.projectile());
    if (shot == null) {
      return;
    }
    SHOTS.remove(e.projectile());
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0 || !player.world().equals(e.hitBlock().world())) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, new Landing(e.projectile(), e.hitBlock(), shot));
  }

  @Override
  public Outcome run(BlockUse use) {
    Landing landing = context(Landing.class);
    if (landing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    BlockStateRef state = ArchitectBuilds.placedState(landing.shot.unit);
    if (state == null) {
      return Outcome.MISSED;
    }
    WorldRef world = landing.hit.world();
    BlockRef start = world.blockAt(landing.shot.ground.x(), landing.shot.ground.y(), landing.shot.ground.z());
    List<Cell> path = path(start, landing.hit, byLevel(getConfig().maxLengthByLevel, use.level()));
    if (path.isEmpty()) {
      return Outcome.MISSED;
    }
    if (ArrowShots.movable(landing.arrow)) {
      landing.arrow.remove();
    }
    Vec3 travel = new Vec3(landing.hit.x() - start.x(), 0D, landing.hit.z() - start.z());
    boolean steep = steep(start, landing.hit, getConfig().stairSlopeDegrees);
    BlockStateRef stairs = steep ? stairsOf(landing.shot.unit.type(), travel, landing.hit.y() > start.y()) : null;
    ItemRef unit = landing.shot.unit;
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    for (Cell cell : path) {
      batch.place(cell.block, cell.step && stairs != null ? stairs : state, unit);
    }
    BuildBatches.startAfter(player, batch.onDone((BuildResult result) -> {
      refill(player, unit);
      if (result.placed() > 0) {
        addStat(player, "ranged.span-shot.blocks", result.placed());
      }
    }).build());
    BlockRef end = path.getLast().block;
    int ticks = (int) Math.ceil((double) path.size() / Math.max(1, getConfig().blocksPerTick));
    cue(start.center().add(0D, 0.5D, 0D), new FxCue(RangedPairCues.SPAN_SHOT, FxArgs.builder()
            .vector("to", end.center().add(0D, 0.5D, 0D).position()).id("block", state.type())
            .integer("blocks", path.size()).integer("ticks", Math.max(1, ticks)).flag("stair", stairs != null).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.5F), end.x() + 0.5D, end.y() + 1.05D, end.z() + 0.5D,
                Math.min(24, path.size() * 2))
            .particle(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), 4, 0D, 0.05D, 0D, 0.25D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 1.0F));
    return Outcome.QUIET;
  }

  /**
   * The cells from beside {@code start} toward {@code end}, one per step of a four-connected walk across the ground
   * plane so the path never joins only at a corner. Each cell rises at most one block over the last, following the
   * line's height, and the walk ends at the first cell that is not open, at the landing block or at {@code most}.
   */
  static List<Cell> path(BlockRef start, BlockRef end, int most) {
    int dx = end.x() - start.x();
    int dz = end.z() - start.z();
    int dy = end.y() - start.y();
    int nx = Math.abs(dx);
    int nz = Math.abs(dz);
    int total = nx + nz;
    List<Cell> cells = new ArrayList<>();
    if (total == 0) {
      return cells;
    }
    int sx = Integer.signum(dx);
    int sz = Integer.signum(dz);
    int rise = Integer.signum(dy);
    int x = start.x();
    int z = start.z();
    int y = start.y();
    int ix = 0;
    int iz = 0;
    for (int i = 1; i <= total && cells.size() < most; i++) {
      if (nz == 0 || (nx != 0 && (0.5D + ix) / nx < (0.5D + iz) / nz)) {
        x += sx;
        ix++;
      } else {
        z += sz;
        iz++;
      }
      int wanted = start.y() + (int) Math.round((double) dy * i / total);
      int next = rise == 0 ? y : rise > 0 ? Math.min(wanted, y + 1) : Math.max(wanted, y - 1);
      boolean step = next != y;
      y = next;
      BlockRef block = start.world().blockAt(x, y, z);
      if (!block.isAir() && !block.isReplaceable()) {
        break;
      }
      cells.add(new Cell(block, step));
    }
    return cells;
  }

  /** Whether the line from {@code start} to {@code end} climbs or drops more steeply than {@code degrees}. */
  static boolean steep(BlockRef start, BlockRef end, double degrees) {
    double flat = Math.hypot(end.x() - start.x(), end.z() - start.z());
    return Math.abs(end.y() - start.y()) > flat * Math.tan(Math.toRadians(degrees));
  }

  /** The stairs made of {@code block} facing up the slope, or null when the block has no stairs. */
  private static @Nullable BlockStateRef stairsOf(Id block, Vec3 travel, boolean ascending) {
    String path = block.path();
    String base = path.endsWith("_planks") ? path.substring(0, path.length() - "_planks".length())
        : path.endsWith("bricks") || path.endsWith("tiles") ? path.substring(0, path.length() - 1) : path;
    Id stairs = Id.of(block.namespace(), base + "_stairs");
    if (!AdaptApi.platform().host().items().isBlock(stairs)) {
      return null;
    }
    return ArchitectSmartShape.stairFacing(stairs, travel, ascending);
  }

  /** Moves a stack of the span's block from the inventory into an off hand the span emptied, ready for the next. */
  private static void refill(PlayerRef player, ItemRef unit) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef off = inventory.offHand();
    if (off != null && !off.isEmpty()) {
      return;
    }
    int moved = inventory.removeSimilar(unit, unit.maxStackSize());
    if (moved > 0) {
      inventory.setOffHand(unit.copyWithAmount(moved));
    }
  }

  record Cell(BlockRef block, boolean step) {
  }

  private record Shot(BlockPos ground, ItemRef unit) {
  }

  private record Landing(ProjectileRef arrow, BlockRef hit, Shot shot) {
  }

  @ConfigDescription("A sneaking bow shot with a block in the off hand lays a path of that block from your feet to where the arrow lands.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Most blocks one span lays at levels 1, 2 and 3.", impact = "Higher values bridge longer gaps.")
    int[] maxLengthByLevel = {24, 40, 64};
    @ConfigDoc(value = "Blocks laid per tick, before the server-wide buildBlocksPerTick cap.", impact = "Higher values lay the span faster.")
    int blocksPerTick = 4;
    @ConfigDoc(value = "Slope in degrees above which the span is laid as a staircase.", impact = "Lower values lay stairs on gentler slopes.")
    double stairSlopeDegrees = 30D;
  }
}
