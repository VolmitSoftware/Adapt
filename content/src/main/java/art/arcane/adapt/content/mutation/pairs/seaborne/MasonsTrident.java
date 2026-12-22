package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Seaborne leading Architect, second ability: a thrown trident that strikes a block face with a building block in the
 * thrower's off hand lays a square of that block on the face, the way the Builder's Wand lays a face, paid from the
 * inventory and Supply Line. Cells holding any creature are left open.
 */
public final class MasonsTrident extends PairAbility<MasonsTrident.Config> {
  private static final Id WATER = Id.minecraft("water");
  private static final int PLACEMENT_RECORDS = 1024;
  /** How far past a cell an entity's position can lie while its body still reaches into the cell. */
  private static final double OCCUPANT_REACH = 3D;

  private final PlayerPlacements placed = new PlayerPlacements("seaborne-architect-masons-trident", PLACEMENT_RECORDS);

  /** Where the trident struck, with the block the off hand gives. */
  private record Strike(BlockRef hit, BlockFace face, UUID trident, ItemRef unit, BlockStateRef state) {
  }

  public MasonsTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("prismarine_bricks"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int side = side(level);
    statLore(v, side + "x" + side, 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  int side(int level) {
    return byLevel(getConfig().sideByLevel, level);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.projectile());
    BlockRef hit = e.hitBlock();
    BlockFace face = e.hitFace();
    if (player == null || hit == null || face == null || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef off = player.inventory().offHand();
    BlockStateRef state = ArchitectBuilds.placedState(off);
    if (state == null || !shaped(off)) {
      return;
    }
    fire(player, null, hit.relative(face).center(), false,
        new Strike(hit, face, e.projectile().uuid(), off.copyWithAmount(1), state));
  }

  /** Full blocks, slabs and stairs. */
  private static boolean shaped(ItemRef item) {
    String path = item.type().path();
    return ArchitectPlacement.placeable(item) || path.endsWith("_slab") || path.endsWith("_stairs");
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    List<BlockRef> cells = cells(player, strike, side(use.level()));
    if (cells.isEmpty() || BuildBatches.isRunning(player)) {
      return Outcome.MISSED;
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)))
        .onDone((BuildResult result) -> {
          for (BlockRef block : result.blocks()) {
            placed.record(player, block);
          }
        });
    for (BlockRef cell : cells) {
      batch.place(cell, strike.state(), strike.unit());
    }
    if (!BuildBatches.start(batch.build())) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    show(player, strike, cells.size(), side(use.level()));
    return Outcome.QUIET;
  }

  /**
   * The open or water cells of a {@code side} by {@code side} square in front of the struck face, centred on the cell
   * the trident struck from, each backed by a solid block as a wand face is, nearest the centre first. Cells holding an
   * entity other than the trident, or that the player may not build in, are left out.
   */
  List<BlockRef> cells(PlayerRef player, Strike strike, int side) {
    BlockRef center = strike.hit().relative(strike.face());
    BlockFace u = strike.face().dy() != 0 ? BlockFace.EAST : strike.face().dx() != 0 ? BlockFace.SOUTH : BlockFace.EAST;
    BlockFace v = strike.face().dy() != 0 ? BlockFace.SOUTH : BlockFace.UP;
    int low = -((side - 1) / 2);
    int high = side / 2;
    List<BlockRef> cells = new ArrayList<>();
    for (int a = low; a <= high; a++) {
      for (int b = low; b <= high; b++) {
        BlockRef cell = center.relative(u.dx() * a + v.dx() * b, u.dy() * a + v.dy() * b, u.dz() * a + v.dz() * b);
        BlockRef backing = cell.relative(strike.face().opposite());
        if ((cell.isAir() || WATER.equals(cell.type())) && !backing.isAir() && !backing.isLiquid()
            && !occupied(cell, strike.trident()) && canBlockPlace(player, cell.location())) {
          cells.add(cell);
        }
      }
    }
    cells.sort(Comparator.comparingInt((BlockRef cell) -> Math.abs(cell.x() - center.x()) + Math.abs(cell.y() - center.y())
        + Math.abs(cell.z() - center.z())));
    return cells;
  }

  private static boolean occupied(BlockRef cell, UUID trident) {
    Box box = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
    return !cell.world().entitiesIn(box.expand(OCCUPANT_REACH), (EntityRef entity) -> !entity.uuid().equals(trident)
        && entity.boundingBox().overlaps(box)).isEmpty();
  }

  /** A wet stone-dust splash on the struck face, then the square's blocks rise out of it nearest first. */
  private void show(PlayerRef player, Strike strike, int laid, int side) {
    BlockFace face = strike.face();
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    cue(strike.hit().center().add(normal.multiply(0.5D)), new FxCue(SeaborneDeclarations.Cues.MASONS_TRIDENT,
            FxArgs.builder().vector("normal", normal).id("block", strike.state().type()).integer("laid", laid)
                .integer("side", side).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.SPLASH, 8, 0D, 0D, 0D, 0.4D, 0.1D)
            .particle(Particles.blockCrack(strike.state()), 10, 0D, 0D, 0D, 0.5D, 0.1D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 0.9F));
  }

  @ConfigDescription("A thrown trident that strikes a block face with a building block in your off hand lays a square of that block on the face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Side of the square laid on the face, in blocks, at levels 1, 2 and 3.", impact = "Higher values lay bigger squares.")
    int[] sideByLevel = {3, 4, 5};
    @ConfigDoc(value = "Blocks laid per tick, before the server-wide buildBlocksPerTick cap.", impact = "Higher values lay the square faster.")
    int blocksPerTick = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 1_500L, 1_000L};
    }
  }
}
