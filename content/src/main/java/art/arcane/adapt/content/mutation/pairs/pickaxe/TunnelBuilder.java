package art.arcane.adapt.content.mutation.pairs.pickaxe;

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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectSmartShape;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pickaxes leading Architect, first ability: every Earthshaker bore comes out finished. Cobblestone or cobbled
 * deepslate from the inventory fills gaps and caps fluid in the floor row (level 1), seals the openings round the
 * walls and ceiling (level 2) and cuts the floor of a sloped bore into stairs (level 3). A block in the off hand
 * still lines the natural stone of the walls. Every block is a real, paid, protected placement.
 */
public final class TunnelBuilder extends PairAbility<TunnelBuilder.Config> {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");
  private static final Id COBBLED_DEEPSLATE = Id.minecraft("cobbled_deepslate");
  private Subscription bored = Subscription.NONE;

  public TunnelBuilder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_stairs"));
  }

  @Override
  protected void onRuntimeActivated() {
    bored.cancel();
    bored = Earthshaker.onBored(this::on);
  }

  @Override
  public void unregister() {
    bored.cancel();
    bored = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Math.max(1, getConfig().placementsPerBore), 1);
  }

  private void on(Earthshaker.Bore bore) {
    PlayerRef player = bore.player();
    if (getActiveLevel(player) <= 0 || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, bore.origin().location(), false, bore);
  }

  @Override
  public Outcome run(BlockUse use) {
    Earthshaker.Bore bore = context(Earthshaker.Bore.class);
    if (bore == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Id material = material(player, bore.broken());
    if (material == null) {
      return Outcome.MISSED;
    }
    Frame frame = Frame.of(bore);
    boolean stairs = use.level() >= getConfig().stairLevel && frame.sloped(getConfig().stairPitchDegrees);
    List<BlockRef> seal = use.level() >= getConfig().sealLevel ? frame.seal() : List.of();
    List<BlockRef> floor = frame.floor();
    ItemRef unit = items().create(material, 1);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick))
        .limit(Math.max(1, getConfig().placementsPerBore))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    BlockStateRef block = items().blockState(material);
    if (block == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> cells = new ArrayList<>();
    for (BlockRef cell : floor) {
      if (floorGap(cell)) {
        batch.place(cell, block, unit);
        cells.add(cell);
      }
    }
    for (BlockRef cell : seal) {
      if (open(cell)) {
        batch.place(cell, block, unit);
        cells.add(cell);
      }
    }
    if (stairs) {
      BlockStateRef stair = ArchitectSmartShape.stairFacing(stairOf(material), frame.travel(), frame.ascending());
      for (BlockRef cell : frame.bottomRow()) {
        if (cell.isAir() && stair != null) {
          batch.place(cell, stair, unit);
          cells.add(cell);
        }
      }
    }
    if (cells.isEmpty() && !lining(player, bore, frame, use.level())) {
      return Outcome.MISSED;
    }
    if (!cells.isEmpty()) {
      BuildBatches.startAfter(player, batch.onDone((BuildResult result) -> placed(player, result)).build());
    }
    return Outcome.QUIET;
  }

  /** Swaps natural stone of the walls (and the ceiling at the top level) for the off-hand block, as a second batch. */
  private boolean lining(PlayerRef player, Earthshaker.Bore bore, Frame frame, int level) {
    BlockStateRef lining = ArchitectBuilds.placedState(player.inventory().offHand());
    if (lining == null || level < getConfig().sealLevel) {
      return false;
    }
    ItemRef unit = player.inventory().offHand().copyWithAmount(1);
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick))
        .limit(Math.max(2, getConfig().liningPerBore * 2));
    int durability = Math.max(0, getConfig().durabilityPerSwap);
    boolean any = false;
    List<BlockRef> ring = new ArrayList<>(frame.walls());
    if (level >= getConfig().liningCeilingLevel) {
      ring.addAll(frame.ceiling());
    }
    for (BlockRef cell : ring) {
      if (Earthshaker.isStone(cell.type()) && !cell.type().equals(lining.type()) && !Mutations.farmed(cell)
          && canBlockBreak(player, cell.location())) {
        batch.breakWith(cell, durability, ItemKinds::isPickaxe);
        batch.place(cell, lining, unit);
        any = true;
      }
    }
    return any && BuildBatches.startAfter(player, batch.build());
  }

  private void placed(PlayerRef player, BuildResult result) {
    List<BlockRef> blocks = result.blocks();
    if (blocks.isEmpty() || !player.isOnline()) {
      return;
    }
    addStat(player, "pickaxe.architect.tunnel-builder.blocks", blocks.size());
    int shown = Math.min(blocks.size(), Math.max(1, getConfig().cuesPerBore));
    for (int index = 0; index < shown; index++) {
      BlockRef cell = blocks.get(index);
      boolean stair = cell.type().path().endsWith("_stairs");
      boolean first = index == 0;
      cue(cell.center(), new FxCue(PickaxesDeclarations.CUE_TUNNEL_BUILDER, FxArgs.builder()
              .id("block", cell.type()).flag("stair", stair).flag("first", first)
              .integer("index", index).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter fallback) -> {
            if (first) {
              fallback.sound(Sounds.BLOCK_STONE_PLACE, 0.6F, 0.9F);
            }
            fallback.particle(Particles.blockCrack(cell.state()), 3, 0D, 0D, 0D, 0.2D, 0D);
          });
    }
  }

  /** Cobbled deepslate when the bore cut mostly deepslate and the player carries it, else cobblestone; null with neither. */
  static @Nullable Id material(PlayerRef player, List<BlockRef> broken) {
    int deep = 0;
    for (BlockRef block : broken) {
      if (block.type().path().startsWith("deepslate")) {
        deep++;
      }
    }
    boolean deepFirst = deep * 2 > broken.size();
    List<Id> order = deepFirst ? List.of(COBBLED_DEEPSLATE, COBBLESTONE) : List.of(COBBLESTONE, COBBLED_DEEPSLATE);
    for (Id material : order) {
      if (carries(player, material)) {
        return material;
      }
    }
    return null;
  }

  private static boolean carries(PlayerRef player, Id material) {
    ArchitectSupplyLine supply = ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    return player.inventory().contains(material, 1) || (supply != null && supply.carried(player, items().create(material, 1)) > 0);
  }

  /** A floor cell that needs a block: fluid always, air or soft cover only with solid ground within the gap depth. */
  private boolean floorGap(BlockRef cell) {
    if (cell.isLiquid()) {
      return true;
    }
    if (!cell.isAir() && !cell.isReplaceable()) {
      return false;
    }
    for (int depth = 1; depth <= Math.max(1, getConfig().gapDepth); depth++) {
      BlockRef below = cell.relative(0, -depth, 0);
      if (below.isSolid() && !below.isLiquid()) {
        return true;
      }
    }
    return false;
  }

  private static boolean open(BlockRef cell) {
    return cell.isLiquid() || cell.isAir() || cell.isReplaceable();
  }

  private static Id stairOf(Id material) {
    return Id.minecraft(material.path() + "_stairs");
  }

  private static ItemOps items() {
    return AdaptApi.platform().host().items();
  }

  /** The 3D box one bore cut, with the travel direction and look it was cut along. */
  record Frame(WorldRef world, int minX, int minY, int minZ, int maxX, int maxY, int maxZ, BlockFace face,
               Vec3 direction) {
    static Frame of(Earthshaker.Bore bore) {
      BlockRef origin = bore.origin();
      int minX = origin.x();
      int minY = origin.y();
      int minZ = origin.z();
      int maxX = minX;
      int maxY = minY;
      int maxZ = minZ;
      for (BlockRef block : bore.broken()) {
        minX = Math.min(minX, block.x());
        minY = Math.min(minY, block.y());
        minZ = Math.min(minZ, block.z());
        maxX = Math.max(maxX, block.x());
        maxY = Math.max(maxY, block.y());
        maxZ = Math.max(maxZ, block.z());
      }
      return new Frame(origin.world(), minX, minY, minZ, maxX, maxY, maxZ, bore.face(), bore.direction());
    }

    boolean vertical() {
      return face == BlockFace.UP || face == BlockFace.DOWN;
    }

    /** The horizontal travel of a level bore; the look's heading for a shaft. */
    Vec3 travel() {
      if (!vertical()) {
        return new Vec3(face.dx(), 0D, face.dz());
      }
      return new Vec3(direction.x(), 0D, direction.z());
    }

    boolean ascending() {
      return direction.y() > 0D;
    }

    /** Whether the look is pitched at least {@code degrees} up or down on a level-facing bore. */
    boolean sloped(double degrees) {
      return !vertical() && Math.abs(Math.toDegrees(Math.asin(Math.max(-1D, Math.min(1D, direction.y()))))) >= degrees;
    }

    private BlockRef at(int x, int y, int z) {
      return world.blockAt(x, y, z);
    }

    List<BlockRef> floor() {
      List<BlockRef> cells = new ArrayList<>();
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          cells.add(at(x, minY - 1, z));
        }
      }
      return cells;
    }

    List<BlockRef> ceiling() {
      List<BlockRef> cells = new ArrayList<>();
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          cells.add(at(x, maxY + 1, z));
        }
      }
      return cells;
    }

    List<BlockRef> walls() {
      List<BlockRef> cells = new ArrayList<>();
      boolean alongX = vertical() || face.dz() != 0;
      boolean alongZ = vertical() || face.dx() != 0;
      for (int y = minY; y <= maxY; y++) {
        if (alongX) {
          for (int z = minZ; z <= maxZ; z++) {
            cells.add(at(minX - 1, y, z));
            cells.add(at(maxX + 1, y, z));
          }
        }
        if (alongZ) {
          for (int x = minX; x <= maxX; x++) {
            cells.add(at(x, y, minZ - 1));
            cells.add(at(x, y, maxZ + 1));
          }
        }
      }
      return cells;
    }

    /** The cells level 2 seals: the walls, then the ceiling. */
    List<BlockRef> seal() {
      List<BlockRef> cells = new ArrayList<>(walls());
      cells.addAll(ceiling());
      return cells;
    }

    /** The lowest row of the cut, where a sloped bore's stairs go. */
    List<BlockRef> bottomRow() {
      List<BlockRef> cells = new ArrayList<>();
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          cells.add(at(x, minY, z));
        }
      }
      return cells;
    }
  }

  @ConfigDescription("Every Earthshaker bore is finished with cobblestone from your inventory: floor gaps and fluid, wall and ceiling openings, and stairs on slopes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most blocks placed by one bore.", impact = "Higher values finish bigger caves around a bore.")
    int placementsPerBore = 16;
    @ConfigDoc(value = "Level from which wall and ceiling openings are sealed.", impact = "Lower values seal sooner.")
    int sealLevel = 2;
    @ConfigDoc(value = "Level from which a sloped bore gets stairs.", impact = "Lower values cut stairs sooner.")
    int stairLevel = 3;
    @ConfigDoc(value = "Look pitch in degrees from which a bore counts as sloped.", impact = "Lower values cut stairs on gentler slopes.")
    double stairPitchDegrees = 20D;
    @ConfigDoc(value = "Most blocks under a floor gap before it counts as a chasm and is left alone.", impact = "Higher values bridge deeper gaps.")
    int gapDepth = 3;
    @ConfigDoc(value = "Blocks placed per tick, before the server-wide cap.", impact = "Higher values finish each bore sooner.")
    int blocksPerTick = 16;
    @ConfigDoc(value = "Level from which the off-hand block also lines the ceiling.", impact = "Lower values line the ceiling sooner.")
    int liningCeilingLevel = 3;
    @ConfigDoc(value = "Most stone blocks swapped for the off-hand block per bore.", impact = "Higher values line more of the wall.")
    int liningPerBore = 9;
    @ConfigDoc(value = "Pickaxe durability lost per stone block swapped for the off-hand block.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerSwap = 1;
    @ConfigDoc(value = "Most placed blocks that get their own effect per bore.", impact = "Higher values draw more of a big bore.")
    int cuesPerBore = 16;
  }
}
