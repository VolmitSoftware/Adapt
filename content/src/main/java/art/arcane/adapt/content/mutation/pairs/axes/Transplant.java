package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.axe.AxeFelling;
import art.arcane.adapt.content.adaptation.axe.upgraded.Timberfall;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Axes leading Architect, first ability: every natural tree a Timberfall fell brings down is remembered, log for log
 * and leaf for leaf, with its own leaves banked instead of dropped. A sneaking right-click on top of a block with an
 * axe sets the tree down there again, turned to the player's facing, logs paid one for one from what they carry.
 */
public final class Transplant extends PairAbility<Transplant.Config> {
  private static final String LANG = "mutated.signature.axes.architect.first.";
  /** Bank a fell's leaves with its shape instead of dropping them. */
  public static final PlayerPreference<CommonPreferences.Toggle> KEEP_CANOPY = CommonPreferences.toggle("keep-canopy",
      Text.key(LANG + "keep_canopy"), CommonPreferences.Toggle.ON);
  private static final Id API_FELLS = Id.adapt("axes/pair/transplant");
  private static final int MAX_BYTES = 32_768;
  private static final int MAX_PACE = 64;
  private final MutationStore.PlayerSlot<List<String>> shapes;
  private final Map<UUID, Felling> fellings = playerState();
  private final Map<UUID, Choice> choices = playerState();
  private final Set<UUID> building = ConcurrentHashMap.newKeySet();

  public Transplant(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dark_oak_sapling"));
    shapes = MutationStore.player(this, "shapes", DataCodecs.STRING_LIST, MAX_BYTES);
    Timberfall.onFell(API_FELLS, this::fellingFromApi);
  }

  @Override
  public void unregister() {
    Timberfall.onFell(API_FELLS, null);
    fellings.clear();
    choices.clear();
    building.clear();
    super.unregister();
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    return List.of(CommonPreferences.ENABLED, KEEP_CANOPY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().shapesByLevel, level), 1);
  }

  /** A Timberfall swing: the tree still stands while the break is handled, so its shape is read now. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.protectionProbe() && Timberfall.fells(e.block())) {
      remember(e.player(), e.block());
    }
  }

  /** A fell another ability asks Timberfall for: the tree still stands when the handler is asked. */
  private boolean fellingFromApi(PlayerRef player, BlockRef origin, Set<BlockRef> logs) {
    if (AxeFelling.isWood(origin.type())) {
      remember(player, origin);
    }
    return false;
  }

  private void remember(PlayerRef player, BlockRef origin) {
    int level = getActiveLevel(player);
    if (level <= 0 || fellings.containsKey(player.uuid())) {
      return;
    }
    Timberfall.Tree tree = Timberfall.tree(player, origin, byLevel(getConfig().logsByLevel, level));
    if (tree == null) {
      return;
    }
    List<BlockRef> logs = new ArrayList<>(tree.logs());
    BlockRef base = logs.stream().min(Comparator.comparingInt(BlockRef::y)
        .thenComparingDouble((BlockRef log) -> log.center().distanceSquared(origin.center()))).orElse(origin);
    logs.sort(Comparator.comparingInt(BlockRef::y));
    List<BlockRef> leaves = new ArrayList<>(tree.leaves());
    leaves.sort(Comparator.comparingInt(BlockRef::y));
    int room = Math.max(0, getConfig().maxBlocks - logs.size());
    leaves = leaves.subList(0, Math.min(leaves.size(), Math.min(room, byLevel(getConfig().leavesByLevel, level))));
    List<TransplantShape.Cell> cells = new ArrayList<>(logs.size() + leaves.size());
    for (BlockRef block : logs) {
      cells.add(cell(base, block, block.state()));
    }
    for (BlockRef block : leaves) {
      cells.add(cell(base, block, block.state()));
    }
    long felledAt = AdaptApi.clock().millis();
    store(player, new TransplantShape(quarter(player.location().yaw()), felledAt, Map.of(), List.copyOf(cells)), level);
    if (!keepsCanopy(player)) {
      return;
    }
    Map<BlockRef, Id> banked = new HashMap<>();
    for (BlockRef leaf : leaves) {
      if (ItemKinds.isLeaves(leaf.type())) {
        banked.put(leaf, leaf.type());
      }
    }
    if (banked.isEmpty()) {
      return;
    }
    Felling felling = new Felling(felledAt, Map.copyOf(banked), tree.leafType(), new AtomicBoolean());
    fellings.put(player.uuid(), felling);
    if (!AdaptApi.scheduler().runEntity(player, () -> settle(player, felling), getConfig().captureTicks)) {
      fellings.remove(player.uuid(), felling);
    }
  }

  /** The preference is saved on the mutation ability that holds this slot, not on the signature. */
  private boolean keepsCanopy(PlayerRef player) {
    MutationSlot slot = getSlot();
    Adaptation<?> ability = AdaptApi.content().adaptation(slot.pair().child(slot.adaptationKey())).orElse(null);
    return (ability == null ? KEEP_CANOPY.defaultValue() : ability.preference(player, KEEP_CANOPY)) == CommonPreferences.Toggle.ON;
  }

  private static TransplantShape.Cell cell(BlockRef base, BlockRef block, BlockStateRef state) {
    BlockStateRef kept = "false".equals(state.properties().get("persistent")) ? state.with("persistent", "true") : state;
    return new TransplantShape.Cell(block.x() - base.x(), block.y() - base.y(), block.z() - base.z(), kept);
  }

  /** The leaves of a banking fell drop nothing, but for one sapling to replant with. */
  @Handle(priority = EventPriority.LOW)
  public void on(BlockDropItemEvent e) {
    Felling felling = fellings.get(e.player().uuid());
    if (felling == null || !felling.leaves().containsKey(e.block()) || !ItemKinds.isLeaves(e.brokenState().type())) {
      return;
    }
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      if (sapling(drop.item().type()) && felling.sapling().compareAndSet(false, true)) {
        continue;
      }
      e.items().remove(drop);
    }
  }

  /** After the fell, every banked leaf that is gone joins the shape's bank; one sapling comes back if none dropped. */
  private void settle(PlayerRef player, Felling felling) {
    fellings.remove(player.uuid(), felling);
    Map<Id, Integer> bank = new HashMap<>();
    for (Map.Entry<BlockRef, Id> leaf : felling.leaves().entrySet()) {
      if (!leaf.getKey().type().equals(leaf.getValue())) {
        bank.merge(leaf.getValue(), 1, Integer::sum);
      }
    }
    if (bank.isEmpty() || !player.isOnline()) {
      return;
    }
    List<TransplantShape> kept = load(player);
    for (int i = 0; i < kept.size(); i++) {
      if (kept.get(i).felledAt() == felling.felledAt()) {
        kept.set(i, kept.get(i).withBank(bank));
      }
    }
    save(player, kept);
    Id sapling = felling.leafType() == null ? null : saplingOf(felling.leafType());
    if (!felling.sapling().get() && sapling != null) {
      BuildPayment.give(player, List.of(AdaptApi.platform().host().items().create(sapling, 1)));
    }
  }

  /** Sneak and right-click the top of a block with an axe: show the next remembered tree there, set down once the window closes. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || e.clickedFace() != BlockFace.UP || !player.isSneaking() || !ItemKinds.isAxe(player.inventory().mainHand())
        || AxeFelling.isWood(clicked.type()) || getActiveLevel(player) <= 0 || building.contains(player.uuid())
        || !readyToFire(player)) {
      return;
    }
    List<TransplantShape> kept = load(player);
    if (kept.isEmpty()) {
      return;
    }
    Choice before = choices.get(player.uuid());
    int index = before == null ? 0 : (before.index() + 1) % kept.size();
    Choice choice = new Choice(index, clicked.relative(BlockFace.UP), quarter(player.location().yaw()));
    choices.put(player.uuid(), choice);
    TransplantShape shape = kept.get(index);
    int window = getConfig().windowTicks;
    cue(choice.anchor().location(), new FxCue(AxesDeclarations.CUE_TRANSPLANT, args(shape, false, window)),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter plain) -> plain
            .column(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.8F), Math.min(12, shape.trunk() * 2), shape.trunk())
            .ring(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.8F), Math.max(1D, shape.crown()), 16, shape.trunk()));
    AdaptApi.scheduler().runEntity(player, () -> {
      if (choices.remove(player.uuid(), choice)) {
        fire(player, null, choice.anchor().location(), false, choice);
      }
    }, window);
  }

  @Override
  public Outcome run(BlockUse use) {
    Choice choice = context(Choice.class);
    PlayerRef player = use.player();
    List<TransplantShape> kept = load(player);
    if (choice == null || choice.index() >= kept.size() || building.contains(player.uuid())) {
      return Outcome.MISSED;
    }
    TransplantShape shape = kept.get(choice.index());
    int turns = Math.floorMod(choice.facing() - shape.facing(), 4);
    ArchitectSupplyPayment supply = AxesArchitectBuild.payment(player);
    Prepaid paid = new Prepaid();
    Map<Id, Integer> bank = new HashMap<>(shape.bank());
    ItemOps items = AdaptApi.platform().host().items();
    List<BuildBatch.Place> steps = new ArrayList<>();
    List<TransplantShape.Cell> ordered = new ArrayList<>(shape.cells());
    ordered.sort(Comparator.comparingInt(TransplantShape.Cell::dy));
    Set<Id> spent = new HashSet<>();
    for (TransplantShape.Cell cell : ordered) {
      BlockRef at = choice.anchor().relative(turnX(cell.dx(), cell.dz(), turns), cell.dy(), turnZ(cell.dx(), cell.dz(), turns));
      BlockStateRef state = turn(cell.state(), turns);
      Id item = state.placementItem();
      if (item == null || spent.contains(item) || !AxesArchitectBuild.open(at) || AxesArchitectBuild.occupied(at)
          || !canBlockPlace(player, at.location())) {
        continue;
      }
      ItemRef unit = items.create(item, 1);
      ItemRef taken = supply.take(unit);
      if (taken == null && cell.leaf() && bank.getOrDefault(state.type(), 0) > 0) {
        bank.merge(state.type(), -1, Integer::sum);
        taken = unit;
      } else if (taken != null) {
        paid.fromSupply.add(taken);
      }
      if (taken == null) {
        spent.add(item);
        continue;
      }
      paid.give(taken);
      steps.add(new BuildBatch.Place(at, state, unit));
    }
    if (steps.isEmpty()) {
      return Outcome.MISSED;
    }
    int pace = Math.max(1, Math.min(MAX_PACE, (int) Math.ceil(steps.size() / (double) Math.max(1, getConfig().riseTicks))));
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(pace).payFrom(paid).limit(steps.size())
        .onDone((BuildResult result) -> {
          building.remove(player.uuid());
          for (ItemRef left : paid.left()) {
            if (paid.fromSupply.contains(left)) {
              supply.giveBack(left);
            }
          }
        });
    for (BuildBatch.Place step : steps) {
      batch.place(step.block(), step.state(), step.unit());
    }
    building.add(player.uuid());
    if (!BuildBatches.start(batch.build())) {
      building.remove(player.uuid());
      for (ItemRef left : paid.left()) {
        if (paid.fromSupply.contains(left)) {
          supply.giveBack(left);
        }
      }
      return Outcome.MISSED;
    }
    kept.set(choice.index(), shape.withBank(Map.of()));
    save(player, kept);
    rise(player, choice.anchor(), shape, steps.size() / pace + 1);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private void rise(PlayerRef player, BlockRef anchor, TransplantShape shape, int ticks) {
    Loc at = anchor.location();
    cue(at, new FxCue(AxesDeclarations.CUE_TRANSPLANT, args(shape, true, ticks)), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter plain) -> plain.ring(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 1F), 1.2D, 12, 0.05D));
    int layers = Math.min(getConfig().maxLayerSounds, shape.height());
    for (int layer = 0; layer < layers; layer++) {
      boolean leafy = layer >= shape.trunk() - 1;
      Loc sound = at.add(0D, layer * (shape.height() / (double) layers), 0D);
      AdaptApi.scheduler().runAt(at, () -> AxesKit.plainSound(this, sound, player,
          leafy ? Sounds.BLOCK_GRASS_PLACE : Sounds.BLOCK_WOOD_PLACE, 0.5F, 1F), (long) layer * ticks / layers);
    }
  }

  private static FxArgs args(TransplantShape shape, boolean rise, int ticks) {
    Id log = shape.logType();
    Id leaves = shape.leafType();
    return FxArgs.builder().flag("rise", rise).integer("ticks", ticks).integer("height", shape.height())
        .integer("trunk", shape.trunk()).number("crown", shape.crown())
        .id("log", log == null ? Id.minecraft("oak_log") : log)
        .id("leaves", leaves == null ? Id.minecraft("oak_leaves") : leaves).build();
  }

  private void store(PlayerRef player, TransplantShape shape, int level) {
    List<TransplantShape> kept = load(player);
    kept.add(0, shape);
    int cap = Math.max(1, byLevel(getConfig().shapesByLevel, level));
    while (kept.size() > cap) {
      kept.remove(kept.size() - 1);
    }
    save(player, kept);
  }

  private List<TransplantShape> load(PlayerRef player) {
    List<TransplantShape> kept = new ArrayList<>();
    for (String line : shapes.getOr(player, List::of)) {
      TransplantShape shape = TransplantShape.decode(line);
      if (shape != null) {
        kept.add(shape);
      }
    }
    return kept;
  }

  private void save(PlayerRef player, List<TransplantShape> kept) {
    List<String> lines = new ArrayList<>(kept.size());
    for (TransplantShape shape : kept) {
      lines.add(shape.encode());
    }
    while (!shapes.set(player, List.copyOf(lines)) && lines.size() > 1) {
      lines.remove(lines.size() - 1);
    }
  }

  /** Quarter turns from south, the way yaw counts them. */
  static int quarter(float yaw) {
    return Math.floorMod(Math.round(yaw / 90F), 4);
  }

  static int turnX(int dx, int dz, int turns) {
    return switch (turns) {
      case 1 -> -dz;
      case 2 -> -dx;
      case 3 -> dz;
      default -> dx;
    };
  }

  static int turnZ(int dx, int dz, int turns) {
    return switch (turns) {
      case 1 -> dx;
      case 2 -> -dz;
      case 3 -> -dx;
      default -> dz;
    };
  }

  private static BlockStateRef turn(BlockStateRef state, int turns) {
    String axis = state.properties().get("axis");
    if (turns % 2 == 1 && axis != null && !"y".equals(axis)) {
      return state.with("axis", "x".equals(axis) ? "z" : "x");
    }
    return state;
  }

  private static boolean sapling(Id type) {
    String path = type.path();
    return path.endsWith("_sapling") || path.endsWith("_propagule") || path.endsWith("azalea");
  }

  private static @Nullable Id saplingOf(Id leaves) {
    ItemOps items = AdaptApi.platform().host().items();
    String path = leaves.path();
    String stem = path.endsWith("_leaves") ? path.substring(0, path.length() - "_leaves".length()) : path;
    for (String name : List.of(stem + "_sapling", stem + "_propagule", stem)) {
      Id candidate = Id.of(leaves.namespace(), name);
      if (items.isItem(candidate) && sapling(candidate)) {
        return candidate;
      }
    }
    return null;
  }

  /** The leaves a banking fell is clearing, the type each had, and whether its one sapling has dropped. */
  private record Felling(long felledAt, Map<BlockRef, Id> leaves, @Nullable Id leafType, AtomicBoolean sapling) {
  }

  /** The remembered tree shown on the last click, where it goes and the facing it turns to. */
  private record Choice(int index, BlockRef anchor, int facing) {
  }

  /** Blocks paid before the build starts; whatever the build does not place goes back where it came from. */
  private static final class Prepaid implements BuildPayment {
    private final Map<Id, Deque<ItemRef>> pool = new HashMap<>();
    private final Set<ItemRef> fromSupply = Collections.newSetFromMap(new IdentityHashMap<>());

    synchronized void give(ItemRef taken) {
      pool.computeIfAbsent(taken.type(), (Id ignored) -> new ArrayDeque<>()).addLast(taken);
    }

    @Override
    public synchronized @Nullable ItemRef take(ItemRef unit) {
      Deque<ItemRef> left = pool.get(unit.type());
      return left == null ? null : left.pollFirst();
    }

    @Override
    public synchronized void giveBack(ItemRef taken) {
      pool.computeIfAbsent(taken.type(), (Id ignored) -> new ArrayDeque<>()).addFirst(taken);
    }

    synchronized List<ItemRef> left() {
      List<ItemRef> all = new ArrayList<>();
      for (Deque<ItemRef> left : pool.values()) {
        all.addAll(left);
        left.clear();
      }
      return all;
    }
  }

  @ConfigDescription("Natural trees Timberfall fells are remembered with their canopy and set down again, paid log for log.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Tree shapes remembered at levels 1, 2 and 3.", impact = "Higher values keep more trees to choose from.")
    int[] shapesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Most logs a remembered tree keeps at levels 1, 2 and 3, as Timberfall's limits.", impact = "Higher values remember larger trees.")
    int[] logsByLevel = {80, 112, 144};
    @ConfigDoc(value = "Most leaves a remembered tree keeps at levels 1, 2 and 3, as Timberfall's limits.", impact = "Higher values remember fuller canopies.")
    int[] leavesByLevel = {192, 256, 320};
    @ConfigDoc(value = "Most blocks one remembered tree keeps.", impact = "Higher values cost more memory and build time.")
    int maxBlocks = 464;
    @ConfigDoc(value = "Ticks after a fell during which its leaves are banked.", impact = "Raise it if slow fells lose leaves.")
    int captureTicks = 100;
    @ConfigDoc(value = "Ticks a shown tree waits for another click to pick the next one before it is set down.", impact = "Higher values give more time to choose.")
    int windowTicks = 40;
    @ConfigDoc(value = "Ticks the tree takes to rise, base first.", impact = "Lower values build faster and load the server more per tick.")
    int riseTicks = 60;
    @ConfigDoc(value = "Most place sounds played while a tree rises.", impact = "Higher values sound each layer.")
    int maxLayerSounds = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
