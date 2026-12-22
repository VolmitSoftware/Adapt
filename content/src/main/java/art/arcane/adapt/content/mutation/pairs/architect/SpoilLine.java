package art.arcane.adapt.content.mutation.pairs.architect;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBatches;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Architect leading Excavation, first ability: with a finished chalk guide on a wand in the hotbar or off hand, each
 * soft natural block dug with a shovel flies to the next empty cell of the guide, in Master Builder's fill order, and is
 * laid there from its own drop. Drops that are not blocks go to the inventory; a full or far guide lets digs drop.
 */
public final class SpoilLine extends PairAbility<SpoilLine.Config> {
  private final Map<UUID, Set<BlockRef>> reserved = playerState();
  private final Map<UUID, Guide> guides = playerState();

  public SpoilLine(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt_path"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().rangeByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    ExcavationBatches.onDrops(getId(), (PlayerRef player, List<ItemEntityRef> items) -> {
      if (!items.isEmpty()) {
        Loc at = items.getFirst().location();
        BlockRef from = at.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
        if (!XpProvenance.isPlayerPlaced(from)) {
          dug(player, from.center(), items);
        }
      }
    });
  }

  @Override
  public void unregister() {
    ExcavationBatches.stop(getId());
    super.unregister();
  }

  /** A hand dig; plane breaks of Tunneler and Landshaper arrive through {@link ExcavationBatches#onDrops} instead. */
  @Handle(priority = EventPriority.NORMAL)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.block();
    if (e.isCancelled() || BonusBreaks.isActive(player) || !ExcavationBlocks.softFor(player, e.brokenState().type())
        || XpProvenance.isPlayerPlaced(block) || Mutations.farmed(block)) {
      return;
    }
    dug(player, block.center(), e.items());
  }

  private void dug(PlayerRef player, Loc at, List<ItemEntityRef> items) {
    if (getActiveLevel(player) <= 0 || ShovelInHand.resolve(player) == null) {
      return;
    }
    fire(player, null, at, false, new Dig(at, items));
  }

  private record Dig(Loc at, List<ItemEntityRef> items) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Dig dig = context(Dig.class);
    PlayerRef player = use.player();
    List<ChalkWandItem.Point> points = dig == null ? List.of() : points(player);
    if (points.isEmpty()) {
      return Outcome.MISSED;
    }
    int units = 0;
    for (ItemEntityRef drop : dig.items()) {
      units += ArchitectBuilds.placedState(drop.item()) == null ? 0 : drop.item().amount();
    }
    Set<BlockRef> held = reserved.computeIfAbsent(player.uuid(), (UUID ignored) -> new HashSet<>());
    List<BlockRef> cells = cells(player, points, held, dig.at(), byLevel(getConfig().rangeByLevel, use.level()),
        Math.max(1, units));
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Deque<ItemRef> spoil = new ArrayDeque<>();
    List<ItemRef> kept = new ArrayList<>();
    for (ItemEntityRef drop : List.copyOf(dig.items())) {
      ItemRef item = drop.item();
      if (ArchitectBuilds.placedState(item) == null) {
        kept.add(item.copyWithAmount(item.amount()));
      } else {
        for (int unit = 0; unit < item.amount(); unit++) {
          spoil.add(item.copyWithAmount(1));
        }
      }
      dig.items().remove(drop);
      drop.remove();
    }
    BuildPayment.give(player, kept);
    lay(player, dig.at(), cells, spoil, held);
    return Outcome.QUIET;
  }

  /** Flies the spoil to its cells and lays it there once it lands; what cannot be laid comes back to the inventory. */
  private void lay(PlayerRef player, Loc from, List<BlockRef> cells, Deque<ItemRef> spoil, Set<BlockRef> held) {
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(getConfig().blocksPerTick).payFrom(new Spoil(player, spoil))
        .onDone((BuildResult result) -> landed(player, cells, spoil, held, result));
    List<BlockRef> laid = new ArrayList<>();
    for (ItemRef unit : spoil) {
      if (laid.size() >= cells.size()) {
        break;
      }
      BlockRef cell = cells.get(laid.size());
      BlockStateRef state = Objects.requireNonNull(ArchitectBuilds.placedState(unit));
      batch.place(cell, state, unit);
      held.add(cell);
      laid.add(cell);
    }
    if (laid.isEmpty()) {
      BuildPayment.give(player, List.copyOf(spoil));
      return;
    }
    BlockRef first = laid.getFirst();
    Id block = spoil.getFirst().type();
    cue(from, new FxCue(ArchitectDeclarations.Cues.SPOIL_LINE, FxArgs.builder().id("block", block)
            .vector("to", first.center().position().subtract(from.position())).integer("count", laid.size())
            .integer("travel", getConfig().flightTicks).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 4, 0.3D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_PLACE, 0.5F, 0.9F));
    BuildBatch built = batch.build();
    if (!AdaptApi.scheduler().runEntity(player, () -> BuildBatches.startAfter(player, built), getConfig().flightTicks)) {
      held.removeAll(laid);
      BuildPayment.give(player, List.copyOf(spoil));
    }
  }

  private void landed(PlayerRef player, List<BlockRef> cells, Deque<ItemRef> spoil, Set<BlockRef> held,
                      BuildResult result) {
    cells.forEach(held::remove);
    for (BlockRef block : result.blocks()) {
      XpProvenance.recordPlacement(block, player);
    }
    if (!spoil.isEmpty()) {
      BuildPayment.give(player, List.copyOf(spoil));
      spoil.clear();
    }
    if (result.placed() > 0) {
      addStat(player, "architect.spoil-line.laid", result.placed());
    }
  }

  /**
   * The guide's fill in the player's Master Builder shape, cached while the guide and shape stay the same; empty
   * without a finished guide in the player's world.
   */
  private List<ChalkWandItem.Point> points(PlayerRef player) {
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (wand == null || chalk == null || !player.world().uid().equals(wand.plan().worldId())) {
      return List.of();
    }
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    ArchitectChalkFill.Shape shape = builder == null ? ArchitectChalkFill.Shape.OUTLINE
        : builder.preference(player, MasterBuilder.SHAPE);
    int height = byLevel(getConfig().wallHeightByLevel, builder == null ? 1 : builder.getActiveLevel(player));
    int key = Objects.hash(wand.mode(), wand.plan(), shape, height);
    Guide cached = guides.get(player.uuid());
    if (cached != null && cached.key() == key) {
      return cached.points();
    }
    List<ChalkWandItem.Point> points = ArchitectChalkFill.fill(wand.mode(), wand.plan(), shape, height, 1, chalk.arcRadiusLimit());
    guides.put(player.uuid(), new Guide(key, points));
    return points;
  }

  /** The next {@code most} empty guide cells in fill order within {@code range} of the dig that the player may build in. */
  private List<BlockRef> cells(PlayerRef player, List<ChalkWandItem.Point> points, Set<BlockRef> held, Loc from, int range, int most) {
    WorldRef world = player.world();
    double reach = (double) range * range;
    List<BlockRef> open = new ArrayList<>(most);
    Iterator<ChalkWandItem.Point> walk = points.iterator();
    while (walk.hasNext() && open.size() < most) {
      ChalkWandItem.Point point = walk.next();
      if (point.y() < world.minHeight() || point.y() >= world.maxHeight()
          || !world.isChunkLoaded(point.x() >> 4, point.z() >> 4)) {
        continue;
      }
      BlockRef block = world.blockAt(point.x(), point.y(), point.z());
      if ((block.isAir() || block.isReplaceable()) && !held.contains(block)
          && block.center().distanceSquared(from) <= reach && canBlockPlace(player, block.location())) {
        open.add(block);
      }
    }
    return open;
  }

  private record Guide(int key, List<ChalkWandItem.Point> points) {
  }

  /** Pays each cell with one of the dug blocks; a block the batch hands back goes to the inventory. */
  private record Spoil(PlayerRef player, Deque<ItemRef> spoil) implements BuildPayment {
    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      Iterator<ItemRef> walk = spoil.iterator();
      while (walk.hasNext()) {
        ItemRef item = walk.next();
        if (item.type().equals(unit.type())) {
          walk.remove();
          return item;
        }
      }
      return null;
    }

    @Override
    public void giveBack(ItemRef taken) {
      BuildPayment.give(player, List.of(taken));
    }
  }

  @ConfigDescription("Soil you dig with a shovel flies to your chalk guide and builds it instead of dropping.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a guide cell may be from the dug block at levels 1, 2 and 3, in blocks.", impact = "Higher values build guides farther from where you dig.")
    int[] rangeByLevel = {64, 96, 128};
    @ConfigDoc(value = "Layers a wall guide fills at Master Builder levels 1, 2 and 3.", impact = "Higher values build taller walls from the same digging.")
    int[] wallHeightByLevel = {2, 4, 6};
    @ConfigDoc(value = "Ticks a dug block flies before it is laid.", impact = "Higher values show a longer flight before the block sets.")
    int flightTicks = 8;
    @ConfigDoc(value = "Most dug blocks laid per tick.", impact = "Higher values lay big Tunneler digs faster at more server cost.")
    int blocksPerTick = 16;
  }
}
