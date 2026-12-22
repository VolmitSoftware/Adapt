package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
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
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.architect.WandFace;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Ranged leading Architect, second ability: a standing bow shot with a full block in the off hand carries Builder's
 * Wand to the struck face, adding one layer of that block over the face blocks that match the one hit, at range.
 */
public final class LongTrowel extends PairAbility<LongTrowel.Config> {
  private static final ProjectileMemo<ItemRef> SHOTS = ProjectileMemo.create();

  public LongTrowel(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().areaByLevel, level), 1);
    statLore(v, byLevel(getConfig().rangeByLevel, level), 2);
    statLore(v, Format.duration(cooldownMillis(level), 2), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || player.isSneaking() || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef off = player.inventory().offHand();
    if (ArchitectPlacement.placeable(off)) {
      SHOTS.set(ArrowShots.arrow(e), off.copyWithAmount(1));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (e.isCancelled() || e.hitBlock() == null || e.hitFace() == null) {
      return;
    }
    ItemRef unit = SHOTS.get(e.projectile());
    if (unit == null) {
      return;
    }
    SHOTS.remove(e.projectile());
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, new Strike(e.projectile(), e.hitBlock(), e.hitFace(), unit));
  }

  @Override
  public Outcome run(BlockUse use) {
    Strike strike = context(Strike.class);
    if (strike == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    Loc hit = strike.block.center();
    if (!player.world().equals(hit.world()) || player.location().distanceSquared(hit) > range * range) {
      return Outcome.MISSED;
    }
    BlockStateRef state = ArchitectBuilds.placedState(strike.unit);
    List<BlockRef> spots = spots(strike.block, strike.face, byLevel(getConfig().areaByLevel, use.level()));
    if (state == null || spots.isEmpty() || !canBlockPlace(player, spots.getFirst().location())) {
      return Outcome.MISSED;
    }
    if (ArrowShots.movable(strike.arrow)) {
      strike.arrow.remove();
    }
    BuildBatch.Builder batch = BuildBatch.of(this, player).pace(Math.max(1, getConfig().blocksPerTick))
        .payFrom(new ArchitectSupplyPayment(player, ArchitectBuilds.find(ArchitectSupplyLine.ID, ArchitectSupplyLine.class)));
    for (BlockRef spot : spots) {
      batch.place(spot, state, strike.unit);
    }
    BuildBatches.startAfter(player, batch.onDone((BuildResult result) -> {
      if (result.placed() > 0) {
        addStat(player, "ranged.long-trowel.blocks", result.placed());
      }
    }).build());
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    BlockFace face = strike.face;
    Vec3 normal = new Vec3(face.dx(), face.dy(), face.dz());
    Loc onFace = hit.add(normal.multiply(0.51D));
    Loc bow = FxAnchors.hand(player, Hand.MAIN_HAND);
    cue(onFace, new FxCue(RangedPairCues.LONG_TROWEL, FxArgs.builder().vector("normal", normal)
            .vector("bow", bow.position()).id("block", state.type()).integer("blocks", spots.size())
            .integer("reach", reach(spots.size())).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .line(Particles.dust(SkillMaterial.RANGED_FLETCHING, 0.4F), bow.x(), bow.y(), bow.z(), 12)
            .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.8F), 8, 0D, 0D, 0D, 0.6D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  /**
   * The open spots one layer out from {@code face} of the blocks in that face's plane that match the struck block,
   * nearest the struck block first, at most {@code area}.
   */
  static List<BlockRef> spots(BlockRef struck, BlockFace face, int area) {
    List<BlockRef> spots = new ArrayList<>();
    if (area <= 0 || !AdaptApi.platform().host().items().isOccluding(struck.type())) {
      return spots;
    }
    List<BlockRef> sources = new ArrayList<>(WandFace.around(struck, face, reach(area), Integer.MAX_VALUE,
        WandFace.sameType(struck.type())));
    sources.sort(Comparator.comparingInt((BlockRef source) -> Math.max(Math.abs(source.x() - struck.x()),
            Math.max(Math.abs(source.y() - struck.y()), Math.abs(source.z() - struck.z()))))
        .thenComparingInt((BlockRef source) -> Math.abs(source.x() - struck.x()) + Math.abs(source.y() - struck.y())
            + Math.abs(source.z() - struck.z())));
    for (BlockRef source : sources) {
      if (spots.size() >= area) {
        break;
      }
      BlockRef spot = source.relative(face);
      if (spot.isAir() || spot.isReplaceable()) {
        spots.add(spot);
      }
    }
    return spots;
  }

  /** How far across the face a square of {@code area} cells reaches from its center. */
  static int reach(int area) {
    return Math.max(0, (int) Math.ceil((Math.sqrt(Math.max(1, area)) - 1D) / 2D));
  }

  private record Strike(ProjectileRef arrow, BlockRef block, BlockFace face, ItemRef unit) {
  }

  @ConfigDescription("A bow shot with a block in the off hand adds a Builder's Wand layer of that block to the face it strikes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS);
    @ConfigDoc(value = "Most blocks one shot adds to the struck face at levels 1, 2 and 3.", impact = "Higher values cover more of the face per shot.")
    int[] areaByLevel = {9, 16, 25};
    @ConfigDoc(value = "Farthest a struck face may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values build farther away.")
    int[] rangeByLevel = {32, 40, 48};
    @ConfigDoc(value = "Blocks laid per tick, before the server-wide buildBlocksPerTick cap.", impact = "Higher values lay the layer faster.")
    int blocksPerTick = 8;

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 750L, 500L};
    }
  }
}
