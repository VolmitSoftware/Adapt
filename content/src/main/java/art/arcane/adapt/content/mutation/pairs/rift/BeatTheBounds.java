package art.arcane.adapt.content.mutation.pairs.rift;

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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Architect, third ability: sneak and swap hands with a chalk wand holding a finished circle, sphere or
 * box guide and its footprint becomes a ward. Hostile mobs that walk, fall or spawn inside are taken through a rift
 * and set down outside the line, facing away and slowed, a few each second.
 */
public final class BeatTheBounds extends PairAbility<BeatTheBounds.Config> {
  static final Id CUE = Id.adapt("rift/beat_the_bounds");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id RAVAGER = Id.minecraft("ravager");
  private static final Id CREEPER = Id.minecraft("creeper");
  private static final int SNAP_UP = 2;
  private static final int SNAP_DOWN = 6;
  private static final int SPOTS = 8;

  private final MutationStore.PlayerSlot<Long> recastAt = MutationStore.player(this, "recast_at", DataCodecs.LONG, 8);
  private final Map<UUID, Ward> wards = new ConcurrentHashMap<>();

  public BeatTheBounds(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(ArchitectChalkLine.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    ArchitectChalkLine.yieldSwap(getId(), (PlayerRef player) -> player.isSneaking() && getActiveLevel(player) > 0);
  }

  @Override
  public void unregister() {
    ArchitectChalkLine.yieldSwap(getId(), (PlayerRef player) -> false);
    for (Ward ward : List.copyOf(wards.values())) {
      ward.close();
    }
    wards.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 2);
    statLore(v, byLevel(getConfig().movesPerSecondByLevel, level), 3);
  }

  /** Sneak and swap with a chalk wand raises the bounds, or lowers the ones standing. */
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking() || getActiveLevel(player) <= 0
        || ChalkWandItem.read(player.inventory().mainHand()) == null) {
      return;
    }
    e.setCancelled(true);
    Ward standing = wards.get(player.uuid());
    if (standing != null) {
      end(player, standing);
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Ward ward = wards.get(e.player().uuid());
    if (ward != null) {
      end(e.player(), ward);
    }
  }

  /** A hostile mob that spawns inside is moved out a tick later. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(CreatureSpawnEvent e) {
    if (e.isCancelled() || wards.isEmpty() || !hostile(e.entity())) {
      return;
    }
    LivingRef mob = e.entity();
    Ward ward = wardAt(e.location());
    if (ward != null) {
      AdaptApi.scheduler().runEntity(mob, () -> {
        if (ward.live() && ward.inside(mob.location()) && ward.spend(1, now())) {
          move(ward, mob);
        }
      }, 1L);
    }
  }

  /** A creeper about to blow inside is moved out instead, while the move rate allows. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ExplosionPrimeEvent e) {
    if (wards.isEmpty() || !(e.entity() instanceof LivingRef mob) || !CREEPER.equals(mob.type()) || !hostile(mob)) {
      return;
    }
    Ward ward = wardAt(mob.location());
    if (ward != null && ward.spend(1, now()) && move(ward, mob)) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    long now = now();
    Long recast = recastAt.get(player);
    if (recast != null && now < recast) {
      return Outcome.MISSED;
    }
    ArchitectChalkLine.Bounds guide = ArchitectChalkLine.guideBounds(player);
    if (guide == null || !guide.worldId().equals(player.world().uid())
        || (guide.mode() == ChalkWandItem.Mode.CIRCLE && guide.plane() != ChalkWandItem.Plane.XZ)) {
      return Outcome.MISSED;
    }
    ArchitectChalkLine.Bounds bounds = clamp(guide, byLevel(c.radiusByLevel, use.level()));
    Loc center = center(player.world(), bounds);
    if (!canBlockPlace(player, center)) {
      return Outcome.MISSED;
    }
    long duration = byLevel(c.durationMillisByLevel, use.level());
    Ward ward = new Ward(player, bounds, center, now + duration, byLevel(c.movesPerSecondByLevel, use.level()));
    wards.put(player.uuid(), ward);
    int period = Math.max(1, c.scanTicks);
    ward.task = AdaptApi.scheduler().repeatAt(center, () -> scan(player, ward), period, period);
    HudStatus.duration(player.uuid(), this, now, duration);
    line(player, ward);
    addStat(player, "rift.beat-the-bounds.raised", 1);
    return Outcome.QUIET;
  }

  /** The guide cut down to the level's radius: a smaller circle, or a box no wider than twice the radius. */
  static ArchitectChalkLine.Bounds clamp(ArchitectChalkLine.Bounds guide, int radius) {
    if (guide.mode() == ChalkWandItem.Mode.CUBE) {
      int midX = Math.floorDiv(guide.min().x() + guide.max().x(), 2);
      int midZ = Math.floorDiv(guide.min().z() + guide.max().z(), 2);
      return new ArchitectChalkLine.Bounds(guide.mode(), guide.worldId(), guide.center(), guide.radius(), guide.plane(),
          new BlockPos(Math.max(guide.min().x(), midX - radius), guide.min().y(), Math.max(guide.min().z(), midZ - radius)),
          new BlockPos(Math.min(guide.max().x(), midX + radius), guide.max().y(), Math.min(guide.max().z(), midZ + radius)));
    }
    if (guide.radius() <= radius) {
      return guide;
    }
    ChalkWandItem.Point c = guide.center();
    return new ArchitectChalkLine.Bounds(guide.mode(), guide.worldId(), c, radius, guide.plane(),
        new BlockPos(c.x() - radius, guide.min().y(), c.z() - radius),
        new BlockPos(c.x() + radius, guide.max().y(), c.z() + radius));
  }

  private static Loc center(WorldRef world, ArchitectChalkLine.Bounds bounds) {
    if (bounds.mode() == ChalkWandItem.Mode.CUBE) {
      return new Loc(world, (bounds.min().x() + bounds.max().x() + 1) / 2D, bounds.min().y(),
          (bounds.min().z() + bounds.max().z() + 1) / 2D);
    }
    return new Loc(world, bounds.center().x() + 0.5D, bounds.center().y(), bounds.center().z() + 0.5D);
  }

  private void scan(PlayerRef player, Ward ward) {
    long now = now();
    Loc at = player.location();
    if (!ward.live() || !player.isOnline() || now >= ward.until || !at.sameWorld(ward.center)
        || at.distance(ward.center) > getConfig().ownerRange) {
      end(player, ward);
      return;
    }
    ward.ticks += Math.max(1, getConfig().scanTicks);
    if (ward.ticks >= getConfig().lineTicks) {
      ward.ticks = 0;
      line(player, ward);
    }
    List<LivingRef> inside = new ArrayList<>();
    for (EntityRef entity : ward.center.world().entitiesIn(ward.area(getConfig()), (EntityRef found) ->
        found instanceof LivingRef living && hostile(living))) {
      if (ward.inside(entity.location()) && TargetRules.movable(player, (LivingRef) entity)) {
        inside.add((LivingRef) entity);
      }
    }
    inside.sort(Comparator.comparing((LivingRef mob) -> !CREEPER.equals(mob.type()))
        .thenComparingDouble((LivingRef mob) -> mob.location().distanceSquared(ward.center)));
    for (LivingRef mob : inside) {
      if (!ward.spend(1, now)) {
        return;
      }
      AdaptApi.scheduler().runEntity(mob, () -> move(ward, mob));
    }
  }

  /** Hostile, alive, unowned and not a boss, a warden or a ravager. */
  private static boolean hostile(LivingRef living) {
    return !(living instanceof PlayerRef) && living.has(EntityTrait.ENEMY) && !living.isDead()
        && living.tameOwner() == null && !TargetRules.isBoss(living) && !RAVAGER.equals(living.type());
  }

  private @Nullable Ward wardAt(Loc at) {
    for (Ward ward : wards.values()) {
      if (ward.live() && ward.inside(at)) {
        return ward;
      }
    }
    return null;
  }

  /**
   * Takes {@code mob} through a rift to safe ground outside the line, facing away and slowed; with no spot the owner
   * may send it to, it is pushed back across the line instead.
   */
  private boolean move(Ward ward, LivingRef mob) {
    PlayerRef owner = ward.owner;
    if (!ward.live() || !owner.isOnline() || !hostile(mob) || !TargetRules.movable(owner, mob)) {
      return false;
    }
    Loc from = mob.location();
    Vec3 out = new Vec3(from.x() - ward.center.x(), 0D, from.z() - ward.center.z());
    out = out.lengthSquared() < 1.0E-4D ? new Vec3(1D, 0D, 0D) : out.normalize();
    float yaw = (float) Math.toDegrees(Math.atan2(-out.x(), out.z()));
    Loc edge = from;
    for (int step = 0; step < 512 && ward.inside(edge); step++) {
      edge = edge.add(out.multiply(0.5D));
    }
    Loc beyond = edge.add(out.multiply(getConfig().outsideBlocks));
    for (Loc spot : spots(ward, beyond)) {
      if (SafeTeleport.moveEntity(this, owner, mob, spot.withRotation(yaw, 0F))) {
        settled(owner, mob, from);
        return true;
      }
    }
    mob.setVelocity(out.multiply(getConfig().pushSpeed).add(new Vec3(0D, getConfig().pushLift, 0D)));
    settled(owner, mob, from);
    return true;
  }

  private void settled(PlayerRef owner, LivingRef mob, Loc from) {
    mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    FxArgs args = FxArgs.builder().integer("kind", 1).number("radius", 0D).number("width", 0D)
        .integer("ticks", 1).build();
    cue(from, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter
        .particle(Particles.PORTAL, 16, 0D, 1D, 0D, 0.4D, 0.3D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.3F, 1.2F));
    addStat(owner, "rift.beat-the-bounds.moved", 1);
  }

  /** The ground spot at {@code beyond}, then the standing spots round it, every one outside the ward. */
  private List<Loc> spots(Ward ward, Loc beyond) {
    List<Loc> spots = new ArrayList<>();
    Loc ground = ground(beyond);
    if (ground != null && !ward.inside(ground)) {
      spots.add(ground);
    }
    Loc around = ground == null ? beyond : ground;
    for (Loc spot : RiftArrivals.safeSpots(around, SPOTS)) {
      if (!ward.inside(spot)) {
        spots.add(spot);
      }
    }
    return spots;
  }

  private static @Nullable Loc ground(Loc at) {
    WorldRef world = at.world();
    int x = at.blockX();
    int z = at.blockZ();
    for (int y = at.blockY() + SNAP_UP; y >= at.blockY() - SNAP_DOWN; y--) {
      if (y - 1 < world.minHeight() || y + 1 >= world.maxHeight()) {
        continue;
      }
      BlockRef feet = world.blockAt(x, y, z);
      if (feet.isPassable() && !feet.isLiquid() && world.blockAt(x, y + 1, z).isPassable()
          && world.blockAt(x, y - 1, z).isSolid()) {
        return new Loc(world, x + 0.5D, y, z + 0.5D);
      }
    }
    return null;
  }

  private void end(PlayerRef player, Ward ward) {
    if (!wards.remove(player.uuid(), ward)) {
      return;
    }
    ward.close();
    long recast = Math.max(0L, getConfig().recastMillis);
    recastAt.set(player, now() + recast);
    HudStatus.cooldown(player, this, recast);
  }

  /** The line of the ward: portal motes a block above the ground, one every two blocks. */
  private void line(PlayerRef player, Ward ward) {
    ArchitectChalkLine.Bounds b = ward.bounds;
    boolean box = b.mode() == ChalkWandItem.Mode.CUBE;
    double halfX = box ? (b.max().x() - b.min().x() + 1) / 2D : b.radius() + 0.5D;
    double halfZ = box ? (b.max().z() - b.min().z() + 1) / 2D : b.radius() + 0.5D;
    FxArgs args = FxArgs.builder().integer("kind", box ? 2 : 0).number("radius", halfX).number("width", halfZ)
        .integer("ticks", Math.max(1, getConfig().lineTicks)).build();
    List<Vec3> points = outline(box, halfX, halfZ, getConfig().lineSpacing, getConfig().lineMaxPoints);
    cue(ward.center, new FxCue(CUE, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
      for (Vec3 point : points) {
        emitter.particle(Particles.PORTAL, 1, point.x(), 0.2D, point.z(), 0.05D, 0D);
      }
    });
  }

  static List<Vec3> outline(boolean box, double halfX, double halfZ, double spacing, int maxPoints) {
    double gap = Math.max(0.5D, spacing);
    List<Vec3> points = new ArrayList<>();
    if (!box) {
      int count = Math.min(maxPoints, Math.max(8, (int) Math.ceil(2D * Math.PI * halfX / gap)));
      for (int i = 0; i < count; i++) {
        double angle = 2D * Math.PI * i / count;
        points.add(new Vec3(Math.cos(angle) * halfX, 0D, Math.sin(angle) * halfX));
      }
      return points;
    }
    for (double x = -halfX; x <= halfX && points.size() < maxPoints; x += gap) {
      points.add(new Vec3(x, 0D, -halfZ));
      points.add(new Vec3(x, 0D, halfZ));
    }
    for (double z = -halfZ + gap; z < halfZ && points.size() < maxPoints; z += gap) {
      points.add(new Vec3(-halfX, 0D, z));
      points.add(new Vec3(halfX, 0D, z));
    }
    return points;
  }

  private static long now() {
    return AdaptApi.clock().millis();
  }

  /** One raised ward: its shape, where it stands, until when, and the move budget of the current second. */
  private final class Ward {
    private final PlayerRef owner;
    private final ArchitectChalkLine.Bounds bounds;
    private final Loc center;
    private final long until;
    private final int perSecond;
    private long windowStart;
    private int spent;
    private int ticks;
    private volatile boolean live = true;
    private volatile @Nullable TaskHandle task;

    private Ward(PlayerRef owner, ArchitectChalkLine.Bounds bounds, Loc center, long until, int perSecond) {
      this.owner = owner;
      this.bounds = bounds;
      this.center = center;
      this.until = until;
      this.perSecond = perSecond;
    }

    private boolean live() {
      return live;
    }

    /** Takes {@code moves} from this second's budget; false when it is spent. */
    private synchronized boolean spend(int moves, long now) {
      if (now - windowStart >= 1000L) {
        windowStart = now;
        spent = 0;
      }
      if (spent + moves > perSecond) {
        return false;
      }
      spent += moves;
      return true;
    }

    /** Inside the guide's footprint and within the ward's height band. */
    private boolean inside(Loc at) {
      if (!at.world().uid().equals(bounds.worldId())) {
        return false;
      }
      int y = at.blockY();
      int bottom = bounds.min().y() - getConfig().wardDepth;
      int top = bounds.max().y() + getConfig().wardHeight;
      if (y < bottom || y > top) {
        return false;
      }
      int probe = Math.max(bounds.min().y(), Math.min(bounds.max().y(), y));
      return bounds.contains(at.blockX(), probe, at.blockZ());
    }

    private Box area(Config c) {
      return new Box(bounds.min().x(), bounds.min().y() - c.wardDepth, bounds.min().z(), bounds.max().x() + 1D,
          bounds.max().y() + c.wardHeight + 1D, bounds.max().z() + 1D);
    }

    private void close() {
      live = false;
      TaskHandle running = task;
      task = null;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Raise a chalk guide as a ward: hostile mobs that cross it are moved back outside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Largest ward radius, or box half width, in blocks, at levels 1, 2 and 3.", impact = "Higher values ward larger sites.")
    int[] radiusByLevel = {16, 24, 32};
    @ConfigDoc(value = "How long the ward stands, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values keep the site clear longer.")
    long[] durationMillisByLevel = {600_000L, 900_000L, 1_200_000L};
    @ConfigDoc(value = "Most mobs moved out each second, at levels 1, 2 and 3.", impact = "Higher values hold off larger crowds.")
    int[] movesPerSecondByLevel = {2, 3, 4};
    @ConfigDoc(value = "How far you may go from the ward's center before it ends, in blocks.", impact = "Higher values let you work farther from the site.")
    double ownerRange = 64D;
    @ConfigDoc(value = "Wait after a ward ends before you can raise another, in milliseconds.", impact = "Lower values let you raise a ward again sooner.")
    long recastMillis = 60_000L;
    @ConfigDoc(value = "Slowness on a moved mob, in ticks.", impact = "Higher values keep moved mobs slow longer.")
    int slowTicks = 60;
    @ConfigDoc(value = "Slowness amplifier on a moved mob; 1 is Slowness II.", impact = "Higher values slow moved mobs more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Blocks past the line where a moved mob is set down.", impact = "Higher values set mobs down farther out.")
    double outsideBlocks = 3D;
    @ConfigDoc(value = "Speed of the push given to a mob that has no spot to be moved to.", impact = "Higher values throw it farther back over the line.")
    double pushSpeed = 1.2D;
    @ConfigDoc(value = "Upward speed of that push.", impact = "Higher values lift the pushed mob more.")
    double pushLift = 0.35D;
    @ConfigDoc(value = "Ticks between scans for mobs inside the ward.", impact = "Lower values catch mobs sooner at a small cost.")
    int scanTicks = 10;
    @ConfigDoc(value = "Blocks below the guide that still count as inside.", impact = "Higher values ward deeper below the site.")
    int wardDepth = 4;
    @ConfigDoc(value = "Blocks above the guide that still count as inside.", impact = "Higher values ward taller builds.")
    int wardHeight = 24;
    @ConfigDoc(value = "Ticks between redraws of the ward's line.", impact = "Lower values keep the line more solid.")
    int lineTicks = 40;
    @ConfigDoc(value = "Blocks between the motes of the ward's line.", impact = "Lower values draw a denser line.")
    double lineSpacing = 2D;
    @ConfigDoc(value = "Most motes in the ward's line.", impact = "Higher values draw large wards in full.")
    int lineMaxPoints = 128;
  }
}
