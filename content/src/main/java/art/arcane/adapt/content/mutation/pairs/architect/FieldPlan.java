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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismReplant;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import art.arcane.adapt.platform.entity.Hand;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Architect leading Herbalism, first ability: a hoe stroke inside a finished chalk box or circle registers the ground
 * as a field, tilling, watering and sowing it. After that a Harvest Moon harvest inside the field reaps and replants
 * every ripe crop in it.
 */
public final class FieldPlan extends PairAbility<FieldPlan.Config> {
  private static final Id KEY = Id.adapt("architect/field_plan");
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id WATER = Id.minecraft("water");
  private static final Id WATER_BUCKET = Id.minecraft("water_bucket");
  private static final Set<String> TILLABLE = Set.of("grass_block", "dirt", "dirt_path", "coarse_dirt");
  private static final Set<String> TRAMPLED = Set.of("dirt");
  private static final Set<String> CLEARABLE = Set.of("short_grass", "tall_grass", "fern");
  private static final int LONGS = 9;
  private static final int HOTBAR = 9;
  private final MutationStore.PlayerSlot<long[]> fields = MutationStore.player(this, "fields", DataCodecs.LONG_ARRAY, 2048);
  private final Map<UUID, TaskHandle> jobs = new ConcurrentHashMap<>();
  private Subscription harvests = Subscription.NONE;

  public FieldPlan(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_hoe"));
    requires(HarvestMoon.ID);
  }

  /** A registered field: the guide's footprint at one ground height. */
  record Field(UUID world, boolean circle, int cx, int cz, double radius, int minX, int minZ, int maxX, int maxZ, int y) {
    boolean holds(int x, int z) {
      if (x < minX || x > maxX || z < minZ || z > maxZ) {
        return false;
      }
      if (!circle) {
        return true;
      }
      double limit = (radius + 0.5D) * (radius + 0.5D);
      return ((x - cx) * (double) (x - cx)) + ((z - cz) * (double) (z - cz)) <= limit;
    }

    void write(long[] out, int at) {
      out[at] = world.getMostSignificantBits();
      out[at + 1] = world.getLeastSignificantBits();
      out[at + 2] = circle ? 1L : 0L;
      out[at + 3] = cx;
      out[at + 4] = cz;
      out[at + 5] = Double.doubleToLongBits(radius);
      out[at + 6] = ((long) minX << 32) | (minZ & 0xFFFFFFFFL);
      out[at + 7] = ((long) maxX << 32) | (maxZ & 0xFFFFFFFFL);
      out[at + 8] = y;
    }

    static Field read(long[] in, int at) {
      return new Field(new UUID(in[at], in[at + 1]), in[at + 2] != 0L, (int) in[at + 3], (int) in[at + 4],
          Double.longBitsToDouble(in[at + 5]), (int) (in[at + 6] >> 32), (int) in[at + 6], (int) (in[at + 7] >> 32),
          (int) in[at + 7], (int) in[at + 8]);
    }

    /** The field's columns, nearest the middle first, cut to {@code most}. */
    List<int[]> plots(int most) {
      List<int[]> cells = new ArrayList<>();
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          if (holds(x, z)) {
            cells.add(new int[]{x, z});
          }
        }
      }
      double midX = (minX + maxX) / 2D;
      double midZ = (minZ + maxZ) / 2D;
      cells.sort(Comparator.comparingDouble((int[] cell) -> ((cell[0] - midX) * (cell[0] - midX)) + ((cell[1] - midZ) * (cell[1] - midZ))));
      return cells.size() > most ? new ArrayList<>(cells.subList(0, Math.max(0, most))) : cells;
    }
  }

  private record Registration(BlockRef clicked, ArchitectChalkLine.Bounds bounds) {
  }

  @Override
  protected void onRuntimeActivated() {
    harvests = HarvestMoon.onHarvest(KEY, (PlayerRef player, BlockRef crop) -> harvested(player, crop));
  }

  @Override
  public void unregister() {
    harvests.cancel();
    for (TaskHandle task : jobs.values()) {
      task.cancel();
    }
    jobs.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().fieldsByLevel, level), 1);
    statLore(v, byLevel(getConfig().plotsByLevel, level), 2);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef clicked = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || clicked == null
        || !player.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef hand = player.inventory().mainHand();
    if (hand == null || hand.isEmpty() || !ItemKinds.isHoe(hand) || harvestMoon(player) == null) {
      return;
    }
    ArchitectChalkLine.Bounds bounds = ArchitectChalkLine.guideBounds(player);
    if (bounds == null || !bounds.worldId().equals(clicked.world().uid()) || !shaped(bounds)
        || !bounds.contains(clicked.x(), bounds.mode() == ChalkWandItem.Mode.CUBE
        ? bounds.min().y() : bounds.center().y(), clicked.z()) || clicked.y() < bounds.min().y() - 1
        || clicked.y() > bounds.max().y()) {
      return;
    }
    if (fire(player, null, clicked.center(), false, new Registration(clicked, bounds))) {
      e.setUseItem(UseResult.DENY);
      e.setUseBlock(UseResult.DENY);
    }
  }

  private static boolean shaped(ArchitectChalkLine.Bounds bounds) {
    return bounds.mode() == ChalkWandItem.Mode.CUBE
        || (bounds.mode() == ChalkWandItem.Mode.CIRCLE
        && bounds.plane() == ChalkWandItem.Plane.XZ);
  }

  private @Nullable HarvestMoon harvestMoon(PlayerRef player) {
    HarvestMoon moon = owned(HarvestMoon.ID, HarvestMoon.class);
    return moon != null && moon.getActiveLevel(player) > 0 ? moon : null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Registration registration = context(Registration.class);
    PlayerRef player = use.player();
    if (registration == null || jobs.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    ArchitectChalkLine.Bounds b = registration.bounds();
    boolean circle = b.mode() == ChalkWandItem.Mode.CIRCLE;
    Field field = new Field(b.worldId(), circle, b.center().x(), b.center().z(), b.radius(), b.min().x(), b.min().z(),
        b.max().x(), b.max().z(), registration.clicked().y());
    List<int[]> plots = field.plots(byLevel(getConfig().plotsByLevel, use.level()));
    if (plots.isEmpty()) {
      return Outcome.MISSED;
    }
    remember(player, field, use.level());
    addStat(player, "architect.field-plan.registered", 1);
    Loc mid = new Loc(registration.clicked().world(), (field.minX() + field.maxX() + 1) / 2D, field.y() + 1D,
        (field.minZ() + field.maxZ() + 1) / 2D);
    sendCue(player, mid, field, 0, plots.size());
    start(player, new SetupJob(player, field, plots));
    return Outcome.QUIET;
  }

  /** Keeps the field, replacing one already on the same ground and dropping the oldest past the level's count. */
  private void remember(PlayerRef player, Field field, int level) {
    List<Field> kept = new ArrayList<>();
    long[] stored = fields.getOr(player, () -> new long[0]);
    for (int at = 0; at + LONGS <= stored.length; at += LONGS) {
      Field old = Field.read(stored, at);
      if (!(old.world().equals(field.world()) && old.y() == field.y() && old.holds(field.cx(), field.cz()))) {
        kept.add(old);
      }
    }
    kept.add(field);
    int most = Math.max(1, byLevel(getConfig().fieldsByLevel, level));
    while (kept.size() > most) {
      kept.remove(0);
    }
    long[] out = new long[kept.size() * LONGS];
    for (int i = 0; i < kept.size(); i++) {
      kept.get(i).write(out, i * LONGS);
    }
    fields.set(player, out);
  }

  /** How many fields the player keeps. */
  int fieldsKept(PlayerRef player) {
    return fields.getOr(player, () -> new long[0]).length / LONGS;
  }

  private @Nullable Field fieldAt(PlayerRef player, BlockRef crop) {
    long[] stored = fields.getOr(player, () -> new long[0]);
    for (int at = 0; at + LONGS <= stored.length; at += LONGS) {
      Field field = Field.read(stored, at);
      if (field.world().equals(crop.world().uid()) && Math.abs(crop.y() - (field.y() + 1)) <= 1 && field.holds(crop.x(), crop.z())) {
        return field;
      }
    }
    return null;
  }

  /** A Harvest Moon harvest inside a field queues the field-wide reap for the next tick, after the sweep has finished. */
  private void harvested(PlayerRef player, BlockRef crop) {
    int level = getActiveLevel(player);
    if (level <= 0 || jobs.containsKey(player.uuid()) || harvestMoon(player) == null) {
      return;
    }
    Field field = fieldAt(player, crop);
    if (field == null) {
      return;
    }
    List<int[]> plots = field.plots(byLevel(getConfig().plotsByLevel, level));
    start(player, new ReapJob(player, field, plots, crop.location()));
  }

  private void start(PlayerRef player, Job job) {
    UUID id = player.uuid();
    TaskHandle task = AdaptApi.scheduler().repeatAt(job.anchor(), () -> {
      if (!job.step()) {
        TaskHandle self = jobs.remove(id);
        if (self != null) {
          self.cancel();
        }
      }
    }, 1L, 1L);
    jobs.put(id, task);
  }

  private void sendCue(PlayerRef player, Loc at, Field field, int mode, int count) {
    int width = field.maxX() - field.minX() + 1;
    int depth = field.maxZ() - field.minZ() + 1;
    cue(at, new FxCue(ArchitectDeclarations.Cues.FIELD_PLAN, FxArgs.builder().integer("mode", mode).number("width", width)
            .number("depth", depth).flag("circle", field.circle()).integer("count", count).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .burst(Particles.HAPPY_VILLAGER, Math.min(16, 2 + (count / 40)), Math.min(8D, Math.max(width, depth) / 2D))
            .sound(mode == 0 ? Sounds.ITEM_CROP_PLANT : Sounds.BLOCK_CROP_BREAK, 0.8F, mode == 0 ? 1.0F : 0.9F));
  }

  private abstract class Job {
    final PlayerRef player;
    final Field field;
    final List<int[]> plots;
    final WorldRef world;
    int next;
    int done;

    Job(PlayerRef player, Field field, List<int[]> plots) {
      this.player = player;
      this.field = field;
      this.plots = plots;
      this.world = player.world().uid().equals(field.world()) ? player.world() : AdaptApi.platform().host().world(field.world());
    }

    Loc anchor() {
      int[] first = plots.get(0);
      return new Loc(world, first[0] + 0.5D, field.y() + 1D, first[1] + 0.5D);
    }

    /** Works the next slice of plots; false once the field is done or the player left. */
    boolean step() {
      if (!player.isOnline() || next >= plots.size()) {
        finish();
        return false;
      }
      int end = Math.min(plots.size(), next + Math.max(1, getConfig().plotsPerTick));
      for (; next < end; next++) {
        int[] cell = plots.get(next);
        if (world.isChunkLoaded(cell[0] >> 4, cell[1] >> 4)) {
          plot(world.blockAt(cell[0], field.y(), cell[1]), cell[0], cell[1]);
        }
      }
      if (next >= plots.size()) {
        finish();
        return false;
      }
      return true;
    }

    abstract void plot(BlockRef soil, int x, int z);

    void finish() {
    }
  }

  /** Tills, waters and sows a newly registered field. */
  private final class SetupJob extends Job {
    private int sowSlot;

    SetupJob(PlayerRef player, Field field, List<int[]> plots) {
      super(player, field, plots);
    }

    @Override
    void plot(BlockRef soil, int x, int z) {
      int spacing = Math.max(2, getConfig().waterSpacing);
      boolean site = ((x - field.minX()) % spacing) == spacing / 2 && ((z - field.minZ()) % spacing) == spacing / 2;
      if (site && !waterNear(soil, x, z) && hasBucket(player) && tillable(soil) && allowed(player, soil)) {
        soil.setType(WATER, true);
        done++;
        return;
      }
      BlockRef above = soil.relative(BlockFace.UP);
      if (TILLABLE.contains(soil.type().path()) && (above.isAir() || CLEARABLE.contains(above.type().path()))
          && allowed(player, soil)) {
        if (!above.isAir()) {
          above.setType(Id.minecraft("air"), true);
        }
        soil.setType(FARMLAND, true);
        done++;
      }
      if (FARMLAND.equals(soil.type()) && above.isAir() && allowed(player, above)) {
        Id crop = takeSeed(player);
        if (crop != null) {
          above.setType(crop, true);
          done++;
        }
      }
    }

    private boolean tillable(BlockRef soil) {
      return TILLABLE.contains(soil.type().path()) || FARMLAND.equals(soil.type());
    }

    @Override
    void finish() {
      addStat(player, "architect.field-plan.plots", done);
    }

    private @Nullable Id takeSeed(PlayerRef player) {
      boolean creative = player.gameMode() == GameMode.CREATIVE;
      for (int step = 0; step < HOTBAR; step++) {
        int slot = (sowSlot + step) % HOTBAR;
        ItemRef stack = player.inventory().item(slot);
        Id crop = stack == null || stack.isEmpty() ? null : seeds().get(stack.type().path());
        if (crop != null) {
          sowSlot = slot;
          if (!creative) {
            stack.setAmount(stack.amount() - 1);
            player.inventory().setItem(slot, stack);
          }
          return crop;
        }
      }
      return null;
    }
  }

  /** Reaps every ripe crop of a field, replants it, re-tills trampled soil and resets missing water. */
  private final class ReapJob extends Job {
    private final HerbalismHarvest harvest;
    private final ItemRef tool;
    private final Loc where;
    private final List<ItemRef> produce = new ArrayList<>();

    ReapJob(PlayerRef player, Field field, List<int[]> plots, Loc where) {
      super(player, field, plots);
      this.harvest = new HerbalismHarvest(FieldPlan.this, HerbalismReplant.MATERIALS, (BlockRef paid) -> false,
          (PlayerRef p, boolean replanted) -> {
          });
      this.tool = player.inventory().mainHand().copy();
      this.where = where;
    }

    @Override
    Loc anchor() {
      return where;
    }

    @Override
    void plot(BlockRef soil, int x, int z) {
      int spacing = Math.max(2, getConfig().waterSpacing);
      BlockRef above = soil.relative(BlockFace.UP);
      boolean site = ((x - field.minX()) % spacing) == spacing / 2 && ((z - field.minZ()) % spacing) == spacing / 2;
      if (site && !WATER.equals(soil.type()) && !waterNear(soil, x, z) && hasBucket(player) && allowed(player, soil)
          && (soil.isAir() || TILLABLE.contains(soil.type().path()))) {
        soil.setType(WATER, true);
        return;
      }
      if (TRAMPLED.contains(soil.type().path()) && above.isAir() && allowed(player, soil)) {
        soil.setType(FARMLAND, true);
        done++;
        return;
      }
      if (HerbalismHarvest.isMature(above) && harvest.harvest(player, above, tool, produce::addAll)) {
        done++;
      }
      if (produce.size() >= HOTBAR * 4) {
        deliver();
      }
    }

    @Override
    void finish() {
      deliver();
      addStat(player, "architect.field-plan.reaped", done);
    }

    private void deliver() {
      for (ItemRef stack : produce) {
        for (ItemRef overflow : player.inventory().addItem(stack)) {
          world.dropItemNaturally(player.location().position(), overflow);
        }
      }
      produce.clear();
    }
  }

  private boolean waterNear(BlockRef center, int x, int z) {
    int reach = getConfig().waterReach;
    for (int dx = -reach; dx <= reach; dx++) {
      for (int dz = -reach; dz <= reach; dz++) {
        for (int dy = 0; dy <= 1; dy++) {
          BlockRef block = center.world().blockAt(x + dx, center.y() + dy, z + dz);
          if (WATER.equals(block.type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private static boolean hasBucket(PlayerRef player) {
    return player.gameMode() == GameMode.CREATIVE || player.inventory().contains(WATER_BUCKET, 1);
  }

  /** Whether the plot may be broken and placed in and passes the protection probes. */
  private boolean allowed(PlayerRef player, BlockRef block) {
    return canBlockBreak(player, block.location()) && canBlockPlace(player, block.location())
        && ProtectionProbes.attemptBlockPlaceProbe(player, block);
  }

  private Map<String, Id> seeds() {
    Map<String, Id> by = new HashMap<>();
    for (String entry : getConfig().seeds) {
      String[] part = entry.split("=");
      if (part.length == 2) {
        by.put(part[0], Id.minecraft(part[1]));
      }
    }
    return by;
  }

  @ConfigDescription("A hoe stroke inside a chalk guide tills, waters and sows a field; Harvest Moon then reaps the whole field.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fields kept at levels 1, 2 and 3; a new one past the count replaces the oldest.", impact = "Higher values keep more fields.")
    int[] fieldsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Most plots in one field at levels 1, 2 and 3.", impact = "Higher values work bigger fields.")
    int[] plotsByLevel = {441, 1024, 2304};
    @ConfigDoc(value = "Blocks between the water sources set in a field.", impact = "Lower values water more of the field and use more water.")
    int waterSpacing = 9;
    @ConfigDoc(value = "Blocks around a spot within which existing water counts as in reach.", impact = "Higher values place fewer water sources.")
    int waterReach = 4;
    @ConfigDoc(value = "Plots worked per tick.", impact = "Higher values finish a field sooner and cost more per tick.")
    int plotsPerTick = 64;
    @ConfigDoc(value = "Seed item and the crop block it sows, as item=block.", impact = "Add entries to sow more crops.")
    String[] seeds = {"wheat_seeds=wheat", "carrot=carrots", "potato=potatoes", "beetroot_seeds=beetroots",
        "torchflower_seeds=torchflower_crop"};
  }
}
