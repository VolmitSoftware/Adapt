package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.api.world.BreakWavePort;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Pickaxes leading Architect, second ability: sneak-mining stone on a chalk guide bores along the guide. */
public final class ChalkedBore extends PairAbility<ChalkedBore.Config> {
  private static final Rgb CHALK = new Rgb(235, 235, 225);
  private static final int GUIDE_TICKS = 60;
  public ChalkedBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("white_dye"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, getConfig().durabilityPerBlock, 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    BlockRef origin = e.block();
    if (BonusBreaks.isActive(player) || !stance(player) || !PickaxeSignals.boreStone(origin.type())
        || !ItemKinds.isPickaxe(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !PickaxeSignals.anyActive(player, PickaxeSignals.TUNNEL_BORE, PickaxeSignals.EARTHSHAKER)) {
      return;
    }
    fire(player, null, origin.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    ArchitectChalkLine chalk = PairAbility.owned(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    if (chalk == null || !chalk.isEnabled() || use.at() == null) {
      return Outcome.MISSED;
    }
    ChalkWandItem.WandData wand = ArchitectChalkLine.plannedWand(player);
    if (wand == null) {
      return Outcome.MISSED;
    }
    Set<Long> guide = new HashSet<>();
    for (ChalkWandItem.Point point : chalk.guide(player, wand)) {
      guide.add(key(point.x(), point.y(), point.z()));
    }
    BlockRef origin = player.world().blockAt(use.at());
    if (!guide.contains(key(origin.x(), origin.y(), origin.z()))) {
      return Outcome.MISSED;
    }
    List<BlockRef> path = follow(player.world(), origin, guide, byLevel(getConfig().blocksByLevel, use.level()));
    if (path.isEmpty()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> bore(player, path), 1);
    return Outcome.INSTANT;
  }

  /** The guide cells joined to {@code origin}, nearest first, up to {@code limit}; the origin is left out. */
  static List<BlockRef> follow(WorldRef world, BlockRef origin, Set<Long> guide, int limit) {
    List<BlockRef> path = new ArrayList<>(limit);
    Set<Long> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    queue.add(origin);
    seen.add(key(origin.x(), origin.y(), origin.z()));
    while (!queue.isEmpty() && path.size() < limit) {
      BlockRef current = queue.poll();
      for (int x = -1; x <= 1; x++) {
        for (int y = -1; y <= 1; y++) {
          for (int z = -1; z <= 1; z++) {
            long next = key(current.x() + x, current.y() + y, current.z() + z);
            if (guide.contains(next) && seen.add(next)) {
              BlockRef cell = world.blockAt(current.x() + x, current.y() + y, current.z() + z);
              queue.add(cell);
              if (path.size() < limit && PickaxeSignals.boreStone(cell.type())) {
                path.add(cell);
              }
            }
          }
        }
      }
    }
    return path;
  }

  private boolean wave(PlayerRef player, List<BlockRef> path, int durability) {
    MarkPort marks = MarkPort.current();
    if (marks.renders(player)) {
      MarkStyle chalk = MarkStyle.outline(CHALK).seenThroughWalls();
      for (int index = 1; index < path.size(); index++) {
        marks.line(getId().toString(), "guide-" + index, player, path.get(index - 1).center(), path.get(index).center(),
            chalk, GUIDE_TICKS);
      }
    }
    return AxeFidelity.wave(player, path, Math.max(4, path.size()), (BlockRef cell) -> {
      if (!player.isOnline() || !ItemKinds.isPickaxe(player.inventory().mainHand())
          || !BonusBreaks.canCharge(player.inventory().mainHand(), durability)) {
        return;
      }
      if (PickaxeSignals.boreStone(cell.type()) && !Mutations.farmed(cell) && canBlockBreak(player, cell.location())) {
        BonusBreaks.breakBlock(player, cell, durability);
      }
    }, () -> marks.clearViewer(getId().toString(), player.uuid()));
  }

  private void bore(PlayerRef player, List<BlockRef> path) {
    int durability = Math.max(0, getConfig().durabilityPerBlock);
    if (BreakWavePort.current().available() && wave(player, path, durability)) {
      return;
    }
    for (BlockRef cell : path) {
      if (!player.isOnline() || !ItemKinds.isPickaxe(player.inventory().mainHand())
          || !BonusBreaks.canCharge(player.inventory().mainHand(), durability)) {
        return;
      }
      if (!PickaxeSignals.boreStone(cell.type()) || Mutations.farmed(cell) || !canBlockBreak(player, cell.location())) {
        continue;
      }
      fx(cell.center(), FxPriority.TRAIL, FxKind.AESTHETIC, player)
          .particle(Particles.blockCrack(cell.state()), 3, 0, 0, 0, 0.2D, 0.0D);
      BonusBreaks.breakBlock(player, cell, durability);
    }
  }

  private static long key(int x, int y, int z) {
    return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
  }

  @ConfigDescription("Sneak-mining stone on your chalk guide bores along the guide.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Guide blocks bored by one swing at levels 1, 2 and 3.", impact = "Higher values cut longer passages per swing.")
    int[] blocksByLevel = {4, 8, 12};
    @ConfigDoc(value = "Pickaxe durability spent per guide block bored.", impact = "Higher values wear the pickaxe faster.")
    int durabilityPerBlock = 1;
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
