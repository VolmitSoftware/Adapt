package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Discovery leading Herbalism, first ability: where you sweep with Harvest Moon becomes one of your fields. Novelty
 * Discovery XP you earn far from a field banks growth stages for it, and when you come back its crops grow by them.
 */
public final class WhileYouWander extends PairAbility<WhileYouWander.Config> {
  static final Id CUE = Id.adapt("discovery/while_you_wander");
  private static final int LONGS = 6;
  private static final long CENTI = 100L;

  private final MutationStore.PlayerSlot<long[]> fields = MutationStore.player(this, "fields", DataCodecs.LONG_ARRAY,
      512);
  private final List<TaskHandle> growing = new ArrayList<>();
  private Subscription sweeps = Subscription.NONE;
  private Subscription novelty = Subscription.NONE;

  public WhileYouWander(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
    setInterval(2000);
  }

  @Override
  protected void onRuntimeActivated() {
    sweeps = HarvestMoon.onSweep((PlayerRef player, List<HarvestMoon.Pick> picks) -> swept(player, picks));
    novelty = SkillDiscovery.onNoveltyXp(this::earned);
  }

  @Override
  public void unregister() {
    sweeps.cancel();
    novelty.cancel();
    synchronized (growing) {
      for (TaskHandle task : growing) {
        task.cancel();
      }
      growing.clear();
    }
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(xpPerStage(level), 0), 1);
    statLore(v, fieldsKept(level), 2);
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        withPlayerThread(player, () -> checkReturn(player));
      }
    }
  }

  /** A Harvest Moon sweep marks its field, the middle of the crops it picked; a field already there is kept. */
  void swept(PlayerRef player, List<HarvestMoon.Pick> picks) {
    int level = getActiveLevel(player);
    if (level <= 0 || picks.isEmpty()) {
      return;
    }
    long x = 0L;
    long y = 0L;
    long z = 0L;
    for (HarvestMoon.Pick pick : picks) {
      x += pick.crop().x();
      y += pick.crop().y();
      z += pick.crop().z();
    }
    WorldRef world = picks.get(0).crop().world();
    Field anchor = new Field(world.uid(), (int) Math.floorDiv(x, picks.size()), (int) Math.floorDiv(y, picks.size()),
        (int) Math.floorDiv(z, picks.size()), 0, 0L);
    if (!canBlockPlace(player, new Loc(world, anchor.x() + 0.5D, anchor.y(), anchor.z() + 0.5D))) {
      return;
    }
    List<Field> kept = read(player);
    double radius = getConfig().fieldRadius;
    for (Field field : kept) {
      if (field.world().equals(anchor.world()) && field.distanceSquared(anchor.x(), anchor.y(), anchor.z()) <= radius * radius) {
        return;
      }
    }
    kept.add(anchor);
    while (kept.size() > fieldsKept(level)) {
      kept.remove(0);
    }
    write(player, kept);
    addStat(player, "discovery.herbalism.while-you-wander.fields", 1);
  }

  /** Novelty XP earned away from a field banks growth for it, up to the stage cap. */
  void earned(PlayerRef player, Double amount) {
    int level = getActiveLevel(player);
    if (level <= 0 || amount == null || amount <= 0D) {
      return;
    }
    List<Field> kept = read(player);
    if (kept.isEmpty()) {
      return;
    }
    Loc at = player.location();
    double away = getConfig().awayDistance;
    long perStage = Math.max(1L, Math.round(xpPerStage(level) * CENTI));
    int cap = getConfig().maxStages;
    List<Field> next = new ArrayList<>(kept.size());
    boolean changed = false;
    for (Field field : kept) {
      boolean far = !field.world().equals(at.world().uid())
          || field.distanceSquared(at.x(), at.y(), at.z()) > away * away;
      if (!far || field.stages() >= cap) {
        next.add(field);
        continue;
      }
      long progress = field.progress() + Math.round(amount * CENTI);
      int stages = field.stages();
      while (progress >= perStage && stages < cap) {
        progress -= perStage;
        stages++;
      }
      next.add(field.with(stages, stages >= cap ? 0L : progress));
      changed = true;
    }
    if (changed) {
      write(player, next);
    }
  }

  /** On coming back near a field with banked stages and its chunk loaded, the bank is spent on its crops. */
  void checkReturn(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    Loc at = player.location();
    double near = getConfig().returnDistance;
    for (Field field : read(player)) {
      if (field.stages() <= 0 || !field.world().equals(at.world().uid())
          || field.distanceSquared(at.x(), at.y(), at.z()) > near * near
          || !at.world().isChunkLoaded(field.x() >> 4, field.z() >> 4)) {
        continue;
      }
      Loc center = new Loc(at.world(), field.x() + 0.5D, field.y(), field.z() + 0.5D);
      fire(player, null, center, false, field);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Field field = context(Field.class);
    PlayerRef player = use.player();
    if (field == null || field.stages() <= 0) {
      return Outcome.MISSED;
    }
    List<Field> kept = read(player);
    List<Field> next = new ArrayList<>(kept.size());
    boolean found = false;
    for (Field each : kept) {
      boolean same = each.samePlace(field);
      found |= same;
      next.add(same ? each.with(0, each.progress()) : each);
    }
    if (!found || !write(player, next)) {
      return Outcome.MISSED;
    }
    Loc center = use.center();
    grow(player, center, field.stages());
    double radius = getConfig().fieldRadius;
    int waveTicks = (int) Math.ceil((2D * radius + 1D) / Math.max(1, getConfig().slicesPerTick));
    cue(center, new FxCue(CUE, FxArgs.builder().number("radius", radius).integer("stages", field.stages())
            .integer("ticks", waveTicks).build()), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.ring(Particles.HAPPY_VILLAGER, radius * 0.5D, 16, 0.3D)
            .ring(Particles.HAPPY_VILLAGER, radius, 24, 0.3D)
            .sound(Sounds.BLOCK_CROP_BREAK, 0.9F, 0.55F));
    addStat(player, "discovery.herbalism.while-you-wander.stages", field.stages());
    return Outcome.QUIET;
  }

  /**
   * Advances every crop of the field by {@code stages}, scanning one row of columns per slice and advancing at most
   * {@link Config#cropsPerTick} crops a tick until the field is done.
   */
  private void grow(PlayerRef player, Loc center, int stages) {
    Config c = getConfig();
    int radius = (int) Math.ceil(c.fieldRadius);
    Deque<BlockRef> queue = new ArrayDeque<>();
    int[] row = {-radius};
    TaskHandle[] self = new TaskHandle[1];
    Runnable step = () -> {
      for (int slice = 0; slice < Math.max(1, c.slicesPerTick) && row[0] <= radius; slice++) {
        scanRow(center, row[0]++, queue);
      }
      for (int done = 0; done < Math.max(1, c.cropsPerTick) && !queue.isEmpty(); done++) {
        HerbalismGrowables.advance(this, player, queue.poll(), stages);
      }
      if (row[0] > radius && queue.isEmpty() && self[0] != null) {
        self[0].cancel();
        synchronized (growing) {
          growing.remove(self[0]);
        }
      }
    };
    TaskHandle task = AdaptApi.scheduler().repeatAt(center, step, 0L, 1L);
    self[0] = task;
    synchronized (growing) {
      growing.add(task);
    }
  }

  /** Queues the growing crops of one row of the field, x offset {@code dx}, inside its radius and height. */
  private void scanRow(Loc center, int dx, Deque<BlockRef> queue) {
    Config c = getConfig();
    WorldRef world = center.world();
    double radius = c.fieldRadius;
    int reach = (int) Math.ceil(radius);
    for (int dz = -reach; dz <= reach; dz++) {
      if ((dx * dx) + (dz * dz) > radius * radius) {
        continue;
      }
      int x = center.blockX() + dx;
      int z = center.blockZ() + dz;
      if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
        continue;
      }
      for (int dy = -c.fieldHeight; dy <= c.fieldHeight; dy++) {
        int y = center.blockY() + dy;
        if (y < world.minHeight() || y >= world.maxHeight()) {
          continue;
        }
        BlockRef block = world.blockAt(x, y, z);
        if (HerbalismGrowables.isCrop(block.type()) && block.state().age() >= 0) {
          queue.add(block);
        }
      }
    }
  }

  /** The player's fields, oldest first. */
  List<Field> read(PlayerRef player) {
    long[] packed = fields.getOr(player, () -> new long[0]);
    List<Field> read = new ArrayList<>(packed.length / LONGS);
    for (int at = 0; at + LONGS <= packed.length; at += LONGS) {
      long bank = packed[at + 5];
      read.add(new Field(new UUID(packed[at], packed[at + 1]), (int) packed[at + 2], (int) packed[at + 3],
          (int) packed[at + 4], (int) (bank >>> 32), bank & 0xFFFFFFFFL));
    }
    return read;
  }

  private boolean write(PlayerRef player, List<Field> kept) {
    long[] packed = new long[kept.size() * LONGS];
    int at = 0;
    for (Field field : kept) {
      packed[at++] = field.world().getMostSignificantBits();
      packed[at++] = field.world().getLeastSignificantBits();
      packed[at++] = field.x();
      packed[at++] = field.y();
      packed[at++] = field.z();
      packed[at++] = ((long) field.stages() << 32) | (field.progress() & 0xFFFFFFFFL);
    }
    return fields.set(player, packed.length == 0 ? null : packed);
  }

  double xpPerStage(int level) {
    return Math.max(1D, byLevel(getConfig().xpPerStageByLevel, level));
  }

  int fieldsKept(int level) {
    return Math.max(1, byLevel(getConfig().fieldsByLevel, level));
  }

  /** One field: its world and middle, the growth stages banked for it and the novelty XP toward the next, in hundredths. */
  record Field(UUID world, int x, int y, int z, int stages, long progress) {
    Field with(int stages, long progress) {
      return new Field(world, x, y, z, stages, progress);
    }

    boolean samePlace(@Nullable Field other) {
      return other != null && world.equals(other.world) && x == other.x && y == other.y && z == other.z;
    }

    double distanceSquared(double px, double py, double pz) {
      double dx = px - (x + 0.5D);
      double dy = py - y;
      double dz = pz - (z + 0.5D);
      return (dx * dx) + (dy * dy) + (dz * dz);
    }
  }

  @ConfigDescription("Novelty Discovery XP earned far from your Harvest Moon fields banks growth stages that ripen their crops when you return.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Novelty Discovery XP per banked growth stage at levels 1, 2 and 3.", impact = "Lower values bank growth faster.")
    double[] xpPerStageByLevel = {100D, 75D, 50D};
    @ConfigDoc(value = "Fields kept at levels 1, 2 and 3; a new field past the cap replaces the oldest.", impact = "Higher values tend more farms at once.")
    int[] fieldsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Radius of a field around the middle of the sweep that marked it, in blocks.", impact = "Higher values grow more crops on return.")
    double fieldRadius = 24D;
    @ConfigDoc(value = "Blocks above and below the field middle whose crops grow.", impact = "Higher values follow uneven fields further.")
    int fieldHeight = 4;
    @ConfigDoc(value = "Distance from a field beyond which novelty XP banks growth for it, in blocks.", impact = "Lower values bank growth on shorter trips.")
    double awayDistance = 128D;
    @ConfigDoc(value = "Most growth stages one field can bank.", impact = "Higher values let long trips grow more than one crop cycle.")
    int maxStages = 7;
    @ConfigDoc(value = "Distance from a field within which its bank is spent, in blocks.", impact = "Higher values grow the field from further off.")
    double returnDistance = 48D;
    @ConfigDoc(value = "Most crops advanced in one tick while a field grows.", impact = "Lower values spread the growth over more ticks.")
    int cropsPerTick = 64;
    @ConfigDoc(value = "Rows of the field scanned in one tick while it grows.", impact = "Higher values finish the wave sooner but read more blocks a tick.")
    int slicesPerTick = 2;
  }
}
