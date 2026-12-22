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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildResult;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PlayerPlacements;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Seaborne leading Architect, third ability: a Builder's Wand plan laid on water drives a pile of the wand's block from
 * each spot down to the seabed. The wand asks this ability for the cells under each spot as it plans, so the preview
 * shows the piles and the wand's own batch lays and pays for them.
 */
public final class PierDriver extends PairAbility<PierDriver.Config> {
  private static final Id KEY = Id.adapt("seaborne/pier_driver");
  private static final Id WATER = Id.minecraft("water");
  /** Plans the wand asks for come one viewport refresh apart; asks closer together than this belong to one plan. */
  private static final long PLAN_GAP_MILLIS = 50L;
  private static final int PLACEMENT_RECORDS = 4096;

  private final PlayerPlacements placed = new PlayerPlacements("seaborne-architect-pier-driver", PLACEMENT_RECORDS);
  private final Map<UUID, Tally> tallies = playerState();
  private Subscription plans;
  private Subscription batches;

  /** The piles planned in the wand's current plan: their spots and every cell they cover. */
  private static final class Tally {
    long at;
    final Set<BlockPos> spots = new HashSet<>();
    final Set<BlockPos> cells = new HashSet<>();
  }

  /** The cells one wand batch laid that belong to piles. */
  private record Driven(List<BlockRef> blocks) {
  }

  public PierDriver(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
    requires(ArchitectPlacement.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    plans = ArchitectPlacement.extendPlan(KEY, this::pile);
    batches = BuildBatches.onPlaced(this::laid);
  }

  @Override
  public void unregister() {
    if (plans != null) {
      plans.cancel();
    }
    if (batches != null) {
      batches.cancel();
    }
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, piles(level), 1);
    statLore(v, depth(level), 2);
  }

  int piles(int level) {
    return byLevel(getConfig().pilesByLevel, level);
  }

  int depth(int level) {
    return byLevel(getConfig().depthByLevel, level);
  }

  /**
   * The cells under one wand spot on water, from just below the spot down to the first block that is not water, so
   * spot and cells make a pile of at most the level's depth. A cell the player may not build in ends the pile there.
   */
  List<BlockRef> pile(PlayerRef player, BlockRef cell, BlockFace face) {
    int level = getActiveLevel(player);
    BlockRef spot = cell.relative(face);
    if (level <= 0 || face != BlockFace.UP || !WATER.equals(spot.type())) {
      return List.of();
    }
    Tally tally = tally(player, spot.pos());
    if (tally.spots.size() >= piles(level)) {
      return List.of();
    }
    List<BlockRef> pile = new ArrayList<>();
    int most = depth(level) - 1;
    int floor = cell.world().minHeight();
    for (BlockRef below = cell; pile.size() < most && below.y() >= floor && WATER.equals(below.type());
         below = below.relative(BlockFace.DOWN)) {
      if (!canBlockPlace(player, below.location())) {
        break;
      }
      pile.add(below);
    }
    if (pile.isEmpty()) {
      return pile;
    }
    tally.spots.add(spot.pos());
    tally.cells.add(spot.pos());
    for (BlockRef block : pile) {
      tally.cells.add(block.pos());
    }
    return pile;
  }

  /** The player's tally for the plan being asked about; a repeated spot or a pause starts a new plan. */
  private Tally tally(PlayerRef player, BlockPos spot) {
    long now = System.currentTimeMillis();
    Tally tally = tallies.get(player.uuid());
    if (tally == null || now - tally.at > PLAN_GAP_MILLIS || tally.spots.contains(spot)) {
      tally = new Tally();
      tallies.put(player.uuid(), tally);
    }
    tally.at = now;
    return tally;
  }

  /** A wand batch ended: the pile cells it laid are recorded as the player's and the piles rise. */
  private void laid(BuildBatch batch, BuildResult result) {
    if (!ArchitectPlacement.ID.equals(batch.owner().getId())) {
      return;
    }
    PlayerRef player = batch.player();
    Tally tally = tallies.remove(player.uuid());
    if (tally == null || tally.cells.isEmpty()) {
      return;
    }
    List<BlockRef> blocks = new ArrayList<>();
    for (BlockRef block : result.blocks()) {
      if (tally.cells.contains(block.pos()) && block.world().equals(player.world())) {
        placed.record(player, block);
        blocks.add(block);
      }
    }
    if (!blocks.isEmpty()) {
      fire(player, null, blocks.getFirst().center(), false, new Driven(blocks));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Driven driven = context(Driven.class);
    if (driven == null) {
      return Outcome.MISSED;
    }
    Map<Long, BlockRef[]> piles = new LinkedHashMap<>();
    for (BlockRef block : driven.blocks()) {
      long column = ((long) block.x() << 32) ^ (block.z() & 0xFFFFFFFFL);
      BlockRef[] ends = piles.computeIfAbsent(column, (Long ignored) -> new BlockRef[]{block, block});
      ends[0] = block.y() < ends[0].y() ? block : ends[0];
      ends[1] = block.y() > ends[1].y() ? block : ends[1];
    }
    int shown = 0;
    for (BlockRef[] ends : piles.values()) {
      show(use.player(), ends[0], ends[1].y() - ends[0].y() + 1, shown < Signature.ACCENT_CAP, shown == 0);
      shown++;
    }
    return Outcome.QUIET;
  }

  /** A pile rising from the seabed: a bubble burst where it lands and its shell climbing to the surface. */
  private void show(PlayerRef player, BlockRef bottom, int height, boolean accent, boolean lead) {
    cue(bottom.center().add(0D, -0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.PIER_DRIVER, FxArgs.builder()
            .integer("height", height).id("block", bottom.type()).flag("lead", lead).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          if (accent) {
            fallback.particle(Particles.BUBBLE, 8, 0D, 0.2D, 0D, 0.4D, 0.05D)
                .column(Particles.BUBBLE, Math.min(height, getConfig().bubbleColumnCap), height);
          }
          if (lead) {
            fallback.sound(Id.minecraft("block.stone.place"), 0.6F, 0.6F);
          }
        });
  }

  @ConfigDescription("Builder's Wand placements aimed at water drive a pile of your block from each spot of the plan down to the seabed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most piles one wand placement drives at levels 1, 2 and 3.", impact = "Higher values drive more piles at once.")
    int[] pilesByLevel = {4, 9, 16};
    @ConfigDoc(value = "Tallest pile in blocks, surface spot included, at levels 1, 2 and 3.", impact = "Higher values reach deeper seabeds.")
    int[] depthByLevel = {24, 40, 64};
    @ConfigDoc(value = "Most bubbles drawn up a pile in the plain look.", impact = "Higher values draw denser bubble columns.")
    int bubbleColumnCap = 12;
  }
}
