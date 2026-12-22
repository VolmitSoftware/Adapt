package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pickaxes leading Architect, third ability: an Earthshaker bore that breaks into a ravine, a deep gap or a fluid lays
 * the rock it just cut as a 3-wide floor running on along the bore, then cobblestone from the inventory, until it meets
 * ground or runs its length. The top level adds a curb on both edges, and a sloped bore lays stairs at the same slope.
 */
public final class Spanwork extends PairAbility<Spanwork.Config> {
  private static final int FLOOR_PROBE = 3;
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private Subscription bored = Subscription.NONE;

  public Spanwork(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_slab"));
    requires(MasterBuilder.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    bored.cancel();
    bored = Earthshaker.onBored(this::on);
  }

  @Override
  public void unregister() {
    bored.cancel();
    bored = Subscription.NONE;
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().spanLengthByLevel, level), 1);
    statLore(v, onOff(level >= getConfig().curbLevel), 2);
  }

  private void on(Earthshaker.Bore bore) {
    PlayerRef player = bore.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || bore.face() == BlockFace.UP || bore.face() == BlockFace.DOWN) {
      return;
    }
    fire(player, null, bore.origin().location(), false, bore);
  }

  @Override
  public Outcome run(BlockUse use) {
    Earthshaker.Bore bore = context(Earthshaker.Bore.class);
    if (bore == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    TunnelBuilder.Frame frame = TunnelBuilder.Frame.of(bore);
    Layout layout = Layout.of(frame, bore);
    if (!gap(layout)) {
      return Outcome.MISSED;
    }
    boolean sloped = frame.sloped(getConfig().stairPitchDegrees);
    int steps = byLevel(getConfig().spanLengthByLevel, use.level());
    List<List<BlockRef>> columns = plan(layout, sloped, steps, use.level() >= getConfig().curbLevel);
    int cells = 0;
    for (List<BlockRef> column : columns) {
      cells += column.size();
    }
    if (cells == 0) {
      return Outcome.MISSED;
    }
    Id inventory = TunnelBuilder.material(player, bore.broken());
    Map<Id, Integer> pool = new LinkedHashMap<>();
    Map<Id, ItemRef> samples = new HashMap<>();
    lift(bore, frame, pool, samples, cells);
    if (pool.isEmpty() && inventory == null) {
      return Outcome.MISSED;
    }
    BuildPayment fallback = new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class));
    RubblePayment payment = new RubblePayment(pool, samples, fallback);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick)).payFrom(payment);
    Map<Id, Integer> unitsLeft = new LinkedHashMap<>(pool);
    BlockRef first = null;
    BlockRef last = null;
    Id shown = COBBLESTONE;
    for (int step = 0; step < columns.size(); step++) {
      for (BlockRef cell : columns.get(step)) {
        boolean curb = cell.y() > layout.floorY(step + 1, sloped);
        Id unit = next(unitsLeft, inventory);
        BlockStateRef state = sloped && !curb ? stair(unit, layout) : items().blockState(unit);
        if (state == null || unit == null) {
          continue;
        }
        batch.place(cell, state, items().create(unit, 1));
        if (first == null) {
          first = cell;
          shown = unit;
        }
        last = cell;
      }
    }
    if (first == null) {
      payment.leftover().forEach((ItemRef stack) -> BuildPayment.give(player, List.of(stack)));
      return Outcome.MISSED;
    }
    BlockRef from = first;
    BlockRef to = last;
    Id shownBlock = shown;
    int ticks = (int) Math.ceil((double) cells / Math.max(1, getConfig().blocksPerTick));
    BuildBatches.startAfter(player, batch.onDone((BuildResult result) -> {
      List<ItemRef> rest = payment.leftover();
      if (!rest.isEmpty()) {
        BuildPayment.give(player, rest);
      }
      if (result.placed() > 0) {
        addStat(player, "pickaxe.architect.spanwork.blocks", result.placed());
      }
    }).build());
    cue(from.center(), new FxCue(PickaxesDeclarations.CUE_SPANWORK, FxArgs.builder().id("block", shownBlock)
            .vector("to", to.center().position()).integer("ticks", Math.max(1, ticks)).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallbackFx) -> fallbackFx.sound(Sounds.BLOCK_STONE_PLACE, 0.6F, 0.9F)
            .particle(Particles.blockCrack(from.state()), 6, 0D, 0D, 0D, 0.4D, 0D));
    return Outcome.QUIET;
  }

  /** Whether the bore opened onto a gap: the cell beyond is open and has no floor within three blocks or holds fluid. */
  private boolean gap(Layout layout) {
    BlockRef ahead = layout.at(1, 0, layout.walkY());
    if (!ahead.isAir() && !ahead.isLiquid() && !ahead.isReplaceable()) {
      return false;
    }
    BlockRef floor = layout.at(1, 0, layout.floorY());
    if (ahead.isLiquid() || floor.isLiquid()) {
      return true;
    }
    for (int depth = 1; depth <= FLOOR_PROBE; depth++) {
      BlockRef below = layout.at(1, 0, layout.walkY() - depth);
      if (below.isSolid() && !below.isLiquid()) {
        return false;
      }
    }
    return true;
  }

  /** The cells of each step along the span, floor columns then curb, stopping at the first ground or wall. */
  private List<List<BlockRef>> plan(Layout layout, boolean sloped, int length, boolean curb) {
    List<List<BlockRef>> columns = new ArrayList<>();
    int half = Math.max(0, getConfig().width / 2);
    for (int step = 1; step <= length; step++) {
      int y = layout.floorY(step, sloped);
      BlockRef centre = layout.at(step, 0, y);
      BlockRef walking = layout.at(step, 0, y + 1);
      if ((centre.isSolid() && !centre.isLiquid()) || (walking.isSolid() && !walking.isLiquid())) {
        break;
      }
      List<BlockRef> column = new ArrayList<>();
      for (int across = -half; across <= half; across++) {
        BlockRef cell = layout.at(step, across, y);
        if ((cell.isAir() || cell.isReplaceable()) && !occupied(cell)) {
          column.add(cell);
        }
      }
      if (curb) {
        for (int edge = -half; edge <= half; edge += Math.max(1, 2 * half)) {
          BlockRef cell = layout.at(step, edge, y + 1);
          if (cell.isAir() && !occupied(cell)) {
            column.add(cell);
          }
        }
      }
      columns.add(column);
    }
    return columns;
  }

  /** Lifts the bore's rock drops out of the world into {@code pool}, enough for {@code wanted} blocks. */
  private void lift(Earthshaker.Bore bore, TunnelBuilder.Frame frame, Map<Id, Integer> pool, Map<Id, ItemRef> samples,
                    int wanted) {
    Box area = new Box(frame.minX() - 1D, frame.minY() - 1D, frame.minZ() - 1D, frame.maxX() + 2D, frame.maxY() + 2D,
        frame.maxZ() + 2D);
    int taken = 0;
    for (EntityRef entity : frame.world().entitiesIn(area, (EntityRef found) -> found instanceof ItemEntityRef)) {
      ItemEntityRef drop = (ItemEntityRef) entity;
      ItemRef stack = drop.item();
      if (taken >= wanted || !entity.isValid() || stack == null || stack.isEmpty() || drop.thrower() != null
          || !getConfig().rubbleItems.contains(stack.type().toString()) || items().blockState(stack.type()) == null) {
        continue;
      }
      int use = Math.min(stack.amount(), wanted - taken);
      pool.merge(stack.type(), use, Integer::sum);
      samples.putIfAbsent(stack.type(), stack.copyWithAmount(1));
      taken += use;
      if (use >= stack.amount()) {
        drop.remove();
      } else {
        ItemRef rest = stack.copy();
        rest.setAmount(stack.amount() - use);
        drop.setItem(rest);
      }
    }
  }

  /** The next rock to lay: lifted rubble first, then the inventory block. */
  private static @Nullable Id next(Map<Id, Integer> left, @Nullable Id inventory) {
    for (Map.Entry<Id, Integer> entry : left.entrySet()) {
      if (entry.getValue() > 0) {
        entry.setValue(entry.getValue() - 1);
        return entry.getKey();
      }
    }
    return inventory;
  }

  private static @Nullable BlockStateRef stair(@Nullable Id unit, Layout layout) {
    if (unit == null) {
      return null;
    }
    BlockStateRef stair = ArchitectSmartShape.stairFacing(Id.minecraft(unit.path() + "_stairs"), layout.travel,
        layout.ascending);
    return stair != null ? stair : ArchitectSmartShape.stairFacing(Id.minecraft("cobblestone_stairs"), layout.travel,
        layout.ascending);
  }

  private static boolean occupied(BlockRef block) {
    Box cell = new Box(block.x(), block.y(), block.z(), block.x() + 1D, block.y() + 1D, block.z() + 1D);
    for (EntityRef entity : block.world().entitiesIn(cell.expand(2D),
        (EntityRef found) -> found instanceof LivingRef && !found.has(EntityTrait.DISPLAY))) {
      if (entity.boundingBox().overlaps(cell)) {
        return true;
      }
    }
    return false;
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  /** Where the span runs: the bore's far edge, its width axis, its floor height and its slope. */
  static final class Layout {
    final Earthshaker.Bore bore;
    final TunnelBuilder.Frame frame;
    final Vec3 travel;
    final boolean ascending;
    private final int baseX;
    private final int baseZ;
    private final int dx;
    private final int dz;

    private Layout(Earthshaker.Bore bore, TunnelBuilder.Frame frame, int baseX, int baseZ) {
      this.bore = bore;
      this.frame = frame;
      this.travel = frame.travel();
      this.ascending = frame.ascending();
      this.baseX = baseX;
      this.baseZ = baseZ;
      this.dx = bore.face().dx();
      this.dz = bore.face().dz();
    }

    static Layout of(TunnelBuilder.Frame frame, Earthshaker.Bore bore) {
      int dx = bore.face().dx();
      int dz = bore.face().dz();
      int baseX = dx > 0 ? frame.maxX() : dx < 0 ? frame.minX() : (frame.minX() + frame.maxX()) / 2;
      int baseZ = dz > 0 ? frame.maxZ() : dz < 0 ? frame.minZ() : (frame.minZ() + frame.maxZ()) / 2;
      return new Layout(bore, frame, baseX, baseZ);
    }

    int walkY() {
      return frame.minY();
    }

    int floorY() {
      return frame.minY() - 1;
    }

    /** The floor height {@code step} cells out: level, or one higher or lower each cell on a slope. */
    int floorY(int step, boolean sloped) {
      return sloped ? floorY() + (ascending ? step : -step) : floorY();
    }

    /** The block {@code step} cells beyond the face and {@code across} cells to the side, at height {@code y}. */
    BlockRef at(int step, int across, int y) {
      int x = baseX + (dx * step) + (dz != 0 ? across : 0);
      int z = baseZ + (dz * step) + (dx != 0 ? across : 0);
      return frame.world().blockAt(x, y, z);
    }
  }

  @ConfigDescription("An Earthshaker bore that breaks into a ravine or fluid lays the rock it cut as a floor across it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the span runs at levels 1, 2 and 3.", impact = "Higher values bridge wider gaps.")
    int[] spanLengthByLevel = {8, 16, 24};
    @ConfigDoc(value = "Width of the span in blocks.", impact = "Higher values lay a broader floor.")
    int width = 3;
    @ConfigDoc(value = "Level from which the span gets a 1-high curb on both edges.", impact = "Lower values add the curb sooner.")
    int curbLevel = 3;
    @ConfigDoc(value = "Blocks laid per tick, before the server-wide cap.", impact = "Higher values lay the span faster.")
    int blocksPerTick = 4;
    @ConfigDoc(value = "Look pitch in degrees from which a bore counts as sloped and the span is laid as stairs.", impact = "Lower values lay stairs on gentler slopes.")
    double stairPitchDegrees = 20D;
    @ConfigDoc(value = "Item ids of dropped rock the span takes from the bore before the inventory.", impact = "Add a rock to let its drops pave the span.")
    public List<String> rubbleItems = new ArrayList<>(List.of("minecraft:cobblestone", "minecraft:cobbled_deepslate",
        "minecraft:andesite", "minecraft:diorite", "minecraft:granite", "minecraft:tuff"));
  }
}
