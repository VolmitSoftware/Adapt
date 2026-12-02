package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Excavation, first ability: an arrow that hits dirt, sand, gravel or clay breaks that block into your
 * inventory, and from level 2 some of its neighbours in the plane of the hit too, as Tunneler carves.
 */
public final class DiggingShot extends PairAbility<DiggingShot.Config> {
  private final Set<UUID> digging = ConcurrentHashMap.newKeySet();

  public DiggingShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().neighboursByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = ArrowShots.blockArcher(e, getConfig().projectiles);
    if (player == null || e.hitFace() == null || !ExcavationSoftFall.isSoftGround(e.hitBlock().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (!digging.contains(player.uuid())) {
      return;
    }
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      ItemRef stack = drop.item().copy();
      ArrowShots.flyHome(stack, drop.location(), player);
      e.items().remove(drop);
      drop.remove();
      for (ItemRef leftover : player.inventory().addItem(stack)) {
        player.world().dropItem(player.location().position(), leftover);
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    BlockRef hit = e.hitBlock();
    double range = byLevel(getConfig().rangeByLevel, use.level());
    if (!hit.world().uid().equals(player.world().uid()) || hit.center().distanceSquared(player.location()) > range * range) {
      return Outcome.MISSED;
    }
    List<BlockRef> blocks = new ArrayList<>();
    blocks.add(hit);
    List<BlockFace> plane = plane(e.hitFace());
    for (int i = 0; i < Math.min(plane.size(), byLevel(getConfig().neighboursByLevel, use.level())); i++) {
      BlockRef next = hit.relative(plane.get(i));
      if (ExcavationSoftFall.isSoftGround(next.type())) {
        blocks.add(next);
      }
    }
    int dug = 0;
    List<BlockRef> allowed = new ArrayList<>();
    for (BlockRef block : blocks) {
      if (canBlockBreak(player, block.location())) {
        allowed.add(block);
      }
    }
    BreakWaveSpec wave = new BreakWaveSpec(1, 2, (BlockRef block) -> {
      digging.add(player.uuid());
      try {
        BonusBreaks.breakBlock(player, block, 0);
      } finally {
        digging.remove(player.uuid());
      }
    }, null);
    if (!allowed.isEmpty() && BreakWavePort.current().available()
        && BreakWavePort.current().start(player, allowed, wave)) {
      return Outcome.INSTANT;
    }
    digging.add(player.uuid());
    try {
      for (BlockRef block : blocks) {
        if (canBlockBreak(player, block.location()) && BonusBreaks.breakBlock(player, block, 0)) {
          dug++;
        }
      }
    } finally {
      digging.remove(player.uuid());
    }
    if (dug <= 0) {
      return Outcome.MISSED;
    }
    int puffs = 4 + dug;
    cue(hit.center(), new FxCue(RangedPairCues.DIGGING_SHOT, FxArgs.builder().integer("dug", dug).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.POOF, puffs, 0.5D));
    return Outcome.INSTANT;
  }

  /** The four faces that lie in the plane of a hit on {@code face}. */
  private static List<BlockFace> plane(BlockFace face) {
    if (face == BlockFace.UP || face == BlockFace.DOWN) {
      return List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
    }
    if (face == BlockFace.NORTH || face == BlockFace.SOUTH) {
      return List.of(BlockFace.EAST, BlockFace.WEST, BlockFace.UP, BlockFace.DOWN);
    }
    return List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.UP, BlockFace.DOWN);
  }

  @ConfigDescription("An arrow that hits soft ground digs it out into your inventory, with neighbours from level 2.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Farthest a dug block may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values dig from farther.")
    double[] rangeByLevel = {24D, 32D, 40D};
    @ConfigDoc(value = "Neighbours dug with the hit block at levels 1, 2 and 3.", impact = "Higher values carve wider.")
    int[] neighboursByLevel = {0, 2, 4};

    public Config() {
      cooldownMillisByLevel = new long[]{1_000L, 500L, 250L};
    }
  }
}
