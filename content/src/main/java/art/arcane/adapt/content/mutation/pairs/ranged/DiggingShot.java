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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.api.world.BreakWaveSpec;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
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
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Excavation, first ability: an arrow that hits soft ground digs the whole 3 by 3 plane around the hit,
 * laid across the face it struck, as Landshaper does. The blocks fly to the archer, and Gravekeeper rolls its finds for
 * each natural block as if it had been dug by shovel.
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
    statLore(v, Format.duration(cooldownMillis(level), 2), 2);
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
    List<BlockRef> allowed = new ArrayList<>();
    for (int[] offset : plane(e.hitFace())) {
      BlockRef block = hit.relative(offset[0], offset[1], offset[2]);
      if (ExcavationSoftFall.isSoftGround(block.type()) && canBlockBreak(player, block.location())) {
        allowed.add(block);
      }
    }
    if (allowed.isEmpty()) {
      return Outcome.MISSED;
    }
    Gravekeeper gravekeeper = PairAbility.owned(Gravekeeper.ID, Gravekeeper.class);
    BreakWaveSpec wave = new BreakWaveSpec(1, 2, (BlockRef block) -> dig(player, gravekeeper, block), null);
    int dug = 0;
    boolean waved = BreakWavePort.current().available() && BreakWavePort.current().start(player, allowed, wave);
    if (!waved) {
      for (BlockRef block : allowed) {
        if (dig(player, gravekeeper, block)) {
          dug++;
        }
      }
      if (dug <= 0) {
        return Outcome.MISSED;
      }
    }
    Id ground = hit.type();
    BlockFace face = e.hitFace();
    cue(hit.center(), new FxCue(RangedPairCues.DIGGING_SHOT, FxArgs.builder().id("block", ground)
            .vector("normal", new Vec3(face.dx(), face.dy(), face.dz())).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.particle(Particles.blockCrack(hit.state()), 14, 0.9D, 0.9D, 0.9D, 0.05D, 0.05D)
            .sound(Sounds.ITEM_SHOVEL_FLATTEN, 0.8F, 1.0F));
    addStat(player, "ranged-excavation.digging-shot.blocks", waved ? allowed.size() : dug);
    return Outcome.INSTANT;
  }

  /** Breaks one block of the plane into the archer's inventory, rolling Gravekeeper's find for it first. */
  private boolean dig(PlayerRef player, @Nullable Gravekeeper gravekeeper, BlockRef block) {
    if (!player.isOnline() || !ExcavationSoftFall.isSoftGround(block.type()) || !canBlockBreak(player, block.location())) {
      return false;
    }
    if (gravekeeper != null) {
      gravekeeper.rollFind(player, block, block.center());
    }
    digging.add(player.uuid());
    try {
      return BonusBreaks.breakBlock(player, block, 0);
    } finally {
      digging.remove(player.uuid());
    }
  }

  /** The nine {dx, dy, dz} offsets of the plane across {@code face}, the struck block first. */
  private static List<int[]> plane(BlockFace face) {
    List<int[]> cells = new ArrayList<>(9);
    cells.add(new int[]{0, 0, 0});
    for (int a = -1; a <= 1; a++) {
      for (int b = -1; b <= 1; b++) {
        if (a == 0 && b == 0) {
          continue;
        }
        if (face == BlockFace.UP || face == BlockFace.DOWN) {
          cells.add(new int[]{a, 0, b});
        } else if (face == BlockFace.NORTH || face == BlockFace.SOUTH) {
          cells.add(new int[]{a, b, 0});
        } else {
          cells.add(new int[]{0, b, a});
        }
      }
    }
    return cells;
  }

  @ConfigDescription("An arrow that hits soft ground digs the 3 by 3 plane around it into your inventory, with Gravekeeper's finds rolled.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Farthest a dug block may be from you, in blocks, at levels 1, 2 and 3.", impact = "Higher values dig from farther.")
    double[] rangeByLevel = {32D, 40D, 48D};

    public Config() {
      cooldownMillisByLevel = new long[]{500L, 350L, 250L};
    }
  }
}
