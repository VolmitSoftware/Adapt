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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectDemolition;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryStructures;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Discovery leading Architect, third ability: the Mason's Eraser opens a doorway straight through the wall of a
 * generated structure you have found. Nothing drops; the blocks are held in the temporary terrain journal and slide
 * back once you are through or the time runs out, and mobs caught in the doorway are put back on the far side from you.
 */
public final class FalseDoor extends PairAbility<FalseDoor.Config> {
  static final Id CUE = Id.adapt("discovery/false_door");
  private static final AtomicBoolean HOOKED = new AtomicBoolean();
  private static volatile @Nullable FalseDoor current;

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "discovery-architect-false-door");
  private final Map<UUID, Door> doors = playerState();

  /** The clicked wall block, carried into {@link #run}. */
  record Click(BlockRef block) {
  }

  /** One open doorway: where it starts, which way it runs, how far, and when it closes. */
  private static final class Door {
    final TemporaryTerrain.Lease lease;
    final Box volume;
    final Vec3 start;
    final Vec3 heading;
    final int length;
    final Id block;
    int age;
    int closeAt;
    boolean exited;

    Door(TemporaryTerrain.Lease lease, Box volume, Vec3 start, Vec3 heading, int length, Id block, int closeAt) {
      this.lease = lease;
      this.volume = volume;
      this.start = start;
      this.heading = heading;
      this.length = length;
      this.block = block;
      this.closeAt = closeAt;
    }

    /** How far along the doorway {@code at} is, 0 at the clicked face, {@link #length} at the far face. */
    double along(Vec3 at) {
      return at.subtract(start).dot(heading);
    }

    /** The middle of the opening's near edge, on its floor: the cue draws the opening around it. */
    Vec3 threshold() {
      Vec3 middle = volume.center();
      return new Vec3(heading.x() == 0D ? middle.x() : start.x(), volume.minY(), heading.z() == 0D ? middle.z() : start.z());
    }
  }

  public FalseDoor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_door"));
    requires(ArchitectDemolition.ID);
    current = this;
    if (HOOKED.compareAndSet(false, true)) {
      ArchitectDemolition.onEraseNatural(FalseDoor::erase);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    current = this;
    terrain.start();
  }

  @Override
  public void unregister() {
    if (current == this) {
      current = null;
    }
    doors.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().openMillisByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Mason's Eraser on a block it would refuse: a wall of a found structure takes the click. */
  private static boolean erase(PlayerRef player, BlockRef block) {
    FalseDoor door = current;
    if (door == null || door.getActiveLevel(player) <= 0 || door.structure(player, block) == null) {
      return false;
    }
    door.fire(player, null, block.location(), false, new Click(block));
    return true;
  }

  @Override
  public Outcome run(BlockUse use) {
    Click click = context(Click.class);
    PlayerRef player = use.player();
    Door open = doors.get(player.uuid());
    if (click == null || (open != null && open.lease.live())) {
      return Outcome.MISSED;
    }
    BlockRef clicked = click.block();
    GeneratedStructure structure = structure(player, clicked);
    if (structure == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    Vec3 heading = heading(player.location().direction());
    List<BlockRef> cells = new ArrayList<>();
    int length = carve(player, clicked, heading, structure.bounds(), level, cells);
    if (length <= 0 || !farEndAllowed(player, clicked, heading, length)) {
      return Outcome.MISSED;
    }
    int openTicks = ticks(byLevel(getConfig().openMillisByLevel, level));
    TemporaryTerrain.Lease lease = terrain.dig(player, cells, openTicks + getConfig().leaseGraceTicks,
        new TemporaryTerrain.Rules(true, false, 0, false, true, null));
    if (lease == null) {
      return Outcome.MISSED;
    }
    Box volume = volume(lease.cells());
    Vec3 start = new Vec3(clicked.x() + 0.5D, clicked.y(), clicked.z() + 0.5D).subtract(heading.multiply(0.5D));
    Door door = new Door(lease, volume, start, heading, length, clicked.type(), openTicks);
    doors.put(player.uuid(), door);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    doorCue(player, door, clicked, false);
    AdaptApi.scheduler().runAt(clicked.location(), () -> watch(player.uuid(), door), getConfig().checkTicks);
    return Outcome.QUIET;
  }

  /**
   * Fills {@code cells} with the blocks of the doorway, slice by slice away from the player, and returns how many
   * slices it runs. It stops before a slice holding anything it may not lift, and after the first slice that reaches
   * an air pocket; 0 when the clicked slice itself cannot open.
   */
  int carve(PlayerRef player, BlockRef clicked, Vec3 heading, Box bounds, int level, List<BlockRef> cells) {
    int width = Math.max(1, byLevel(getConfig().widthByLevel, level));
    int height = Math.max(1, byLevel(getConfig().heightByLevel, level));
    int depth = Math.max(1, byLevel(getConfig().depthByLevel, level));
    int feet = player.location().blockY();
    int bottom = Math.max(clicked.y() - height + 1, Math.min(clicked.y(), feet));
    int stepX = (int) heading.x();
    int stepZ = (int) heading.z();
    int sideX = -stepZ;
    int sideZ = stepX;
    int slices = 0;
    for (int slice = 0; slice < depth; slice++) {
      List<BlockRef> lifted = new ArrayList<>(width * height);
      boolean pocket = false;
      for (int across = 0; across < width; across++) {
        for (int up = 0; up < height; up++) {
          BlockRef cell = clicked.world().blockAt(clicked.x() + stepX * slice + sideX * across, bottom + up,
              clicked.z() + stepZ * slice + sideZ * across);
          if (cell.isAir() || (cell.isPassable() && !cell.isLiquid())) {
            pocket = true;
          } else if (liftable(cell, bounds)) {
            lifted.add(cell);
          } else {
            return slices;
          }
        }
      }
      if (slice == 0 && !lifted.contains(clicked)) {
        return 0;
      }
      if (lifted.isEmpty()) {
        return slices;
      }
      cells.addAll(lifted);
      slices++;
      if (pocket) {
        return slices;
      }
    }
    return slices;
  }

  /** A natural block of the structure's own masonry, inside its bounds, that holds nothing a restore could lose. */
  boolean liftable(BlockRef cell, Box bounds) {
    String path = cell.type().path();
    if (cell.isLiquid() || !cell.isSolid() || cell.hardness() < 0F || getConfig().neverLifted.contains(path)
        || cell.container() != null || cell.blockEntityData() != null || XpProvenance.wasPlaced(cell)
        || !DiscoveryStructures.contains(bounds, cell.x() + 0.5D, cell.y() + 0.5D, cell.z() + 0.5D)) {
      return false;
    }
    for (String hint : getConfig().masonry) {
      if (path.contains(hint)) {
        return true;
      }
    }
    return false;
  }

  /** The found structure of a door-taking type whose bounds hold the block, or null. */
  @Nullable GeneratedStructure structure(PlayerRef player, BlockRef block) {
    PlayerProfile profile = getPlayer(player);
    if (profile == null || XpProvenance.wasPlaced(block)) {
      return null;
    }
    for (GeneratedStructure structure : FirstVisits.structuresAround(block.center())) {
      if (getConfig().structures.contains(structure.structure().path()) && FirstVisits.logged(profile, structure.structure())) {
        return structure;
      }
    }
    return null;
  }

  /** The cell past the far end must be a place the player may be, inside the border. */
  private boolean farEndAllowed(PlayerRef player, BlockRef clicked, Vec3 heading, int length) {
    Loc far = new Loc(clicked.world(), clicked.x() + 0.5D + heading.x() * length, player.location().y(),
        clicked.z() + 0.5D + heading.z() * length);
    return clicked.world().isInsideBorder(far.position()) && allows(ProtectionCheck.REGION, player, far, null);
  }

  /** Every few ticks: close on time or soon after the owner leaves the far end, never on a player inside. */
  private void watch(UUID owner, Door door) {
    if (!door.lease.live() || doors.get(owner) != door) {
      return;
    }
    int period = getConfig().checkTicks;
    door.age += period;
    PlayerRef player = AdaptApi.platform().host().player(owner);
    if (player == null || !player.isOnline()) {
      close(owner, door, null);
      return;
    }
    if (!door.exited && door.along(player.location().position()) > door.length + getConfig().exitMargin) {
      door.exited = true;
      door.closeAt = Math.min(door.closeAt, door.age + ticks(getConfig().closeAfterExitMillis));
    }
    if (door.age >= door.closeAt) {
      if (!occupiedByPlayer(door)) {
        close(owner, door, player);
        return;
      }
      door.lease.extend(period);
    }
    AdaptApi.scheduler().runAt(Loc.of(player.world(), door.start), () -> watch(owner, door), period);
  }

  private boolean occupiedByPlayer(Door door) {
    for (EntityRef entity : door.lease.cells().isEmpty() ? List.<EntityRef>of()
        : door.lease.cells().get(0).world().entitiesIn(door.volume, (EntityRef found) -> found instanceof PlayerRef)) {
      if (entity.boundingBox().overlaps(door.volume)) {
        return true;
      }
    }
    return false;
  }

  /** Puts the mobs in the doorway out on the side away from the owner, then sets the wall back. */
  private void close(UUID owner, Door door, @Nullable PlayerRef player) {
    doors.remove(owner, door);
    List<BlockRef> cells = door.lease.cells();
    if (cells.isEmpty()) {
      door.lease.release();
      return;
    }
    boolean ownerFar = player != null && door.along(player.location().position()) > door.length / 2D;
    double out = ownerFar ? -getConfig().pushClearance : door.length + getConfig().pushClearance;
    for (EntityRef entity : cells.get(0).world().entitiesIn(door.volume, (EntityRef found) -> found instanceof MobRef)) {
      if (!entity.boundingBox().overlaps(door.volume)) {
        continue;
      }
      Loc at = entity.location();
      Vec3 lateral = at.position().subtract(door.start).subtract(door.heading.multiply(door.along(at.position())));
      Vec3 to = door.start.add(lateral).add(door.heading.multiply(out));
      entity.teleport(new Loc(at.world(), to.x(), at.y(), to.z(), at.yaw(), at.pitch()), TeleportCause.PLUGIN);
    }
    door.lease.release();
    if (player != null) {
      doorCue(player, door, cells.get(0), true);
    }
  }

  private void doorCue(PlayerRef player, Door door, BlockRef face, boolean closing) {
    Loc at = Loc.of(face.world(), door.threshold());
    int width = (int) Math.round(Math.abs(door.heading.x()) > 0D ? door.volume.widthZ() : door.volume.widthX());
    FxArgs args = FxArgs.builder().vector("direction", door.heading).integer("width", width)
        .integer("height", (int) Math.round(door.volume.height())).integer("depth", door.length).id("block", door.block)
        .flag("closing", closing).integer("ticks", closing ? getConfig().closeCueTicks : door.closeAt).build();
    cue(at, new FxCue(CUE, args), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(face.state()), 10, door.heading.x() * 0.5D, 1D, door.heading.z() * 0.5D, 0.5D, 0D)
        .sound(closing ? Sounds.BLOCK_STONE_PLACE : Sounds.BLOCK_STONE_BREAK, 0.7F, closing ? 1.0F : 0.6F));
  }

  /** The level axis the player faces most, as a unit step. */
  static Vec3 heading(Vec3 look) {
    if (Math.abs(look.x()) >= Math.abs(look.z())) {
      return new Vec3(look.x() < 0D ? -1D : 1D, 0D, 0D);
    }
    return new Vec3(0D, 0D, look.z() < 0D ? -1D : 1D);
  }

  private static Box volume(List<BlockRef> cells) {
    double minX = Double.MAX_VALUE;
    double minY = Double.MAX_VALUE;
    double minZ = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    double maxZ = -Double.MAX_VALUE;
    for (BlockRef cell : cells) {
      minX = Math.min(minX, cell.x());
      minY = Math.min(minY, cell.y());
      minZ = Math.min(minZ, cell.z());
      maxX = Math.max(maxX, cell.x() + 1D);
      maxY = Math.max(maxY, cell.y() + 1D);
      maxZ = Math.max(maxZ, cell.z() + 1D);
    }
    return new Box(minX, minY, minZ, maxX, maxY, maxZ);
  }

  private static int ticks(long millis) {
    return (int) Math.max(1L, millis / 50L);
  }

  @ConfigDescription("Your Mason's Eraser opens a doorway through the wall of a structure you have logged, and the wall closes behind you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Doorway width in blocks at levels 1, 2 and 3.", impact = "Higher values open wider doorways.")
    int[] widthByLevel = {1, 2, 2};
    @ConfigDoc(value = "Doorway height in blocks at levels 1, 2 and 3.", impact = "Higher values open taller doorways.")
    int[] heightByLevel = {2, 3, 3};
    @ConfigDoc(value = "Most blocks of wall a doorway goes through at levels 1, 2 and 3.", impact = "Higher values cut through thicker walls.")
    int[] depthByLevel = {3, 5, 8};
    @ConfigDoc(value = "How long a doorway stays open at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to get through.")
    long[] openMillisByLevel = {8_000L, 12_000L, 16_000L};
    @ConfigDoc(value = "How soon the doorway closes after you step out of its far end, in milliseconds.", impact = "Higher values leave it open longer behind you.")
    long closeAfterExitMillis = 1_000L;
    @ConfigDoc(value = "Ticks between checks of an open doorway.", impact = "Lower values close it closer to the moment, at a little more cost.")
    int checkTicks = 5;
    @ConfigDoc(value = "Ticks the blocks stay held past the planned close, so the close always runs first.", impact = "Rarely needs changing.")
    int leaseGraceTicks = 40;
    @ConfigDoc(value = "How far past the far face you must stand to count as through, in blocks.", impact = "Higher values wait for you to walk farther out.")
    double exitMargin = 0.3D;
    @ConfigDoc(value = "How far outside the doorway a mob caught in it is put, in blocks.", impact = "Higher values put mobs farther from the wall.")
    double pushClearance = 0.6D;
    @ConfigDoc(value = "Ticks the closing look plays.", impact = "Higher values slide the wall back slower.")
    int closeCueTicks = 8;
    @ConfigDoc(value = "Structures whose walls open, by structure id path.", impact = "Add or remove structures where doorways work.")
    List<String> structures = new ArrayList<>(List.of("stronghold", "ancient_city", "monument", "end_city", "bastion_remnant", "fortress",
        "mansion", "trial_chambers", "desert_pyramid", "jungle_pyramid", "pillager_outpost"));
    @ConfigDoc(value = "Words in a block id that mark it as structure masonry a doorway may lift.", impact = "Add words to let doorways open through more materials.")
    List<String> masonry = new ArrayList<>(List.of("brick", "tile", "cobble", "prismarine", "purpur", "polished", "sandstone", "planks",
        "_log", "_wood", "chiseled", "cut_", "blackstone", "copper", "glass", "wool", "terracotta", "quartz",
        "smooth_stone", "sea_lantern", "gilded"));
    @ConfigDoc(value = "Blocks a doorway never lifts, by id path; the doorway stops in front of them.", impact = "Add blocks that must never open.")
    List<String> neverLifted = new ArrayList<>(List.of("spawner", "trial_spawner", "vault", "end_portal_frame", "bedrock",
        "reinforced_deepslate", "chest", "trapped_chest", "barrel"));

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
