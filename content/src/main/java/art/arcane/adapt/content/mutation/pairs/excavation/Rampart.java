package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.adaptation.excavation.ExcavationBlocks;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationHeave;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Blocking, second ability: Living Wall's plant, on natural ground, raises a rampart of the ground's
 * own block instead of the glass screen. Whatever stands in its cells is heaved out to the far side first. Living Wall
 * keeps the shield, the damage reduction, the pickup and the expiry.
 */
public final class Rampart extends PairAbility<Rampart.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final Id STONE = Id.minecraft("stone");
  private static final int LEASE_MARGIN_TICKS = 100;
  private static final double CLEARANCE = 0.2D;
  private static final Map<String, Id> STAND_INS = Map.of("sand", Id.minecraft("sandstone"),
      "red_sand", Id.minecraft("red_sandstone"), "suspicious_sand", Id.minecraft("sandstone"),
      "gravel", Id.minecraft("coarse_dirt"), "suspicious_gravel", Id.minecraft("coarse_dirt"),
      "snow", Id.minecraft("snow_block"), "powder_snow", Id.minecraft("snow_block"),
      "soul_sand", Id.minecraft("soul_soil"));
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "excavation-blocking-rampart");
  private final Map<UUID, Raised> pending = new ConcurrentHashMap<>();
  private final Map<UUID, Standing> standing = new ConcurrentHashMap<>();
  private Subscription shaper = Subscription.NONE;
  private Subscription walls = Subscription.NONE;

  /** What the plant carries out of {@link #run}: the wall's plan and what it did to the ground. */
  private static final class Plant {
    private LivingWall.Plan plan;
    private Raised raised;
  }

  /** A rampart planned: its look, for the cue once Living Wall has raised it. */
  private record Raised(Id block, Vec3 facing, Vec3 center, int width, int height, int heaved) {
  }

  /** A rampart standing: how many cells it began with and how many have been broken out. */
  private static final class Standing {
    private final int total;
    private int opened;

    private Standing(int total) {
      this.total = total;
    }
  }

  public Rampart(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
    requires(LivingWall.ID, Landshaper.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, byLevel(getConfig().heightByLevel, level), 2);
    statLore(v, onOff(level >= getConfig().slitAtLevel), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    shaper.cancel();
    walls.cancel();
    terrain.start();
    shaper = LivingWall.shapePlant(this::shape);
    walls = LivingWall.onWall(new Wall());
  }

  @Override
  public void unregister() {
    shaper.cancel();
    walls.cancel();
    shaper = Subscription.NONE;
    walls = Subscription.NONE;
    terrain.stop();
    pending.clear();
    standing.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    pending.remove(e.player().uuid());
    standing.remove(e.player().uuid());
  }

  /** Living Wall's plant on natural ground: the rampart's cells, or null for the glass screen. */
  private LivingWall.@Nullable Plan shape(PlayerRef player, int level) {
    pending.remove(player.uuid());
    if (getActiveLevel(player) <= 0 || !Footing.natural(player)) {
      return null;
    }
    Plant plant = new Plant();
    fire(player, null, player.location(), false, plant);
    if (plant.plan == null) {
      return null;
    }
    pending.put(player.uuid(), plant.raised);
    return plant.plan;
  }

  @Override
  public Outcome run(BlockUse use) {
    Plant plant = context(Plant.class);
    Landshaper landshaper = owned(Landshaper.ID, Landshaper.class);
    if (plant == null || landshaper == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Loc origin = player.location();
    Vec3 facing = cardinal(origin.direction());
    int width = byLevel(getConfig().widthByLevel, level);
    int height = byLevel(getConfig().heightByLevel, level);
    int lifeTicks = (int) Math.max(1L, byLevel(getConfig().lifeMillisByLevel, level) / 50L);
    List<BlockRef> cells = layout(player, origin, facing, width, height, level >= getConfig().slitAtLevel);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    cells = cleared(player, cells, lifeTicks + LEASE_MARGIN_TICKS);
    Set<UUID> moved = new HashSet<>();
    int heaved = heave(player, landshaper, cells, facing, moved);
    cells = unoccupied(cells, moved);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    Id material = material(Footing.under(player));
    Map<BlockRef, Id> materials = new HashMap<>();
    for (BlockRef cell : cells) {
      materials.put(cell, material);
    }
    plant.plan = new LivingWall.Plan(cells, materials, lifeTicks, false);
    Vec3 center = origin.position().add(facing.multiply(getConfig().distance));
    plant.raised = new Raised(material, facing, center, width, height, heaved);
    return Outcome.QUIET;
  }

  /** The cells the rampart would fill: one column per step across, each standing on the ground of its own height. */
  private List<BlockRef> layout(PlayerRef player, Loc origin, Vec3 facing, int width, int height, boolean slit) {
    WorldRef world = origin.world();
    BlockPos feet = origin.blockPos();
    int forwardX = (int) facing.x();
    int forwardZ = (int) facing.z();
    List<BlockRef> cells = new ArrayList<>();
    for (int across = -(width / 2); across <= width / 2; across++) {
      int x = feet.x() + (forwardX * getConfig().distance) - (forwardZ * across);
      int z = feet.z() + (forwardZ * getConfig().distance) + (forwardX * across);
      int base = baseOf(world, x, feet.y(), z);
      if (base == Integer.MIN_VALUE) {
        continue;
      }
      for (int up = 0; up < height; up++) {
        if (slit && across == 0 && up == getConfig().slitHeight) {
          continue;
        }
        BlockRef cell = world.blockAt(x, base + up, z);
        if (!cell.isLiquid() && (cell.isAir() || cell.isReplaceable())) {
          cells.add(cell);
        }
      }
    }
    return cells;
  }

  /** The first open height within a block of the feet that has solid ground under it, or none. */
  private static int baseOf(WorldRef world, int x, int feetY, int z) {
    for (int y : new int[]{feetY, feetY + 1, feetY - 1}) {
      BlockRef floor = world.blockAt(x, y - 1, z);
      BlockRef here = world.blockAt(x, y, z);
      if (floor.isSolid() && !floor.isLiquid() && !here.isLiquid() && (here.isAir() || here.isReplaceable())) {
        return y;
      }
    }
    return Integer.MIN_VALUE;
  }

  /** Lifts replaceable plants out of the cells for the rampart's life, then keeps the cells that are open air. */
  private List<BlockRef> cleared(PlayerRef player, List<BlockRef> cells, int leaseTicks) {
    List<BlockRef> plants = new ArrayList<>();
    for (BlockRef cell : cells) {
      if (!cell.isAir()) {
        plants.add(cell);
      }
    }
    if (!plants.isEmpty()) {
      terrain.dig(player, plants, leaseTicks, TemporaryTerrain.Rules.standard());
    }
    List<BlockRef> open = new ArrayList<>();
    for (BlockRef cell : cells) {
      if (cell.isAir() && canBlockPlace(player, cell.location())) {
        open.add(cell);
      }
    }
    return open;
  }

  /** Moves everything standing in a cell to the far side, noting it in {@code moved}, and heaves what the owner may harm. */
  private int heave(PlayerRef player, Landshaper landshaper, List<BlockRef> cells, Vec3 facing, Set<UUID> moved) {
    int heaved = 0;
    double damage = landshaper.slamDamage(player);
    for (EntityRef entity : occupants(player, cells)) {
      if (!(entity instanceof LivingRef living)) {
        continue;
      }
      CompletableFuture<Boolean> arrival = relocate(living, cells, facing);
      if (arrival == null) {
        continue;
      }
      moved.add(living.uuid());
      if (TargetRules.harmable(this, player, living)) {
        Vec3 push = facing.multiply(getConfig().push).withY(getConfig().lift);
        if (ExcavationHeave.heave(player, living, damage, push, SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier)) {
          heaved++;
          // A teleport that lands later clears the speed.
          arrival.thenAccept((Boolean landed) -> AdaptApi.scheduler().runEntity(living, () -> living.setVelocity(push)));
        }
      }
    }
    return heaved;
  }

  private static List<EntityRef> occupants(PlayerRef player, List<BlockRef> cells) {
    List<EntityRef> found = new ArrayList<>();
    WorldRef world = player.world();
    for (BlockRef cell : cells) {
      for (EntityRef entity : world.nearbyEntities(cell.center().position(), 1.5D, 1.5D, 1.5D)) {
        if (entity instanceof LivingRef && !found.contains(entity) && entity.boundingBox().overlaps(box(cell))) {
          found.add(entity);
        }
      }
    }
    return found;
  }

  private static Box box(BlockRef cell) {
    return new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
  }

  /** Sends the creature just past the far face of the wall; null when there is no room for it there. */
  private @Nullable CompletableFuture<Boolean> relocate(LivingRef living, List<BlockRef> cells, Vec3 facing) {
    Loc at = living.location();
    double along = (at.x() * facing.x()) + (at.z() * facing.z());
    double edge = Math.floor(along) + (facing.x() + facing.z() > 0D ? 1D : 0D);
    double step = Math.max(0D, (edge - along) * (facing.x() + facing.z())) + (living.width() / 2D) + CLEARANCE;
    Loc to = at.add(facing.multiply(step));
    int body = (int) Math.ceil(living.height());
    for (int up = 0; up < body; up++) {
      BlockRef cell = to.world().blockAt(to.blockX(), to.blockY() + up, to.blockZ());
      if (cell.isSolid() || cell.isLiquid() || inside(cells, cell)) {
        return null;
      }
    }
    return living.teleportKeepingRotation(to, TeleportCause.PLUGIN);
  }

  private static boolean inside(List<BlockRef> cells, BlockRef cell) {
    for (BlockRef candidate : cells) {
      if (candidate.pos().equals(cell.pos())) {
        return true;
      }
    }
    return false;
  }

  /** Drops every cell a living creature that is not on its way out still overlaps, so nothing is walled in. */
  private static List<BlockRef> unoccupied(List<BlockRef> cells, Set<UUID> moved) {
    List<BlockRef> free = new ArrayList<>();
    for (BlockRef cell : cells) {
      boolean taken = false;
      for (EntityRef entity : cell.world().nearbyEntities(cell.center().position(), 1.5D, 1.5D, 1.5D)) {
        if (entity instanceof LivingRef && !moved.contains(entity.uuid()) && entity.boundingBox().overlaps(box(cell))) {
          taken = true;
          break;
        }
      }
      if (!taken) {
        free.add(cell);
      }
    }
    return free;
  }

  /** The ground's own block where Living Wall may raise it, else the nearest block it may. */
  private static Id material(BlockRef ground) {
    Id type = ground.type();
    if (LivingWall.SHAPE_MATERIALS.contains(type)) {
      return type;
    }
    Id standIn = STAND_INS.get(type.path());
    if (standIn != null) {
      return standIn;
    }
    return ExcavationBlocks.isNaturalRock(type) ? STONE : DIRT;
  }

  private static Vec3 cardinal(Vec3 direction) {
    if (Math.abs(direction.x()) >= Math.abs(direction.z())) {
      return new Vec3(direction.x() >= 0D ? 1D : -1D, 0D, 0D);
    }
    return new Vec3(0D, 0D, direction.z() >= 0D ? 1D : -1D);
  }

  /** Anyone breaking a rampart block opens that cell; when half are gone the rest fall. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    LivingWall wall = owned(LivingWall.ID, LivingWall.class);
    if (wall == null || e.protectionProbe()) {
      return;
    }
    for (Map.Entry<UUID, Standing> entry : standing.entrySet()) {
      if (!wall.openCell(entry.getKey(), e.block())) {
        continue;
      }
      Standing rampart = entry.getValue();
      rampart.opened++;
      if (rampart.opened >= Math.ceil(rampart.total * getConfig().fallShare)) {
        LivingWall.Span span = wall.span(entry.getKey());
        if (span != null) {
          for (BlockRef cell : span.blocks()) {
            wall.openCell(entry.getKey(), cell);
          }
        }
      }
      return;
    }
  }

  /** Draws the rise once Living Wall raised the cells, and keeps count of them for breaks. */
  private final class Wall implements LivingWall.WallListener {
    @Override
    public void planted(PlayerRef owner, List<BlockRef> raised) {
      Raised look = pending.remove(owner.uuid());
      if (look == null || raised.isEmpty()) {
        return;
      }
      standing.put(owner.uuid(), new Standing(raised.size()));
      show(owner, look, raised.size());
    }

    @Override
    public void lifted(PlayerRef owner, boolean pickedUp) {
      standing.remove(owner.uuid());
    }
  }

  private void show(PlayerRef player, Raised look, int cells) {
    Vec3 around = look.center().subtract(player.location().position());
    ExcavationFidelity.cue(this, player.location(), "rampart", FxArgs.builder().id("block", look.block())
            .vector("direction", look.facing()).integer("width", look.width()).integer("height", look.height())
            .integer("heaved", look.heaved()).number("distance", getConfig().distance).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(Footing.under(player).state()), Math.min(24, 4 + cells), around.x(), 0.2D, around.z(),
                look.width() * 0.3D, 0.3D)
            .chord(Sounds.BLOCK_ROOTED_DIRT_BREAK, 1F, 0.6F, Sounds.BLOCK_GRAVEL_BREAK, 0.8F, 0.5F));
  }

  @ConfigDescription("Living Wall, planted on natural ground, raises a rampart of the ground's own block that heaves aside whatever stood in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rampart width in blocks at levels 1, 2 and 3.", impact = "Higher values cover more of the field.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Rampart height in blocks at levels 1, 2 and 3.", impact = "Higher values make mobs path around instead of over.")
    int[] heightByLevel = {2, 3, 3};
    @ConfigDoc(value = "Level from which the middle column keeps a firing slit.", impact = "Lower values give the slit sooner.")
    int slitAtLevel = 3;
    @ConfigDoc(value = "Height above the ground of the firing slit, in blocks.", impact = "Raise it to match the shooter's eye line.")
    int slitHeight = 1;
    @ConfigDoc(value = "Blocks in front of you the rampart rises.", impact = "Higher values raise it farther out.")
    int distance = 2;
    @ConfigDoc(value = "Milliseconds the rampart stands at levels 1, 2 and 3.", impact = "Higher values keep it up longer.")
    long[] lifeMillisByLevel = {30_000L, 45_000L, 60_000L};
    @ConfigDoc(value = "Share of cells that must be broken out before the rest fall.", impact = "Lower values let a few hits end the rampart.")
    double fallShare = 0.5D;
    @ConfigDoc(value = "Horizontal speed the heave throws creatures with.", impact = "Higher values throw them farther.")
    double push = 0.6D;
    @ConfigDoc(value = "Upward speed the heave adds.", impact = "Higher values lift them higher.")
    double lift = 0.3D;
    @ConfigDoc(value = "Ticks of Slowness the heave leaves.", impact = "Higher values hold them back longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness level the heave leaves, counted from 0.", impact = "Higher values slow them harder.")
    int slowAmplifier = 1;
  }
}
