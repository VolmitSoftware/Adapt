package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Brewing leading Architect, first ability: a splash you brewed, thrown standing with a full block in the off hand,
 * pours that block like a liquid where it breaks. The lowest connected open cells fill first, layer by layer, up to
 * the level the bottle broke on, paid from the inventory and Supply Line, laid as one build Wrecking Hand can undo.
 */
public final class MortarFlask extends PairAbility<MortarFlask.Config> {
  private static final BlockFace[] SIDES = {BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST,
      BlockFace.WEST, BlockFace.UP};
  private static final Id STONE_PLACE = Id.minecraft("block.stone.place");
  private static final Id MUD_PLACE = Id.minecraft("block.mud.place");
  /** How far outside the pour a creature's feet may stand and its body still reach into a cell. */
  private static final double BODY_REACH = 2D;

  public MortarFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("mud"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().maxBlocksByLevel, level)), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    BrewThrows.Throw thrown = e.isCancelled() ? null : BrewThrows.at(e.potion());
    if (thrown == null || thrown.sneaking() || !ArchitectPlacement.placeable(thrown.offHand())
        || getActiveLevel(thrown.thrower()) <= 0) {
      return;
    }
    fire(thrown.thrower(), null, e.potion().location(), false, new Pour(e.potion().location(), thrown.offHand()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Pour pour = context(Pour.class);
    BlockStateRef state = pour == null ? null : ArchitectBuilds.placedState(pour.block());
    PlayerRef player = use.player();
    if (state == null || BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = cells(player, pour.at(), byLevel(getConfig().radiusByLevel, use.level()),
        byLevel(getConfig().maxBlocksByLevel, use.level()));
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    ItemRef unit = pour.block().copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(this, player)
        .limit(cells.size())
        .pace(getConfig().blocksPerTick)
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .undoable(WreckingHand.kept(player))
        .onDone((BuildResult result) -> WreckingHand.site(player, result.blocks()));
    for (BlockRef cell : cells) {
      batch.place(cell, state, unit);
    }
    if (!BuildBatches.start(batch.build())) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    int bottom = cells.get(0).y();
    int layers = cells.get(cells.size() - 1).y() - bottom + 1;
    Loc floor = new Loc(pour.at().world(), pour.at().x(), bottom, pour.at().z());
    cue(floor, new FxCue(BrewingDeclarations.Cues.MORTAR_FLASK, FxArgs.builder().id("block", state.type())
            .integer("layers", layers).number("radius", reach(cells, pour.at())).integer("cells", cells.size()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), Math.min(getConfig().fallbackDust, cells.size()), 0D, 0.5D, 0D,
                reach(cells, pour.at()) * 0.5D, 0D)
            .chord(STONE_PLACE, 0.8F, 0.9F, MUD_PLACE, 0.7F, 1.0F));
    return Outcome.QUIET;
  }

  /**
   * The cells the pour fills, lowest first and nearest the impact within a layer. The search runs over open cells at
   * or below the cell the bottle broke in and within {@code radius} of it, lowest first, through cells the player may
   * build in. It fills only below that cell, so a bottle breaking on a surface levels the pour with it; one breaking
   * in water or lava fills up to that liquid's surface. Cells a living creature stands in are left open.
   */
  List<BlockRef> cells(PlayerRef player, Loc at, int radius, int cap) {
    WorldRef world = at.world();
    BlockRef impact = world.blockAt(at);
    if (!open(player, impact) || cap <= 0) {
      return List.of();
    }
    int top = impact.y() - 1;
    for (BlockRef above = impact; above.isLiquid() && above.y() < world.maxHeight(); above = above.relative(BlockFace.UP)) {
      top = above.y();
    }
    int searchTop = Math.max(impact.y(), top);
    int budget = (int) Math.ceil(cap * getConfig().searchPerBlock);
    double reach = radius + 0.5D;
    Comparator<BlockRef> lowest = Comparator.comparingInt(BlockRef::y)
        .thenComparingDouble((BlockRef cell) -> flat(cell, impact));
    PriorityQueue<BlockRef> frontier = new PriorityQueue<>(lowest);
    Set<BlockPos> seen = new HashSet<>();
    List<BlockRef> found = new ArrayList<>();
    frontier.add(impact);
    seen.add(impact.pos());
    while (!frontier.isEmpty() && found.size() < budget) {
      BlockRef cell = frontier.poll();
      if (cell.y() <= top) {
        found.add(cell);
      }
      for (BlockFace side : SIDES) {
        BlockRef next = cell.relative(side);
        if (next.y() > searchTop || next.y() < world.minHeight() || flat(next, impact) > reach
            || !seen.add(next.pos()) || !world.isChunkLoaded(next.x() >> 4, next.z() >> 4) || !open(player, next)) {
          continue;
        }
        frontier.add(next);
      }
    }
    found.removeAll(occupied(world, found));
    found.sort(lowest);
    return found.size() > cap ? List.copyOf(found.subList(0, cap)) : found;
  }

  private boolean open(PlayerRef player, BlockRef cell) {
    return (cell.isAir() || cell.isReplaceable()) && cell.blockEntityData() == null && canBlockPlace(player, cell.location());
  }

  /** Cells a living creature's body reaches into. */
  private static Set<BlockRef> occupied(WorldRef world, List<BlockRef> cells) {
    Set<BlockRef> taken = new HashSet<>();
    if (cells.isEmpty()) {
      return taken;
    }
    double minX = Double.MAX_VALUE;
    double minY = Double.MAX_VALUE;
    double minZ = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    double maxZ = -Double.MAX_VALUE;
    for (BlockRef cell : cells) {
      minX = Math.min(minX, cell.x());
      minY = Math.min(minY, cell.y());
      minZ = Math.min(minZ, cell.z());
      maxX = Math.max(maxX, cell.x() + 1D);
      maxY = Math.max(maxY, cell.y() + 1D);
      maxZ = Math.max(maxZ, cell.z() + 1D);
    }
    List<EntityRef> bodies = world.entitiesIn(new Box(minX, minY, minZ, maxX, maxY, maxZ).expand(BODY_REACH),
        (EntityRef entity) -> entity instanceof LivingRef && entity.isValid());
    for (BlockRef cell : cells) {
      Box space = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
      for (EntityRef body : bodies) {
        if (body.boundingBox().overlaps(space)) {
          taken.add(cell);
          break;
        }
      }
    }
    return taken;
  }

  private static double flat(BlockRef cell, BlockRef from) {
    double dx = cell.x() - from.x();
    double dz = cell.z() - from.z();
    return Math.sqrt(dx * dx + dz * dz);
  }

  private static double reach(List<BlockRef> cells, Loc at) {
    double reach = 0.5D;
    for (BlockRef cell : cells) {
      double dx = cell.x() + 0.5D - at.x();
      double dz = cell.z() + 0.5D - at.z();
      reach = Math.max(reach, Math.sqrt(dx * dx + dz * dz));
    }
    return reach;
  }

  private record Pour(Loc at, ItemRef block) {
  }

  @ConfigDescription("A splash you brewed, thrown standing with a full block in your off hand, pours that block into the hole where it breaks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far from the impact the pour spreads at levels 1, 2 and 3, in blocks.", impact = "Higher values fill wider holes.")
    int[] radiusByLevel = {4, 6, 8};
    @ConfigDoc(value = "Most blocks one pour lays at levels 1, 2 and 3.", impact = "Higher values fill deeper holes with one bottle.")
    int[] maxBlocksByLevel = {64, 160, 320};
    @ConfigDoc(value = "Open cells the pour may look through for each block it can lay.", impact = "Higher values find the bottom of wide, deep holes more surely but cost more per throw.")
    double searchPerBlock = 2D;
    @ConfigDoc(value = "Blocks laid per tick, before the server-wide cap.", impact = "Higher values finish a pour sooner but cost more per tick.")
    int blocksPerTick = 64;
    @ConfigDoc(value = "Most block dust particles a plain client sees for one pour.", impact = "Higher values show a thicker puff without the Adapt client.")
    int fallbackDust = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
