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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.item.CarriedTool;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Excavation, second ability: sprint and swap hands with a shovel facing natural soft ground and you
 * travel through it along your look. A 1 by 2 passage opens a block ahead and closes two blocks behind, restoring what
 * was there with no drops; creatures, containers and finds within reach are outlined for you while you go.
 */
public final class Underway extends PairAbility<Underway.Config> {
  static final Id CUE = Id.adapt("discovery/underway");
  private static final Set<Id> SOFT = Set.of(Id.minecraft("dirt"), Id.minecraft("coarse_dirt"),
      Id.minecraft("rooted_dirt"), Id.minecraft("grass_block"), Id.minecraft("podzol"), Id.minecraft("mycelium"),
      Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"), Id.minecraft("clay"), Id.minecraft("mud"),
      Id.minecraft("snow"), Id.minecraft("snow_block"), Id.minecraft("soul_sand"), Id.minecraft("soul_soil"));
  private static final Set<Id> GRAVITY = Set.of(Id.minecraft("sand"), Id.minecraft("red_sand"), Id.minecraft("gravel"),
      Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));
  private static final Set<Id> FINDS = Set.of(Id.minecraft("chest"), Id.minecraft("trapped_chest"), Id.minecraft("barrel"),
      Id.minecraft("decorated_pot"), Id.minecraft("suspicious_sand"), Id.minecraft("suspicious_gravel"));

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "discovery-excavation-underway");
  private final Map<UUID, Dive> dives = new ConcurrentHashMap<>();

  public Underway(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, length(level), 1);
    statLore(v, Format.f(speed(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled()) {
      return;
    }
    Dive dive = dives.get(player.uuid());
    if (dive != null) {
      e.setCancelled(true);
      end(player, dive);
      return;
    }
    if (!player.isSprinting() || player.isSneaking() || !ItemKinds.isShovel(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    Loc eye = player.eyeLocation();
    BlockRef aimed = player.world().rayTraceBlock(eye.position(), eye.direction(), getConfig().aimReach, false);
    if (aimed == null || !soft(aimed)) {
      return;
    }
    e.setCancelled(true);
    fire(player, null, aimed.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    Loc at = player.location();
    Dive dive = new Dive(at.world(), heading(at, getConfig().maxPitch), at.position(), length(level), speed(level) / 20D);
    if (open(player, dive, ahead(dive.world, dive.at, dive.heading)) < 0) {
      release(dive);
      return Outcome.MISSED;
    }
    dives.put(player.uuid(), dive);
    dive.task = AdaptApi.scheduler().repeatEntity(player, () -> step(player, dive), 1L, 1L, () -> finish(player, dive));
    if (dive.task == null) {
      dives.remove(player.uuid(), dive);
      release(dive);
      return Outcome.MISSED;
    }
    for (EntityRef entity : player.world().nearbyEntities(at.position(), getConfig().senseRadius, getConfig().senseRadius,
        getConfig().senseRadius)) {
      if (entity instanceof MobRef mob && mob.target() != null && player.uuid().equals(mob.target().uuid())) {
        mob.setTarget(null);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    surfaceCue(player, at, false);
    sense(player);
    return Outcome.QUIET;
  }

  /** The look turned into the dive heading, its pitch held within {@code maxPitch} degrees of level. */
  static Vec3 heading(Loc at, double maxPitch) {
    float pitch = (float) Math.max(-maxPitch, Math.min(maxPitch, at.pitch()));
    return Vec3.fromRotation(at.yaw(), pitch).normalize();
  }

  private void step(PlayerRef player, Dive dive) {
    if (!player.isOnline() || player.isDead() || !player.world().uid().equals(dive.world.uid())) {
      end(player, dive);
      return;
    }
    dive.age++;
    if (dive.travelled + dive.step > dive.length) {
      end(player, dive);
      return;
    }
    Vec3 next = dive.at.add(dive.heading.multiply(dive.step));
    List<BlockRef> needed = new ArrayList<>(body(dive.world, next));
    needed.addAll(ahead(dive.world, next, dive.heading));
    int ground = open(player, dive, needed);
    if (ground < 0 || (ground == 0 && dive.entered)) {
      end(player, dive);
      return;
    }
    int before = (int) (dive.travelled / Math.max(1, getConfig().blocksPerDurability));
    dive.at = next;
    dive.travelled += dive.step;
    Loc look = player.location();
    player.teleport(new Loc(look.world(), next.x(), next.y(), next.z(), look.yaw(), look.pitch()), TeleportCause.PLUGIN);
    player.setVelocity(Vec3.ZERO);
    player.setFallDistance(0F);
    if ((int) (dive.travelled / Math.max(1, getConfig().blocksPerDurability)) > before && !wear(player)) {
      end(player, dive);
      return;
    }
    close(player, dive, false);
    if (dive.age % Math.max(1, getConfig().senseTicks) == 0) {
      sense(player);
    }
    if (dive.age % Math.max(1, getConfig().dustTicks) == 0) {
      surfaceCue(player, player.location(), false);
    }
  }

  /** Pays one durability point; false when the shovel is gone or would break. */
  private boolean wear(PlayerRef player) {
    if (!ItemKinds.isShovel(player.inventory().mainHand()) || !BonusBreaks.canCharge(player.inventory().mainHand(), 1)) {
      return false;
    }
    CarriedTool.wear(player, player.inventory().heldSlot(), 1);
    return true;
  }

  /**
   * Opens every cell that is not already open and returns how many of them are passage rather than open air; -1
   * (opening nothing more) at the first that may not open.
   */
  private int open(PlayerRef player, Dive dive, List<BlockRef> cells) {
    int ground = 0;
    for (BlockRef cell : cells) {
      if (cell.isLiquid()) {
        return -1;
      }
      if (terrain.owns(cell)) {
        ground++;
        continue;
      }
      if (cell.isPassable()) {
        continue;
      }
      if (!soft(cell) || !canBlockBreak(player, cell.location())) {
        return -1;
      }
      TemporaryTerrain.Lease lease = terrain.dig(player, List.of(cell), getConfig().cellLifeTicks,
          new TemporaryTerrain.Rules(true, false, 0, false, true, null));
      if (lease == null) {
        return -1;
      }
      dive.open.add(new Open(cell, lease));
      dive.entered = true;
      ground++;
    }
    return ground;
  }

  /** Closes the cells behind the body (or all of them once the dive is over), keeping any a living thing stands in. */
  private void close(PlayerRef player, Dive dive, boolean all) {
    double behind = getConfig().closeBehind;
    Vec3 body = player.location().position().add(0D, 1D, 0D);
    for (Iterator<Open> it = dive.open.iterator(); it.hasNext(); ) {
      Open cell = it.next();
      Vec3 center = cell.block().center().position();
      boolean passed = all || center.subtract(body).dot(dive.heading) < -behind;
      if (passed && !occupied(cell.block())) {
        cell.lease().release();
        it.remove();
      }
    }
  }

  private void end(PlayerRef player, Dive dive) {
    if (dive.over) {
      return;
    }
    dive.over = true;
    if (dive.task != null) {
      dive.task.cancel();
    }
    finish(player, dive);
  }

  /** Surfaces the player on the nearest open air and lets the passage close around them as they leave it. */
  private void finish(PlayerRef player, Dive dive) {
    dive.over = true;
    if (!dives.remove(player.uuid(), dive)) {
      return;
    }
    MarkViews.clearViewer(getId().toString(), player.uuid());
    if (player.isOnline() && !player.isDead()) {
      Loc air = surface(player, dive);
      if (air != null) {
        player.teleport(air, TeleportCause.PLUGIN);
      }
      player.setFallDistance(0F);
      surfaceCue(player, player.location(), true);
      addStat(player, "discovery.excavation.underway.blocks", (int) dive.travelled);
    }
    close(player, dive, true);
    if (!dive.open.isEmpty()) {
      dive.task = AdaptApi.scheduler().repeatEntity(player, () -> {
        close(player, dive, true);
        if (dive.open.isEmpty() && dive.task != null) {
          dive.task.cancel();
        }
      }, 1L, 1L, () -> release(dive));
      if (dive.task == null) {
        release(dive);
      }
    }
  }

  /** The nearest standing spot outside the passage with air for the body and ground below, within reach. */
  private @Nullable Loc surface(PlayerRef player, Dive dive) {
    Loc at = player.location();
    int radius = Math.max(0, getConfig().surfaceRadius);
    Loc best = null;
    double bestDistance = Double.MAX_VALUE;
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dz = -radius; dz <= radius; dz++) {
        for (int dy = -1; dy <= radius; dy++) {
          BlockRef feet = at.world().blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz);
          BlockRef head = feet.relative(0, 1, 0);
          if (!feet.isPassable() || feet.isLiquid() || !head.isPassable() || head.isLiquid() || terrain.owns(feet)
              || terrain.owns(head) || !feet.relative(0, -1, 0).isSolid()) {
            continue;
          }
          double distance = (double) (dx * dx) + (dy * dy) + (dz * dz);
          if (distance < bestDistance) {
            bestDistance = distance;
            best = new Loc(at.world(), feet.x() + 0.5D, feet.y(), feet.z() + 0.5D, at.yaw(), at.pitch());
          }
        }
      }
    }
    return best;
  }

  private void release(Dive dive) {
    for (Open cell : dive.open) {
      cell.lease().release();
    }
    dive.open.clear();
  }

  /** Creatures, containers and finds within the sense radius, outlined for the diver alone. */
  private void sense(PlayerRef player) {
    int ticks = getConfig().senseTicks + getConfig().senseOverlapTicks;
    double radius = getConfig().senseRadius;
    Loc at = player.location();
    for (EntityRef entity : player.world().nearbyEntities(at.position(), radius, radius, radius)) {
      if (entity instanceof LivingRef && !entity.uuid().equals(player.uuid()) && !entity.has(EntityTrait.DISPLAY)) {
        MarkViews.entity(getId().toString(), entity.uuid().toString(), player, entity, SkillMaterial.DISCOVERY_GLINT, ticks);
      }
    }
    for (BlockRef block : KeenEyeFinds.around(at, radius, getConfig().senseLimit, FINDS::contains)) {
      MarkViews.block(getId().toString(), block.x() + "," + block.y() + "," + block.z(), player, block.location(),
          block.state(), SkillMaterial.DISCOVERY_BRASS, ticks);
    }
  }

  private void surfaceCue(PlayerRef player, Loc at, boolean surfacing) {
    BlockRef ground = at.world().blockAt(at);
    Id block = soft(ground) ? ground.type() : Id.minecraft("sand");
    cue(at, new FxCue(CUE, FxArgs.builder().id("block", block).flag("surface", surfacing).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          fx.particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), surfacing ? 14 : 5,
              0D, 1D, 0D, surfacing ? 0.6D : 0.3D, 0D);
          fx.sound(surfacing ? Sounds.BLOCK_SAND_BREAK : Sounds.BLOCK_SAND_STEP, surfacing ? 0.8F : 0.4F, 0.7F);
        });
  }

  /** Natural soft ground without a block entity that the passage may open. */
  static boolean soft(BlockRef block) {
    return SOFT.contains(block.type()) && Unearth.natural(block) && block.blockEntityData() == null
        && block.container() == null;
  }

  private static List<BlockRef> body(WorldRef world, Vec3 feet) {
    BlockRef low = world.blockAt((int) Math.floor(feet.x()), (int) Math.floor(feet.y()), (int) Math.floor(feet.z()));
    return List.of(low, low.relative(0, 1, 0));
  }

  /** The 1 by 2 cells a block ahead of the dive's body. */
  private static List<BlockRef> ahead(WorldRef world, Vec3 at, Vec3 heading) {
    Vec3 front = at.add(heading);
    BlockRef low = world.blockAt((int) Math.floor(front.x()),
        (int) Math.floor(front.y() + 0.01D), (int) Math.floor(front.z()));
    return List.of(low, low.relative(0, 1, 0));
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

  /** Sand and gravel resting on an open cell of the passage stay put. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityChangeBlockEvent e) {
    BlockRef block = e.block();
    if (GRAVITY.contains(block.type()) && terrain.owns(block.relative(0, -1, 0))) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.SUFFOCATION && dives.containsKey(e.entity().uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityTargetEvent e) {
    if (e.target() != null && dives.containsKey(e.target().uuid())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Dive dive = dives.get(e.player().uuid());
    if (dive != null) {
      dive.over = true;
      if (dive.task != null) {
        dive.task.cancel();
      }
      dives.remove(e.player().uuid(), dive);
      release(dive);
    }
    terrain.releaseAll(e.player().uuid());
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  boolean diving(PlayerRef player) {
    return dives.containsKey(player.uuid());
  }

  int length(int level) {
    return Math.max(1, byLevel(getConfig().lengthByLevel, level));
  }

  double speed(int level) {
    return Math.max(0.1D, byLevel(getConfig().speedByLevel, level));
  }

  @Override
  public void unregister() {
    for (Dive dive : List.copyOf(dives.values())) {
      dive.over = true;
      if (dive.task != null) {
        dive.task.cancel();
      }
    }
    dives.clear();
    terrain.stop();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  private record Open(BlockRef block, TemporaryTerrain.Lease lease) {
  }

  private static final class Dive {
    final Vec3 heading;
    final WorldRef world;
    final double length;
    final double step;
    final List<Open> open = new ArrayList<>();
    Vec3 at;
    double travelled;
    int age;
    boolean over;
    boolean entered;
    TaskHandle task;

    Dive(WorldRef world, Vec3 heading, Vec3 at, double length, double step) {
      this.heading = heading;
      this.at = at;
      this.length = length;
      this.step = step;
      this.world = world;
    }
  }

  @ConfigDescription("Sprint and swap hands with a shovel to travel through natural sand, dirt and gravel; the ground closes behind you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Travel speed at levels 1, 2 and 3, in blocks per second.", impact = "Higher values cross ground faster.")
    double[] speedByLevel = {5D, 6D, 7D};
    @ConfigDoc(value = "Longest dive at levels 1, 2 and 3, in blocks.", impact = "Higher values travel farther per dive.")
    int[] lengthByLevel = {32, 48, 64};
    @ConfigDoc(value = "Blocks travelled per point of shovel durability.", impact = "Higher values wear the shovel less.")
    int blocksPerDurability = 4;
    @ConfigDoc(value = "Radius creatures, containers and finds are outlined in while you travel, in blocks.", impact = "Higher values show more of what is buried around you.")
    double senseRadius = 16D;
    @ConfigDoc(value = "Most containers and finds outlined at once.", impact = "Lower values mark fewer blocks.")
    int senseLimit = 32;
    @ConfigDoc(value = "Ticks between outline refreshes while you travel.", impact = "Higher values refresh less often.")
    int senseTicks = 10;
    @ConfigDoc(value = "Ticks an outline overlaps the next refresh so it never blinks.", impact = "Higher values hold outlines a little longer.")
    int senseOverlapTicks = 5;
    @ConfigDoc(value = "Steepest dive up or down, in degrees from level.", impact = "Higher values let you dive and climb steeper.")
    double maxPitch = 45D;
    @ConfigDoc(value = "How far you can look at the ground to start a dive, in blocks.", impact = "Higher values start dives from farther away.")
    double aimReach = 2D;
    @ConfigDoc(value = "How far behind your body a cell closes, in blocks.", impact = "Higher values leave a longer open passage behind you.")
    double closeBehind = 2D;
    @ConfigDoc(value = "How far from where a dive ends you may surface, in blocks.", impact = "Higher values find open air farther away.")
    int surfaceRadius = 4;
    @ConfigDoc(value = "Longest an open cell is held before it closes regardless, in ticks.", impact = "Higher values keep a passage open longer if the dive stalls.")
    int cellLifeTicks = 600;
    @ConfigDoc(value = "Ticks between dust puffs on the surface over your path.", impact = "Visual only.")
    int dustTicks = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
