package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.GradingStakes;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Excavation leading Architect, first ability: Grading Stakes with a placeable block in the off hand. Planting the
 * second stake digs the staked square out of soft ground and pours it full of the off-hand block up to the first
 * stake's level, and a sneak-right-click with the stakes pours a finished chalk guide the same way. The spoil goes to
 * the inventory, the blocks come from the inventory and Supply Line.
 */
public final class FoundationPour extends PairAbility<FoundationPour.Config> {
  private static final String HOOK = "excavation/foundation_pour";
  private static final int MAX_GHOSTS = 256;
  private static final int GHOST_TICKS = 60;
  private static final int HOTBAR = 9;
  private static final Rgb GHOST = new Rgb(200, 220, 255);

  private Subscription grade;
  private Subscription route;

  /** The column tops a pour covers: every cell is poured from its y down. */
  private record Plan(WorldRef world, List<Top> tops) {
  }

  private record Top(int x, int y, int z) {
  }

  public FoundationPour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
    requires(Landshaper.ID, ArchitectChalkLine.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    grade = GradingStakes.onGrade(HOOK, new GradingStakes.GradeHook() {
      @Override
      public boolean replace(PlayerRef player, GradingStakes.Grade grade) {
        return pourSquare(player, grade);
      }

      @Override
      public void after(PlayerRef player, GradingStakes.Grade grade, List<BlockRef> cut, List<BlockRef> filled) {
      }
    });
    route = StakeClicks.add(StakeClicks.POUR, this::pourGuide);
  }

  @Override
  public void unregister() {
    if (grade != null) {
      grade.cancel();
    }
    if (route != null) {
      route.cancel();
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, depth(level), 1);
    statLore(v, blocks(level), 2);
  }

  int depth(int level) {
    return byLevel(getConfig().depthByLevel, level);
  }

  int blocks(int level) {
    return byLevel(getConfig().maxBlocksByLevel, level);
  }

  private boolean pourSquare(PlayerRef player, GradingStakes.Grade grade) {
    if (getActiveLevel(player) <= 0 || ArchitectBuilds.placedState(player.inventory().offHand()) == null) {
      return false;
    }
    List<Top> tops = new ArrayList<>();
    for (int x = grade.minX(); x <= grade.maxX(); x++) {
      for (int z = grade.minZ(); z <= grade.maxZ(); z++) {
        tops.add(new Top(x, grade.height(), z));
      }
    }
    return fire(player, null, player.location(), false, new Plan(grade.world(), tops));
  }

  private boolean pourGuide(PlayerRef player, ToolUse use, @Nullable BlockRef first) {
    if (first != null || !use.rightClick() || !use.sneaking() || getActiveLevel(player) <= 0) {
      return false;
    }
    List<Top> tops = guideTops(player);
    if (tops.isEmpty()) {
      return false;
    }
    if (ArchitectBuilds.placedState(player.inventory().offHand()) == null) {
      HudStatus.show(player, TextFormat.GRAY + Text.key(PairMessages.signatureKey(getSlot()) + ".no_block").resolve(player));
      return true;
    }
    fire(player, null, player.location(), false, new Plan(player.world(), tops));
    return true;
  }

  /** The client uses the off hand after every stake click, which would set one more block at the stake. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() == Hand.OFF_HAND && e.action().isRightClick() && GradingStakes.ITEM.is(player.inventory().mainHand())
        && getActiveLevel(player) > 0 && ArchitectBuilds.placedState(player.inventory().offHand()) != null) {
      e.setUseItem(UseResult.DENY);
    }
  }

  /** The columns of the player's finished chalk guide: a box fills its whole square, a line or circle its cells. */
  private static List<Top> guideTops(PlayerRef player) {
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (chalk == null) {
      return List.of();
    }
    ArchitectChalkLine.Rect box = chalk.rectangle(player);
    List<Top> tops = new ArrayList<>();
    if (box != null) {
      for (int x = box.min().x(); x <= box.max().x(); x++) {
        for (int z = box.min().z(); z <= box.max().z(); z++) {
          tops.add(new Top(x, box.max().y(), z));
        }
      }
      return tops;
    }
    WandData wand = ArchitectChalkLine.plannedWand(player);
    if (wand == null || chalk.guide(player, wand).isEmpty()) {
      return List.of();
    }
    Set<Long> seen = new LinkedHashSet<>();
    for (Point point : ArchitectChalkFill.path(wand.mode(), wand.plan(), chalk.arcRadiusLimit())) {
      if (seen.add(((long) point.x() << 32) ^ (point.z() & 0xFFFFFFFFL))) {
        tops.add(new Top(point.x(), point.y(), point.z()));
      }
    }
    return tops;
  }

  @Override
  public Outcome run(BlockUse use) {
    Plan plan = context(Plan.class);
    PlayerRef player = use.player();
    ItemRef off = player.inventory().offHand();
    BlockStateRef state = ArchitectBuilds.placedState(off);
    if (plan == null || state == null || plan.tops().isEmpty()) {
      return Outcome.MISSED;
    }
    if (BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.upgrade.architect.master_builder.busy").resolve());
      return Outcome.MISSED;
    }
    int depth = depth(use.level());
    int most = blocks(use.level());
    boolean shovel = hasShovel(player.inventory());
    ItemRef unit = off.copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(this, player)
        .pace(Math.max(1, getConfig().blocksPerTick))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .onDone((BuildResult result) -> HudStatus.show(player, ArchitectBuilds.report(result)));
    int cells = 0;
    int dug = 0;
    List<Loc> ghosts = new ArrayList<>();
    for (Top top : plan.tops()) {
      List<BlockRef> column = column(player, plan.world(), top, depth, shovel);
      if (column.isEmpty()) {
        continue;
      }
      if (cells + column.size() > most) {
        break;
      }
      for (BlockRef cell : column) {
        if (!cell.isAir() && !cell.isReplaceable()) {
          batch.breakWithHotbar(cell, Math.max(0, getConfig().durabilityPerBlock), ItemKinds::isShovel);
          dug++;
        }
      }
      for (int index = column.size() - 1; index >= 0; index--) {
        batch.place(column.get(index), state, unit);
      }
      cells += column.size();
      if (ghosts.size() < MAX_GHOSTS) {
        ghosts.add(column.getFirst().location());
      }
    }
    if (cells == 0) {
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.upgrade.architect.master_builder.nothing").resolve());
      return Outcome.MISSED;
    }
    if (!BuildBatches.start(batch.build())) {
      return Outcome.MISSED;
    }
    if (!shovel && dug == 0) {
      HudStatus.show(player, TextFormat.YELLOW + Text.key("adapt.tool.excavation.grading_stakes.no_shovel").resolve());
    }
    pourFx(player, plan, state, cells, depth, ghosts);
    return Outcome.QUIET;
  }

  /**
   * The cells of one column from the top down to {@code depth}: open cells and natural soft ground the player may break
   * and build in, until the first cell that stays, so the pour sits on rock instead of reaching below it.
   */
  private List<BlockRef> column(PlayerRef player, WorldRef world, Top top, int depth, boolean shovel) {
    List<BlockRef> column = new ArrayList<>();
    for (int down = 0; down < depth; down++) {
      int y = top.y() - down;
      if (y < world.minHeight() || y >= world.maxHeight() || !world.isChunkLoaded(top.x() >> 4, top.z() >> 4)) {
        break;
      }
      BlockRef cell = world.blockAt(top.x(), y, top.z());
      if (!AdaptApi.scheduler().owns(cell.location())) {
        break;
      }
      boolean open = cell.isAir() || cell.isReplaceable();
      boolean soft = !open && shovel && ExcavationBlocks.softFor(player, cell.type()) && !cell.isLiquid()
          && cell.blockEntityData() == null && cell.container() == null && !XpProvenance.isPlayerPlaced(cell)
          && !Mutations.farmed(cell) && canBlockBreak(player, cell.location());
      if ((!open && !soft) || !canBlockPlace(player, cell.location())) {
        break;
      }
      column.add(cell);
    }
    return column;
  }

  private static boolean hasShovel(PlayerInventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isShovel(inventory.item(slot))) {
        return true;
      }
    }
    return false;
  }

  /** Cue {@code excavation/foundation_pour} over the poured ground, and a ghost of the finished top for the pourer. */
  private void pourFx(PlayerRef player, Plan plan, BlockStateRef state, int cells, int depth, List<Loc> ghosts) {
    int minX = Integer.MAX_VALUE;
    int maxX = Integer.MIN_VALUE;
    int minZ = Integer.MAX_VALUE;
    int maxZ = Integer.MIN_VALUE;
    int top = Integer.MIN_VALUE;
    for (Top each : plan.tops()) {
      minX = Math.min(minX, each.x());
      maxX = Math.max(maxX, each.x());
      minZ = Math.min(minZ, each.z());
      maxZ = Math.max(maxZ, each.z());
      top = Math.max(top, each.y());
    }
    Loc center = new Loc(plan.world(), (minX + maxX + 1) / 2D, top + 1D, (minZ + maxZ + 1) / 2D);
    Id block = state.type();
    ExcavationFidelity.cue(this, center, "foundation_pour", FxArgs.builder().id("block", block)
            .integer("width", maxX - minX + 1).integer("length", maxZ - minZ + 1).integer("depth", depth)
            .integer("cells", cells).build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.blockCrack(state), 12, 0D, 0.3D, 0D, 1.2D, 0.05D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 0.8F));
    MarkPort marks = MarkPort.current();
    if (!marks.renders(player)) {
      return;
    }
    for (Loc at : ghosts) {
      marks.ghost(getId().toString(), "pour-" + at.blockX() + ":" + at.blockY() + ":" + at.blockZ(), player, at, state,
          new MarkStyle(GHOST, 0.35F, 1F, true, false), GHOST_TICKS);
    }
  }

  @ConfigDescription("Grading Stakes with a block in your off hand dig the staked square or a chalk guide out of soft ground and pour it full of that block.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How deep a pour digs and fills, from the first stake's level, at levels 1, 2 and 3.", impact = "Higher values pour thicker footings.")
    int[] depthByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most blocks one pour lays at levels 1, 2 and 3.", impact = "Higher values pour larger squares and longer guides at once.")
    int[] maxBlocksByLevel = {256, 768, 1536};
    @ConfigDoc(value = "Shovel durability lost per block dug for a pour.", impact = "Higher values wear the shovel out faster.")
    int durabilityPerBlock = 1;
    @ConfigDoc(value = "Blocks dug or poured per tick, before the server-wide cap.", impact = "Higher values finish sooner but cost more per tick.")
    int blocksPerTick = 64;
  }
}
