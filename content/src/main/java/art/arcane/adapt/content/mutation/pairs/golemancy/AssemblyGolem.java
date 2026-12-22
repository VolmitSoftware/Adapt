package art.arcane.adapt.content.mutation.pairs.golemancy;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Golemancy leading Crafting, first ability: an item put in a frame on a crafting table near a working Sorter's or
 * Gatherer's home makes that table an order. The golem crafts the item from its home chest, from level 2 crafting the
 * parts it lacks on the way, and the results and recipe remainders go back to the chest.
 */
public final class AssemblyGolem extends PairAbility<AssemblyGolem.Config> {
  private static final Id TABLE = Id.minecraft("crafting_table");
  private static final Set<Id> FRAMES = Set.of(Id.minecraft("item_frame"), Id.minecraft("glow_item_frame"));
  private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
  private static final Id CRAFT_SOUND = Id.minecraft("ui.loom.take_result");
  private static final int HOLD_TICKS = 10;
  private static final int STORED_BYTES = 4_096;

  private final MutationStore.ChunkSlot<List<String>> stored;
  private final Map<String, Long> readyAt = new ConcurrentHashMap<>();

  public AssemblyGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("item_frame"));
    setInterval(250);
    stored = MutationStore.chunk(this, "orders", DataCodecs.STRING_LIST, STORED_BYTES);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().craftMillisByLevel, level) / 1000D, 1), 1);
    statLore(v, Format.f(byLevel(getConfig().depthByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().tablesByLevel, level), 0), 3);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void unregister() {
    readyAt.clear();
    super.unregister();
  }

  /** Putting an item in a frame on a crafting table: the platform cannot read a frame's item, so the placing click names it. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    EntityRef frame = e.clicked();
    if (e.isCancelled() || !FRAMES.contains(frame.type()) || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef held = player.inventory().hand(e.hand());
    BlockRef table = tableUnder(frame);
    if (held == null || held.isEmpty() || table == null || order(table.world(), table.pos().x(), table.pos().y(), table.pos().z()) != null
        || !canInteract(player, table.location())) {
      return;
    }
    fire(player, null, table.location(), false, new Placed(table, frame, held.type()));
  }

  /** Punching the frame takes its item out, which ends the order. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !FRAMES.contains(e.entity().type())) {
      return;
    }
    BlockRef table = tableUnder(e.entity());
    Order order = table == null ? null : order(table.world(), table.pos().x(), table.pos().y(), table.pos().z());
    if (order != null && order.frame().equals(e.entity().uuid())) {
      forget(table.world(), order);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Placed placed = context(Placed.class);
    if (placed == null) {
      return Outcome.MISSED;
    }
    BlockRef table = placed.table();
    Order order = new Order(table.pos().x(), table.pos().y(), table.pos().z(), use.player().uuid(), placed.frame().uuid(), placed.target());
    return remember(table.world(), order) ? Outcome.QUIET : Outcome.MISSED;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> pulse(player));
      }
    }
  }

  /** Lets every working Sorter and Gatherer of the player craft at the ordered tables round its home. */
  void pulse(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !requirementsMet(player)) {
      return;
    }
    long now = System.currentTimeMillis();
    for (GolemHandle golem : Golems.all(player.uuid())) {
      GolemAnchor home = golem.state().homeChest();
      InventoryRef chest = home == null || !working(golem) ? null : Golems.homeChest(golem);
      if (chest != null) {
        work(player, golem, home, chest, level, now);
      }
    }
    if (readyAt.size() > 256) {
      readyAt.values().removeIf((Long at) -> at <= now);
    }
  }

  private static boolean working(GolemHandle golem) {
    return golem.state().mode() == GolemMode.WORK && (Golems.runs(golem, GolemCoreType.SORTER) || Golems.runs(golem, GolemCoreType.GATHERER));
  }

  private void work(PlayerRef player, GolemHandle golem, GolemAnchor home, InventoryRef chest, int level, long now) {
    WorldRef world = golem.entity().location().world();
    int tables = 0;
    for (Order order : ordersNear(world, home)) {
      if (tables >= byLevel(getConfig().tablesByLevel, level)) {
        return;
      }
      BlockRef table = world.blockAt(order.x(), order.y(), order.z());
      if (table == null || !TABLE.equals(table.type()) || !frameStands(world, order)) {
        forget(world, order);
        continue;
      }
      if (!order.owner().equals(player.uuid()) || !canInteract(player, table.location()) || !canAccessChest(player, table.location())) {
        continue;
      }
      tables++;
      String key = world.uid() + ":" + order.x() + ":" + order.y() + ":" + order.z();
      Long ready = readyAt.get(key);
      if (ready != null && now < ready) {
        continue;
      }
      ItemRef made = craft(chest, order.target(), byLevel(getConfig().depthByLevel, level), golem.entity());
      if (made != null) {
        readyAt.put(key, now + byLevel(getConfig().craftMillisByLevel, level));
        show(player, golem.entity(), table, made);
      }
    }
  }

  /** Crafts one {@code target} from the chest; the result, or null when an ingredient is missing or there is no room. */
  private @Nullable ItemRef craft(InventoryRef chest, Id target, int depth, MobRef golem) {
    ItemRef sample = AdaptApi.platform().host().items().create(target, 1);
    if (chest.remainingAfterAdd(sample) > 0) {
      return null;
    }
    CraftPlanner.Plan plan = CraftPlanner.plan(chest, target, depth, getConfig().planBudget);
    if (plan == null) {
      return null;
    }
    ItemRef result = plan.result().copy();
    for (int slot = 0; slot < plan.slots.size(); slot++) {
      ItemRef after = plan.slots.get(slot);
      if (after == null) {
        chest.clear(slot);
      } else {
        chest.setItem(slot, after);
      }
    }
    Loc at = golem.location();
    for (ItemRef stack : plan.made) {
      for (ItemRef rest : chest.addItem(stack)) {
        at.world().dropItem(at.position(), rest);
      }
    }
    return result;
  }

  /** The golem leans over the table holding the result; a burst of the result's crumbs comes off the table top. */
  private void show(PlayerRef owner, MobRef golem, BlockRef table, ItemRef made) {
    GolemHands.hold(golem, made.copyWithAmount(1), HOLD_TICKS);
    Loc top = table.center().add(0D, 0.55D, 0D);
    Vec3 hand = golem.location().position().add(0D, golem.height() * 0.6D, 0D).subtract(top.position());
    cue(top, new FxCue(GolemancyDeclarations.CUE_ASSEMBLY_GOLEM, FxArgs.builder().id("item", made.type()).vector("hand", hand).build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.particle(Particles.itemCrack(made), 5, 0D, 0.1D, 0D, 0.15D, 0.05D)
            .sound(CRAFT_SOUND, 0.5F, 1.1F));
  }

  private static @Nullable BlockRef tableUnder(EntityRef frame) {
    Loc at = frame.location();
    WorldRef world = at.world();
    if (world == null) {
      return null;
    }
    for (int[] side : SIDES) {
      BlockRef block = world.blockAt(at.blockX() + side[0], at.blockY() + side[1], at.blockZ() + side[2]);
      if (block != null && TABLE.equals(block.type())) {
        return block;
      }
    }
    return null;
  }

  private static boolean frameStands(WorldRef world, Order order) {
    for (EntityRef near : world.nearbyEntities(new Vec3(order.x() + 0.5D, order.y() + 0.5D, order.z() + 0.5D), 1.5D, 1.5D, 1.5D)) {
      if (near.uuid().equals(order.frame()) && near.isValid()) {
        return true;
      }
    }
    return false;
  }

  private List<Order> ordersNear(WorldRef world, GolemAnchor home) {
    double radius = getConfig().tableRadius;
    List<Order> near = new ArrayList<>();
    for (int cx = (int) Math.floor(home.x() - radius) >> 4; cx <= (int) Math.floor(home.x() + radius) >> 4; cx++) {
      for (int cz = (int) Math.floor(home.z() - radius) >> 4; cz <= (int) Math.floor(home.z() + radius) >> 4; cz++) {
        List<String> lines = stored.get(world, cx, cz);
        for (String line : lines == null ? List.<String>of() : lines) {
          Order order = Order.parse(line);
          if (order != null && order.distanceSquared(home) <= radius * radius) {
            near.add(order);
          }
        }
      }
    }
    return near;
  }

  private @Nullable Order order(WorldRef world, int x, int y, int z) {
    List<String> lines = stored.get(world, x >> 4, z >> 4);
    for (String line : lines == null ? List.<String>of() : lines) {
      Order order = Order.parse(line);
      if (order != null && order.x() == x && order.y() == y && order.z() == z) {
        return order;
      }
    }
    return null;
  }

  private boolean remember(WorldRef world, Order order) {
    List<String> lines = new ArrayList<>(chunkLines(world, order));
    lines.removeIf((String line) -> Order.parse(line) == null || Order.parse(line).samePlace(order));
    lines.add(order.encode());
    return stored.set(world, order.x() >> 4, order.z() >> 4, lines);
  }

  private void forget(WorldRef world, Order order) {
    List<String> lines = new ArrayList<>(chunkLines(world, order));
    if (lines.removeIf((String line) -> Order.parse(line) == null || Order.parse(line).samePlace(order))) {
      stored.set(world, order.x() >> 4, order.z() >> 4, lines.isEmpty() ? null : lines);
    }
  }

  private List<String> chunkLines(WorldRef world, Order order) {
    List<String> lines = stored.get(world, order.x() >> 4, order.z() >> 4);
    return lines == null ? List.of() : lines;
  }

  private record Placed(BlockRef table, EntityRef frame, Id target) {
  }

  /** A framed table: where it is, whose it is, the frame, and the item it orders. */
  private record Order(int x, int y, int z, UUID owner, UUID frame, Id target) {
    String encode() {
      return x + ";" + y + ";" + z + ";" + owner + ";" + frame + ";" + target;
    }

    static @Nullable Order parse(String line) {
      String[] part = line.split(";");
      if (part.length != 6) {
        return null;
      }
      try {
        return new Order(Integer.parseInt(part[0]), Integer.parseInt(part[1]), Integer.parseInt(part[2]), UUID.fromString(part[3]),
            UUID.fromString(part[4]), Id.parse(part[5]));
      } catch (IllegalArgumentException e) {
        return null;
      }
    }

    boolean samePlace(Order other) {
      return x == other.x && y == other.y && z == other.z;
    }

    double distanceSquared(GolemAnchor home) {
      double dx = x - home.x();
      double dy = y - home.y();
      double dz = z - home.z();
      return dx * dx + dy * dy + dz * dz;
    }
  }

  @ConfigDescription("An item framed on a crafting table near a working Sorter's or Gatherer's home is crafted from the home chest, parts included.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds between two crafts at one table at levels 1, 2 and 3.", impact = "Lower values craft faster.")
    long[] craftMillisByLevel = {2_000L, 1_000L, 500L};
    @ConfigDoc(value = "Steps of parts the golem crafts on the way to the framed item at levels 1, 2 and 3; 0 crafts only the item itself.", impact = "Higher values craft from rawer materials.")
    int[] depthByLevel = {0, 2, 3};
    @ConfigDoc(value = "Most framed tables one golem runs at levels 1, 2 and 3.", impact = "Higher values run more tables per golem.")
    int[] tablesByLevel = {1, 1, 3};
    @ConfigDoc(value = "Blocks from the golem's home chest a framed table may stand.", impact = "Higher values accept tables farther from the chest.")
    double tableRadius = 4D;
    @ConfigDoc(value = "Most recipes the planner tries for one craft.", impact = "Higher values find longer part chains on busy servers at more cost.")
    int planBudget = 256;
  }
}
