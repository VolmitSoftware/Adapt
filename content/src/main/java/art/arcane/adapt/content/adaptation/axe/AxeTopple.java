package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * A felled tree coming down for every viewer: the blocks above the cut tip away from the feller as one rigid piece of
 * block displays hinged on the cut's far edge, settle on the ground or on whatever stops them, then come apart in a
 * wave from the stump to the crown. Each block bursts into its own crack particles where it lies, and its drops land
 * there. The real blocks break through the caller's normal path between {@link #capture} and {@link #release}.
 */
public final class AxeTopple {
  /** Ticks a tree that falls the full quarter turn takes to land. */
  public static final int FALL_TICKS = 20;
  /** Ticks the landed tree takes to come apart, stump first. */
  public static final int APART_TICKS = 8;
  static final int MAX_PARTS = 256;
  private static final int MIN_FALL_TICKS = 6;
  private static final int STEP_TICKS = 2;
  private static final int MAX_BURSTS = 64;
  private static final int MAX_DROP = 4;
  private static final int MAX_THICKNESS = 4;
  private static final double QUARTER = Math.PI / 2D;
  private static final double SETTLE_STEP = Math.toRadians(3D);
  private static final double DROP_REACH = 0.75D;
  private static final Vec3 ONE = new Vec3(1D, 1D, 1D);
  private static final Vec3 HALF = new Vec3(0.5D, 0.5D, 0.5D);
  private static final Set<AxeTopple> LIVE = ConcurrentHashMap.newKeySet();

  private final ContentComponent owner;
  private final @Nullable PlayerRef cause;
  private final WorldRef world;
  private final Vec3 hinge;
  private final Vec3 away;
  private final List<BlockRef> foot;
  private final Vec3 axis;
  private final List<Part> parts;
  private final Box area;
  private final Set<UUID> lying;
  private double landAngle;
  private double drop;
  private int landTicks;
  private volatile boolean finished;

  private AxeTopple(ContentComponent owner, @Nullable PlayerRef cause, WorldRef world, Vec3 hinge, Vec3 away,
                    List<BlockRef> foot, List<Part> parts) {
    this.owner = owner;
    this.cause = cause;
    this.world = world;
    this.hinge = hinge;
    this.away = away;
    this.foot = foot;
    this.axis = Vec3.UP.cross(away);
    this.parts = parts;
    this.area = area(parts, hinge);
    this.lying = items(world, area);
  }

  /**
   * Takes the states of {@code blocks} and stands a display on each, before the caller breaks them. {@code pivot} is
   * the centre of the bottom face of the lowest block that falls; the piece hinges on the edge of its foot away from
   * {@code player}. The nearest {@value #MAX_PARTS} blocks to the pivot fall. Null when nothing can fall.
   */
  public static @Nullable AxeTopple capture(ContentComponent owner, PlayerRef player, Loc pivot, Collection<BlockRef> blocks) {
    WorldRef world = pivot.world();
    if (owner == null || world == null || blocks.isEmpty()) {
      return null;
    }
    Vec3 away = AxeFidelity.tipDirection(player.location().position(), pivot.position());
    List<BlockRef> foot = foot(pivot, away, blocks);
    double thickness = foot.getLast().center().position().subtract(pivot.position()).dot(away);
    Vec3 hinge = pivot.position().add(away.multiply(0.5D + Math.max(0D, thickness)));
    List<BlockRef> nearest = new ArrayList<>(blocks);
    nearest.sort(Comparator.comparingDouble((BlockRef block) -> block.center().position().distanceSquared(hinge)));
    List<Part> parts = new ArrayList<>(Math.min(MAX_PARTS, nearest.size()));
    for (BlockRef block : nearest.subList(0, Math.min(MAX_PARTS, nearest.size()))) {
      if (!block.isAir()) {
        parts.add(new Part(block, block.type(), block.state(), new Vec3(block.x(), block.y(), block.z()).subtract(hinge)));
      }
    }
    if (parts.isEmpty()) {
      return null;
    }
    AxeTopple topple = new AxeTopple(owner, player, world, hinge, away, List.copyOf(foot), List.copyOf(parts));
    Loc at = Loc.of(world, hinge);
    Brightness light = light(world.blockAt(player.eyeLocation()));
    for (Part part : topple.parts) {
      part.display = topple.spawn(at, part, light);
    }
    LIVE.add(topple);
    return topple;
  }

  /**
   * The foot the piece tips over: the block at the pivot and the falling ones of the trunk's kind right behind it in the
   * direction of the fall. A trunk two blocks thick would otherwise turn into the ground and stop half way.
   */
  private static List<BlockRef> foot(Loc pivot, Vec3 away, Collection<BlockRef> blocks) {
    BlockRef front = pivot.world().blockAt(pivot);
    List<BlockRef> foot = new ArrayList<>(List.of(front));
    BlockRef trunk = blocks.stream().filter((BlockRef block) -> block.x() == front.x() && block.z() == front.z())
        .min(Comparator.comparingInt(BlockRef::y)).orElse(null);
    if (trunk == null) {
      return foot;
    }
    Set<BlockRef> falling = new HashSet<>(blocks);
    for (int step = 1; step <= MAX_THICKNESS; step++) {
      BlockRef next = pivot.world().blockAt(pivot.add(away.multiply(step)));
      if (foot.contains(next)) {
        continue;
      }
      if (!falling.contains(next) || !next.type().equals(trunk.type())) {
        break;
      }
      foot.add(next);
    }
    return foot;
  }

  /**
   * After the caller broke the blocks: takes up the drops that appeared since {@link #capture}, each held by the
   * broken block nearest it, drops the parts whose block did not break, and starts the fall.
   */
  public void release() {
    for (Part part : parts) {
      if (part.block.type().equals(part.type)) {
        part.kept = true;
        removeDisplay(part);
      }
    }
    takeDrops();
    if (parts.stream().allMatch((Part part) -> part.kept)) {
      LIVE.remove(this);
      finished = true;
      return;
    }
    drop = dropHeight();
    List<Vec3> centres = new ArrayList<>();
    for (Part part : parts) {
      if (!part.kept) {
        centres.add(part.offset.add(HALF));
      }
    }
    landAngle = settle(centres, axis, drop, (Vec3 offset) -> {
      Vec3 point = hinge.add(offset);
      return !underPivot(point) && solid(point);
    });
    landTicks = Math.max(MIN_FALL_TICKS, (int) Math.round(FALL_TICKS * Math.sqrt(landAngle / QUARTER)));
    Loc at = Loc.of(world, hinge);
    Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, cause).sound(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.6F);
    Fx.cue(owner, at, new FxCue(AxesDeclarations.CUE_TIMBERFALL, FxArgs.builder()
            .integer("blocks", centres.size()).vector("away", away).integer("land", landTicks).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, cause, (FxEmitter fallback) -> {
        });
    for (int tick = STEP_TICKS; tick < landTicks + STEP_TICKS; tick += STEP_TICKS) {
      int now = Math.min(tick, landTicks);
      later(now, () -> pose(now));
    }
    later(landTicks, this::land);
    for (int step = 0; step < APART_TICKS; step++) {
      int bucket = step;
      later(landTicks + 1 + step, () -> apart(bucket));
    }
  }

  /** Lands every topple still falling at once, with its drops; for when Adapt or the axe content stops. */
  public static void landAll() {
    for (AxeTopple topple : List.copyOf(LIVE)) {
      topple.finish();
    }
  }

  /** Toppling pieces still in the air or coming apart, for tests and diagnostics. */
  public static int live() {
    return LIVE.size();
  }

  /**
   * The turn at which a piece whose block centres sit at {@code centres} from the hinge comes to rest, turning about
   * {@code axis} and sinking {@code drop} by the time it lies flat: the last step before any centre would enter a
   * block {@code solid} accepts, at most a quarter turn.
   */
  static double settle(List<Vec3> centres, Vec3 axis, double drop, Predicate<Vec3> solid) {
    double rested = 0D;
    for (double angle = SETTLE_STEP; angle <= QUARTER + 1.0E-9D; angle += SETTLE_STEP) {
      Quat turn = turn(axis, angle);
      Vec3 sink = new Vec3(0D, -drop * (angle / QUARTER), 0D);
      for (Vec3 centre : centres) {
        if (solid.test(DisplayRig.rotate(turn, centre).add(sink))) {
          return rested;
        }
      }
      rested = angle;
    }
    return QUARTER;
  }

  private static Quat turn(Vec3 axis, double angle) {
    return Quat.axisAngle((float) axis.x(), (float) axis.y(), (float) axis.z(), (float) angle);
  }

  /** The light at {@code at}: the displays stand inside the uncut trunk at first, where they would be black. */
  static Brightness light(BlockRef at) {
    int sky = at.skyLight();
    int brightest = at.lightLevel();
    return new Brightness(brightest > sky ? brightest : 0, sky);
  }

  private @Nullable BlockDisplayRef spawn(Loc at, Part part, Brightness light) {
    try {
      return world.spawnBlockDisplay(at, part.state, (BlockDisplayRef display) -> {
        display.setPersistent(false);
        display.setGravity(false);
        display.setInvulnerable(true);
        display.setSilent(true);
        display.setShadowRadius(0F);
        display.setBrightness(light);
        display.setInterpolationDuration(0);
        display.setTransform(new Transform(part.offset, Quat.IDENTITY, ONE, Quat.IDENTITY));
        Integrations.excludeFromStacking(display);
      });
    } catch (Throwable error) {
      AdaptApi.log().error("A felled tree failed to spawn a block display", error);
      return null;
    }
  }

  private void takeDrops() {
    for (EntityRef entity : world.entitiesIn(area, (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      if (lying.contains(entity.uuid()) || !entity.isValid()) {
        continue;
      }
      ItemEntityRef item = (ItemEntityRef) entity;
      ItemRef stack = item.item();
      Part holder = nearestBroken(entity.location().position());
      if (stack == null || stack.isEmpty() || holder == null) {
        continue;
      }
      holder.drops.add(stack.copy());
      item.remove();
    }
  }

  private @Nullable Part nearestBroken(Vec3 at) {
    Part nearest = null;
    double best = Double.MAX_VALUE;
    for (Part part : parts) {
      double distance = part.kept ? Double.MAX_VALUE : part.block.center().position().distanceSquared(at);
      if (distance < best) {
        best = distance;
        nearest = part;
      }
    }
    return nearest;
  }

  private static Box area(List<Part> parts, Vec3 hinge) {
    double minX = Double.MAX_VALUE;
    double minY = Double.MAX_VALUE;
    double minZ = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    double maxZ = -Double.MAX_VALUE;
    for (Part part : parts) {
      Vec3 corner = hinge.add(part.offset);
      minX = Math.min(minX, corner.x());
      minY = Math.min(minY, corner.y());
      minZ = Math.min(minZ, corner.z());
      maxX = Math.max(maxX, corner.x() + 1D);
      maxY = Math.max(maxY, corner.y() + 1D);
      maxZ = Math.max(maxZ, corner.z() + 1D);
    }
    return new Box(minX - DROP_REACH, minY - DROP_REACH, minZ - DROP_REACH, maxX + DROP_REACH, maxY + DROP_REACH,
        maxZ + DROP_REACH);
  }

  private static Set<UUID> items(WorldRef world, Box area) {
    Set<UUID> found = new HashSet<>();
    for (EntityRef entity : world.entitiesIn(area, (EntityRef candidate) -> candidate instanceof ItemEntityRef)) {
      found.add(entity.uuid());
    }
    return found;
  }

  /** How far the piece sinks as it lies down: from the hinge to the ground a few blocks out, at most {@value #MAX_DROP}. */
  private double dropHeight() {
    int x = (int) Math.floor(hinge.x() + away.x() * 2D);
    int z = (int) Math.floor(hinge.z() + away.z() * 2D);
    int top = (int) Math.floor(hinge.y());
    for (int down = 1; down <= MAX_DROP; down++) {
      if (world.blockAt(x, top - down, z).isSolid()) {
        return down - 1;
      }
    }
    return MAX_DROP;
  }

  /**
   * Whether {@code point} lies in a column under the foot the piece tips off: the stump or the trunk left standing,
   * which the piece slides off rather than rests on.
   */
  private boolean underPivot(Vec3 point) {
    return point.y() < hinge.y() && foot.stream().anyMatch((BlockRef block) ->
        Math.floor(point.x()) == block.x() && Math.floor(point.z()) == block.z());
  }

  private boolean solid(Vec3 point) {
    BlockRef block = world.blockAt((int) Math.floor(point.x()), (int) Math.floor(point.y()), (int) Math.floor(point.z()));
    return block.isSolid() && !block.isPassable();
  }

  private double angleAt(int tick) {
    double share = Math.min(1D, tick / (double) landTicks);
    return landAngle * share * share;
  }

  private Transform pose(Part part, double angle) {
    Quat turn = turn(axis, angle);
    Vec3 sink = new Vec3(0D, -drop * (angle / QUARTER), 0D);
    return new Transform(DisplayRig.rotate(turn, part.offset).add(sink), turn, ONE, Quat.IDENTITY);
  }

  private Vec3 landed(Part part) {
    Quat turn = turn(axis, landAngle);
    return hinge.add(DisplayRig.rotate(turn, part.offset.add(HALF))).add(0D, -drop * (landAngle / QUARTER), 0D);
  }

  private void pose(int tick) {
    if (finished) {
      return;
    }
    double angle = angleAt(tick);
    for (Part part : parts) {
      BlockDisplayRef display = part.display;
      if (display != null && display.isValid()) {
        display.setInterpolationDelay(0);
        display.setInterpolationDuration(STEP_TICKS);
        display.setTransform(pose(part, angle));
      }
    }
  }

  private void land() {
    if (finished) {
      return;
    }
    Vec3 middle = hinge;
    int count = 0;
    for (Part part : parts) {
      if (!part.kept) {
        middle = count == 0 ? landed(part) : middle.add(landed(part));
        count++;
      }
    }
    Loc at = Loc.of(world, count == 0 ? hinge : middle.multiply(1D / count));
    Fx.now(owner, at, FxPriority.TRANSITION, FxKind.AESTHETIC, cause)
        .chord(Sounds.BLOCK_WOOD_BREAK, 1F, 0.5F, Id.minecraft("block.wood.fall"), 1F, 0.6F);
  }

  /** Breaks apart the parts of wave {@code bucket}: the stump end first, the crown last. */
  private void apart(int bucket) {
    if (finished) {
      return;
    }
    int size = parts.size();
    int from = size * bucket / APART_TICKS;
    int to = bucket == APART_TICKS - 1 ? size : size * (bucket + 1) / APART_TICKS;
    int stride = Math.max(1, (int) Math.ceil(size / (double) MAX_BURSTS));
    boolean wood = false;
    Vec3 loudest = null;
    for (int index = from; index < to; index++) {
      Part part = parts.get(index);
      if (part.kept) {
        continue;
      }
      Vec3 at = landed(part);
      removeDisplay(part);
      spill(part, at);
      if (index % stride == 0) {
        boolean log = ItemKinds.isLog(part.type);
        Fx.now(owner, Loc.of(world, at), FxPriority.TRAIL, FxKind.AESTHETIC, cause)
            .particle(Particles.blockCrack(part.state), log ? 4 : 2, 0D, 0D, 0D, 0.3D, 0.05D);
        if (loudest == null || (log && !wood)) {
          loudest = at;
          wood |= log;
        }
      }
    }
    if (loudest != null) {
      Fx.now(owner, Loc.of(world, loudest), FxPriority.TRAIL, FxKind.AESTHETIC, cause)
          .sound(wood ? Sounds.BLOCK_WOOD_BREAK : Sounds.BLOCK_GRASS_BREAK, 0.7F, 0.8F + bucket * 0.04F);
    }
    if (bucket == APART_TICKS - 1) {
      finished = true;
      LIVE.remove(this);
    }
  }

  private void spill(Part part, Vec3 at) {
    List<ItemRef> drops = part.drops;
    part.drops = new ArrayList<>();
    for (ItemRef stack : drops) {
      Loc where = Loc.of(world, at);
      Vec3 spot = AdaptApi.scheduler().owns(where) ? at : part.block.center().position();
      world.dropItemNaturally(spot, stack);
    }
  }

  private void removeDisplay(Part part) {
    BlockDisplayRef display = part.display;
    part.display = null;
    if (display != null && display.isValid()) {
      display.remove();
    }
  }

  private void finish() {
    if (finished) {
      return;
    }
    finished = true;
    LIVE.remove(this);
    for (Part part : parts) {
      removeDisplay(part);
      if (!part.kept) {
        try {
          spill(part, landed(part));
        } catch (Throwable error) {
          AdaptApi.log().error("A felled tree failed to drop its items", error);
        }
      }
    }
  }

  private void later(int ticks, Runnable task) {
    if (!AdaptApi.scheduler().runAt(Loc.of(world, hinge), task, Math.max(1, ticks))) {
      finish();
    }
  }

  private static final class Part {
    private final BlockRef block;
    private final Id type;
    private final BlockStateRef state;
    private final Vec3 offset;
    private @Nullable BlockDisplayRef display;
    private List<ItemRef> drops = new ArrayList<>();
    private boolean kept;

    private Part(BlockRef block, Id type, BlockStateRef state, Vec3 offset) {
      this.block = block;
      this.type = type;
      this.state = state;
      this.offset = offset;
    }
  }
}
