package art.arcane.adapt.content.adaptation.excavation.upgraded;

import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.MutationTool;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.ToolUse;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.ViewerDisplayPort;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ShovelInHand;
import art.arcane.adapt.content.adaptation.excavation.blocks.ExcavationFuel;
import art.arcane.adapt.content.item.ToolItems;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.recipe.Ingredient;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Landshaper's stakes: the first stake sets the height, the second the far corner, and after a short preview the
 * ground between them is levelled to that height. Soft ground above is dug with the shovel from the hotbar and drops
 * into the inventory; holes below are filled with dirt, sand or gravel from the inventory. Placed blocks are never dug,
 * and columns beyond the height reach are left alone so nothing is left hanging.
 */
public final class GradingStakes extends MutationTool<GradingStakes.Data> {
  static final Id ID = Id.adapt("excavation/tool/grading_stakes");
  public static final CustomItem.Definition<Data> ITEM =
      ToolItems.builder(ID, Id.minecraft("stick"), Data.class, new Data()).build();
  private static final int HOTBAR = 9;
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final List<Id> FILL = List.of(Id.minecraft("dirt"), Id.minecraft("sand"), Id.minecraft("gravel"));
  private static final int STAKE_MARKER_TICKS = 1200;
  private static final Rgb OUTLINE = new Rgb(200, 160, 90);
  private static final Rgb STRING_COLOR = new Rgb(235, 230, 215);

  private static final Map<String, GradeHook> GRADE_HOOKS = new ConcurrentHashMap<>();
  private static final Map<String, Route> ROUTES = new ConcurrentHashMap<>();
  private static final Map<Object, CutRule> CUT_RULES = new ConcurrentHashMap<>();

  private final Landshaper landshaper;
  private final Map<UUID, Running> grades = new ConcurrentHashMap<>();

  /** The ground a grade levels: its world, its x and z bounds and the floor height it settles at. */
  public record Grade(WorldRef world, int minX, int maxX, int minZ, int maxZ, int height) {
  }

  /** A pair ability's part in a grade: it may take the grade over, and hears the finished batch. */
  public interface GradeHook {
    boolean replace(PlayerRef p, Grade g);

    void after(PlayerRef p, Grade g, List<BlockRef> cut, List<BlockRef> filled);
  }

  /**
   * Extra cells a grade may cut, such as rock, each broken by the rule at its own pace; the rule may also widen the
   * side limit. The column-reach rule stays: a cell the rule refuses still stops its column.
   */
  public interface CutRule {
    boolean cuts(PlayerRef player, BlockRef cell);

    int breakTicks(PlayerRef player, BlockRef cell);

    boolean breakCell(PlayerRef player, BlockRef cell);

    int sideBonus(PlayerRef player);

    @Nullable ItemRef fill(PlayerRef player, Id material);
  }

  /** Offered each stakes click before Grading Stakes handles it; true consumes it. */
  public interface Route {
    boolean use(PlayerRef player, ToolUse use, @Nullable BlockRef firstStake);
  }

  GradingStakes(Landshaper landshaper) {
    super(ITEM, landshaper, 1);
    this.landshaper = landshaper;
  }

  /** The first stake, once planted. */
  public static final class Data {
    @Nullable String world;
    int x;
    int y;
    int z;
  }

  @Override
  public List<RecipeSpec> recipes() {
    return List.of(RecipeSpec.shapeless(ID, List.of(Ingredient.of(Id.minecraft("stick")),
        Ingredient.of(Id.minecraft("stick")), Ingredient.of(Id.minecraft("string")),
        Ingredient.of(Id.minecraft("clay_ball"))), create(new Data())));
  }

  @Override
  public void applyLore(Data data, List<String> lines) {
    if (data.world != null) {
      lines.add(TextFormat.GRAY + Text.key("adapt.tool.excavation.grading_stakes.stake").withMarkup("x", String.valueOf(data.x)).withMarkup("y", String.valueOf(data.y)).withMarkup("z", String.valueOf(data.z)).resolve());
    }
    for (String usage : List.of("usage_level", "usage_pull", "usage_needs")) {
      lines.add(TextFormat.DARK_GRAY + Text.key("adapt.tool.excavation.grading_stakes." + usage).resolve());
    }
  }

  /** Adds a grade hook under {@code key} until the subscription is cancelled. */
  public static Subscription onGrade(String key, GradeHook hook) {
    GRADE_HOOKS.put(key, hook);
    return () -> GRADE_HOOKS.remove(key, hook);
  }

  /** Adds a cut rule until the subscription is cancelled. */
  public static Subscription extendCut(CutRule rule) {
    Object key = new Object();
    CUT_RULES.put(key, rule);
    return () -> CUT_RULES.remove(key, rule);
  }

  /**
   * Pays each grade fill from the cut rules first, then {@code inventory}, then for soil the added soil sources; what
   * comes back unplaced goes to the player.
   */
  static BuildPayment fillPayment(PlayerRef player, BuildPayment inventory) {
    return new BuildPayment() {
      @Override
      public @Nullable ItemRef take(ItemRef unit) {
        for (CutRule rule : CUT_RULES.values()) {
          ItemRef ruled = rule.fill(player, unit.type());
          if (ruled != null && !ruled.isEmpty()) {
            return ruled.copyWithAmount(1);
          }
        }
        ItemRef taken = inventory.take(unit);
        if (taken != null) {
          return taken;
        }
        if (FILL.contains(unit.type()) && ExcavationFuel.takeFromSources(player, 1) == 1) {
          return unit.copyWithAmount(1);
        }
        return null;
      }

      @Override
      public void giveBack(ItemRef taken) {
        BuildPayment.give(player, List.of(taken));
      }
    };
  }

  private static @Nullable CutRule cutRule(PlayerRef player, BlockRef cell) {
    for (CutRule rule : CUT_RULES.values()) {
      if (rule.cuts(player, cell)) {
        return rule;
      }
    }
    return null;
  }

  private static int sideBonus(PlayerRef player) {
    int bonus = 0;
    for (CutRule rule : CUT_RULES.values()) {
      bonus = Math.max(bonus, rule.sideBonus(player));
    }
    return bonus;
  }

  /** Adds a stakes click route under {@code key} until the subscription is cancelled. */
  public static Subscription useRoute(String key, Route route) {
    ROUTES.put(key, route);
    return () -> ROUTES.remove(key, route);
  }

  /** The first stake a stakes item holds; null when none is planted or its world is gone. */
  public static @Nullable BlockRef corner(ItemRef stakes) {
    Data data = ITEM.read(stakes).orElse(null);
    if (data == null || data.world == null) {
      return null;
    }
    WorldRef world = AdaptApi.platform().host().world(UUID.fromString(data.world));
    return world == null ? null : world.blockAt(data.x, data.y, data.z);
  }

  /**
   * The most ground a stakes item can level for {@code player}: every cell within the player's grade side of the first
   * stake, at its height. Null when no stake is planted or the player lacks Landshaper.
   */
  public static @Nullable Grade planned(PlayerRef player, ItemRef stakes) {
    BlockRef corner = corner(stakes);
    Landshaper landshaper = AdaptApi.content().adaptation(Landshaper.ID).filter(Landshaper.class::isInstance)
        .map(Landshaper.class::cast).orElse(null);
    int level = landshaper == null ? 0 : landshaper.getActiveLevel(player);
    if (corner == null || level <= 0) {
      return null;
    }
    int reach = landshaper.getGradeSide(level) - 1;
    return new Grade(corner.world(), corner.x() - reach, corner.x() + reach, corner.z() - reach, corner.z() + reach,
        corner.y());
  }

  @Override
  public void use(ToolUse use) {
    PlayerRef player = use.player();
    ItemRef item = use.item();
    if (!ROUTES.isEmpty()) {
      BlockRef first = corner(item);
      for (Route route : ROUTES.values()) {
        if (route.use(player, use, first)) {
          return;
        }
      }
    }
    if (!use.rightClick()) {
      return;
    }
    if (use.sneaking()) {
      store(player, item, new Data());
      Running pending = grades.remove(player.uuid());
      if (pending != null && pending.started().get()) {
        BuildBatches.cancel(player);
      }
      displays().clearViewer(landshaper.getId().toString(), player.uuid());
      HudStatus.show(player, TextFormat.GRAY + Text.key("adapt.tool.excavation.grading_stakes.pulled").resolve());
      return;
    }

    BlockRef block = use.block();
    if (block == null) {
      return;
    }
    Data data = read(item).orElse(null);
    if (data == null || data.world == null || !data.world.equals(block.world().uid().toString())) {
      Data first = new Data();
      first.world = block.world().uid().toString();
      first.x = block.x();
      first.y = block.y();
      first.z = block.z();
      store(player, item, first);
      UseDebounce.bound(player, UseDebounce.Target.of(block));
      displays().showBlock(landshaper.getId().toString(), "stake", player, block.location(), block.state(), OUTLINE,
          STAKE_MARKER_TICKS);
      plantStake(player, block, STAKE_MARKER_TICKS);
      return;
    }

    if (grades.containsKey(player.uuid()) || BuildBatches.isRunning(player)) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.busy").resolve());
      return;
    }
    int side = landshaper.getGradeSide(use.level()) + sideBonus(player);
    int minX = Math.min(data.x, block.x());
    int maxX = Math.max(data.x, block.x());
    int minZ = Math.min(data.z, block.z());
    int maxZ = Math.max(data.z, block.z());
    if (maxX - minX + 1 > side || maxZ - minZ + 1 > side) {
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.too_wide").withMarkup("size", String.valueOf(side)).resolve());
      return;
    }

    Grade planned = new Grade(block.world(), minX, maxX, minZ, maxZ, data.y);
    store(player, item, new Data());
    UseDebounce.bound(player, UseDebounce.Target.of(block));
    for (GradeHook hook : GRADE_HOOKS.values()) {
      if (hook.replace(player, planned)) {
        displays().clearViewer(landshaper.getId().toString(), player.uuid());
        return;
      }
    }
    Running grade = new Running(planned, new AtomicBoolean(), ConcurrentHashMap.newKeySet());
    grades.put(player.uuid(), grade);
    int preview = Math.max(1, landshaper.getConfig().gradePreviewTicks);
    BlockStateRef ghost = AdaptApi.platform().host().items().blockState(Id.minecraft("glass"));
    if (ghost != null) {
      displays().showCuboid(landshaper.getId().toString(), "plane", player, new Loc(block.world(), minX, data.y + 1, minZ),
          new Vec3(maxX - minX + 1, 0.1D, maxZ - minZ + 1), ghost, OUTLINE, preview);
    }
    plantStake(player, block, preview);
    ExcavationFidelity.line(landshaper.getId().toString(), "string", player,
        new Loc(block.world(), data.x + 0.5D, data.y + 1.6D, data.z + 0.5D),
        new Loc(block.world(), block.x() + 0.5D, block.y() + 1.6D, block.z() + 0.5D), STRING_COLOR, preview);
    if (!AdaptApi.scheduler().runEntity(player, () -> run(player, grade), preview, () -> grades.remove(player.uuid(), grade))) {
      grades.remove(player.uuid(), grade);
    }
  }

  /**
   * Sets a registered stake on top of {@code ground} for {@code ticks} where {@code player} may build; nothing where
   * blocks are not registered.
   */
  private void plantStake(PlayerRef player, BlockRef ground, int ticks) {
    BlockRef above = ground.relative(0, 1, 0);
    if (above.isAir() && landshaper.canBlockPlace(player, above.location())) {
      ExcavationDeclarations.STAKE.place(above, ticks);
    }
  }

  /** Whether {@code block}, broken by {@code player}'s running grade, sends its drops to the inventory. */
  boolean collects(PlayerRef player, BlockRef block) {
    Running grade = grades.get(player.uuid());
    return grade != null && grade.digging().contains(block.pos().asLong());
  }

  private void run(PlayerRef player, Running running) {
    if (grades.get(player.uuid()) != running) {
      return;
    }
    Grade grade = running.grade();
    displays().clearViewer(landshaper.getId().toString(), player.uuid());
    int level = level(player);
    int slot = shovelSlot(player);
    if (level <= 0 || !player.isOnline() || !player.world().uid().equals(grade.world().uid())) {
      grades.remove(player.uuid(), running);
      return;
    }
    if (slot < 0) {
      grades.remove(player.uuid(), running);
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.no_shovel").resolve());
      return;
    }
    player.inventory().setHeldSlot(slot);

    int reach = landshaper.getGradeHeight(level);
    List<BlockRef> cuts = new ArrayList<>();
    Map<Long, Ruled> ruled = new LinkedHashMap<>();
    List<BlockRef> fills = new ArrayList<>();
    for (int x = grade.minX(); x <= grade.maxX(); x++) {
      for (int z = grade.minZ(); z <= grade.maxZ(); z++) {
        BlockRef surface = grade.world().blockAt(x, grade.height(), z);
        if (!AdaptApi.scheduler().owns(surface.location())) {
          continue;
        }
        cut(player, surface, reach, cuts, ruled);
        fill(player, surface, reach, fills);
      }
    }
    cuts.sort(Comparator.comparingInt((BlockRef block) -> -block.y()));
    fills.sort(Comparator.comparingInt(BlockRef::y));
    if (cuts.isEmpty() && fills.isEmpty() && ruled.isEmpty()) {
      grades.remove(player.uuid(), running);
      landshaper.gradeDone(player, List.of(), BuildResult.Stop.DONE, 0, 0);
      return;
    }

    TaskHandle[] watch = new TaskHandle[1];
    BuildBatch.Builder batch = BuildBatch.of(landshaper, player)
        .limit(Math.max(1, landshaper.getConfig().gradeMaxBlocks))
        .pace(Math.max(1, landshaper.getConfig().gradeBlocksPerTick))
        .payFrom(fillPayment(player, BuildPayment.player(player)))
        .onDone((BuildResult result) -> {
          if (watch[0] != null) {
            watch[0].cancel();
          }
          grades.remove(player.uuid(), running);
          List<BlockRef> dug = dug(cuts);
          landshaper.gradeDone(player, dug, result.stop(), result.broken(), result.placed());
          List<BlockRef> filled = filled(fills);
          for (GradeHook hook : GRADE_HOOKS.values()) {
            hook.after(player, grade, dug, filled);
          }
        });
    int durability = Math.max(0, landshaper.getConfig().durabilityCostPerBlock);
    for (BlockRef cut : cuts) {
      running.digging().add(cut.pos().asLong());
      batch.breakWith(cut, durability,
          (ItemRef held) -> ItemKinds.isShovel(held) || ShovelInHand.bare(held) && ShovelInHand.virtual(player) != null);
    }
    Map<BlockRef, Id> units = assignFill(player.inventory(), cuts, fills);
    Id settled = gradeBlock(units, cuts);
    for (Map.Entry<BlockRef, Id> fill : units.entrySet()) {
      BlockStateRef state = AdaptApi.platform().host().items().blockState(fill.getValue());
      if (state != null) {
        batch.place(fill.getKey(), state);
      }
    }
    running.started().set(true);
    if (!BuildBatches.start(batch.build())) {
      grades.remove(player.uuid(), running);
      HudStatus.show(player, TextFormat.RED + Text.key("adapt.tool.excavation.grading_stakes.busy").resolve());
      return;
    }
    watch[0] = AdaptApi.scheduler().repeatEntity(player, () -> {
      if (ShovelInHand.resolve(player) == null) {
        BuildBatches.cancel(player);
      }
    }, 1, 1, () -> {
    });
    breakRuled(player, ruled);
    landshaper.gradeFx(player, grade.world(), grade.minX(), grade.maxX(), grade.minZ(), grade.maxZ(), grade.height(),
        settled);
  }

  /** The block a grade settles as: its first fill, else the first ground it cuts, else dirt. */
  static Id gradeBlock(Map<BlockRef, Id> units, List<BlockRef> cuts) {
    if (!units.isEmpty()) {
      return units.values().iterator().next();
    }
    return cuts.isEmpty() ? Id.minecraft("dirt") : cuts.get(0).type();
  }

  /**
   * Soft ground above the plane in this column, top down, when the column's ground ends within reach. The walk stops at
   * the first block that stays (placed, farmland, protected, not soft, or holding something up), so nothing above it is
   * left floating.
   */
  /** Breaks the cells cut rules claimed, top down, each after the rule's own break time. */
  private void breakRuled(PlayerRef player, Map<Long, Ruled> ruled) {
    List<Ruled> cells = new ArrayList<>(ruled.values());
    cells.sort(Comparator.comparingInt((Ruled entry) -> -entry.cell().y()));
    long delay = 0L;
    for (Ruled entry : cells) {
      BlockRef cell = entry.cell();
      CutRule rule = entry.rule();
      delay += Math.max(1, rule.breakTicks(player, cell));
      AdaptApi.scheduler().runEntity(player, () -> {
        if (player.isOnline() && landshaper.canBlockBreak(player, cell.location())) {
          rule.breakCell(player, cell);
        }
      }, delay);
    }
  }

  private void cut(PlayerRef player, BlockRef surface, int reach, List<BlockRef> cuts, Map<Long, Ruled> ruled) {
    if (ExcavationBlocks.isShovelable(surface.relative(0, reach + 1, 0).type())) {
      return;
    }
    for (int dy = reach; dy >= 1; dy--) {
      BlockRef block = surface.relative(0, dy, 0);
      BlockRef above = block.relative(0, 1, 0);
      boolean clear = holdsNothing(above) || ruled.containsKey(above.pos().asLong());
      Id type = block.type();
      if (ExcavationBlocks.softFor(player, type) && !FARMLAND.equals(type) && !Mutations.farmed(block)
          && clear && landshaper.canBlockBreak(player, block.location())) {
        cuts.add(block);
      } else if (!block.isAir() && !block.isReplaceable()) {
        CutRule rule = clear && landshaper.canBlockBreak(player, block.location()) ? cutRule(player, block) : null;
        if (rule == null) {
          return;
        }
        ruled.put(block.pos().asLong(), new Ruled(block, rule));
      }
    }
  }

  /** The open cells from the plane down to solid ground, when that ground lies within reach. */
  private void fill(PlayerRef player, BlockRef surface, int reach, List<BlockRef> fills) {
    List<BlockRef> hole = new ArrayList<>(reach);
    for (int dy = 0; dy < reach; dy++) {
      BlockRef block = surface.relative(0, -dy, 0);
      if (!block.isAir() && !block.isReplaceable()) {
        break;
      }
      hole.add(block);
    }
    if (hole.isEmpty()) {
      return;
    }
    BlockRef floor = hole.getLast().relative(0, -1, 0);
    if (floor.isAir() || floor.isReplaceable()) {
      return;
    }
    for (BlockRef cell : hole) {
      if (!landshaper.canBlockPlace(player, cell.location())) {
        return;
      }
    }
    fills.addAll(hole);
  }

  /** Air, a soft block or replaceable growth above: nothing that would be left floating or broken by the dig. */
  private static boolean holdsNothing(BlockRef above) {
    return above.isAir() || above.isReplaceable() || ExcavationBlocks.isShovelable(above.type());
  }

  /**
   * One fill item per cell, lowest first: what the inventory holds now plus what the cuts will drop, dirt, then sand,
   * then gravel. Cells beyond that supply ask for dirt, and the batch stops when none is left.
   */
  private static Map<BlockRef, Id> assignFill(PlayerInventoryRef inventory, List<BlockRef> cuts, List<BlockRef> fills) {
    Map<Id, Integer> supply = new LinkedHashMap<>();
    for (Id type : FILL) {
      supply.put(type, count(inventory, type));
    }
    for (BlockRef cut : cuts) {
      Id drop = fillDrop(cut.type());
      if (drop != null) {
        supply.merge(drop, 1, Integer::sum);
      }
    }
    Map<BlockRef, Id> units = new LinkedHashMap<>();
    for (BlockRef cell : fills) {
      Id unit = FILL.getFirst();
      for (Id type : FILL) {
        int left = supply.get(type);
        if (left > 0) {
          supply.put(type, left - 1);
          unit = type;
          break;
        }
      }
      units.put(cell, unit);
    }
    return units;
  }

  private static @Nullable Id fillDrop(Id cut) {
    if (!cut.isMinecraft()) {
      return null;
    }
    return switch (cut.path()) {
      case "dirt", "coarse_dirt", "rooted_dirt", "grass_block", "dirt_path", "mycelium", "podzol" -> FILL.getFirst();
      case "sand" -> FILL.get(1);
      case "gravel" -> FILL.get(2);
      default -> null;
    };
  }

  private static int count(PlayerInventoryRef inventory, Id type) {
    ItemRef unit = AdaptApi.platform().host().items().create(type, 1);
    int total = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && item.isSimilar(unit)) {
        total += item.amount();
      }
    }
    return total;
  }

  private void store(PlayerRef player, ItemRef item, Data data) {
    write(item, data);
    player.inventory().setMainHand(item);
  }

  /** The hotbar slot to grade with: a shovel, else an empty slot when bare hands dig as one; -1 without either. */
  private int shovelSlot(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    if (ItemKinds.isShovel(inventory.mainHand())) {
      return inventory.heldSlot();
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ItemKinds.isShovel(inventory.item(slot))) {
        return slot;
      }
    }
    if (ShovelInHand.virtual(player) == null) {
      return -1;
    }
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (ShovelInHand.bare(inventory.item(slot))) {
        return slot;
      }
    }
    return -1;
  }

  private static List<BlockRef> dug(List<BlockRef> cuts) {
    List<BlockRef> dug = new ArrayList<>(cuts.size());
    for (BlockRef cut : cuts) {
      if (cut.isAir()) {
        dug.add(cut);
      }
    }
    return dug;
  }

  private static ViewerDisplayPort displays() {
    return ViewerDisplayPort.current();
  }

  private static List<BlockRef> filled(List<BlockRef> fills) {
    List<BlockRef> filled = new ArrayList<>(fills.size());
    for (BlockRef fill : fills) {
      if (!fill.isAir() && !fill.isReplaceable()) {
        filled.add(fill);
      }
    }
    return filled;
  }

  private record Ruled(BlockRef cell, CutRule rule) {
  }

  private record Running(Grade grade, AtomicBoolean started, Set<Long> digging) {
  }
}
