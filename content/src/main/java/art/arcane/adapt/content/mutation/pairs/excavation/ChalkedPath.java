package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Excavation leading Architect, third ability: right-click the ground of one of your Chalk Line guides with a shovel
 * and the whole guide is pressed into path blocks at once, each costing shovel durability.
 */
public final class ChalkedPath extends PairAbility<ChalkedPath.Config> {
  private static final Id DIRT_PATH = Id.minecraft("dirt_path");

  public ChalkedPath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("dirt_path"));
    requires(ArchitectChalkLine.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || (e.hand() != null && e.hand() != Hand.MAIN_HAND)
        || player.isSneaking() || e.clickedBlock() == null || !ItemKinds.isShovel(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    List<Point> guide = guide(player);
    if (guide != null && onGuide(guide, e.clickedBlock())
        && fire(player, null, e.clickedBlock().location(), false, new Guide(guide))) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Guide guide = context(Guide.class);
    PlayerRef player = use.player();
    if (guide == null) {
      return Outcome.MISSED;
    }
    WorldRef world = player.world();
    int most = byLevel(getConfig().blocksByLevel, use.level());
    if (ExcavationFidelity.waves()) {
      return pressInOrder(player, world, guide, most);
    }
    int pressed = 0;
    for (Point point : guide.points()) {
      ItemRef shovel = player.inventory().mainHand();
      if (pressed >= most || !ItemKinds.isShovel(shovel) || !wear(player, shovel)) {
        break;
      }
      BlockRef cell = ground(world, point);
      if (cell == null || !canBlockPlace(player, cell.location())) {
        continue;
      }
      cell.setState(AdaptApi.platform().host().items().blockState(DIRT_PATH), false);
      pressed++;
    }
    if (pressed <= 0) {
      return Outcome.MISSED;
    }
    fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_SHOVEL_FLATTEN, 1F, 0.9F);
    return Outcome.INSTANT;
  }

  /** Presses the guide cell by cell in guide order, each cell flattening with its own shovel sound. */
  private Outcome pressInOrder(PlayerRef player, WorldRef world, Guide guide, int most) {
    List<BlockRef> cells = new ArrayList<>();
    for (Point point : guide.points()) {
      ItemRef shovel = player.inventory().mainHand();
      if (cells.size() >= most || !ItemKinds.isShovel(shovel)) {
        break;
      }
      BlockRef cell = ground(world, point);
      if (cell != null && canBlockPlace(player, cell.location()) && !cells.contains(cell) && wear(player, shovel)) {
        cells.add(cell);
      }
    }
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    BlockStateRef path = AdaptApi.platform().host().items().blockState(DIRT_PATH);
    boolean started = ExcavationFidelity.breakWave(player, cells, 1, 2, (BlockRef cell) -> {
      cell.setState(path, false);
      fx(cell.location().add(0.5D, 1.0D, 0.5D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
          .sound(Sounds.ITEM_SHOVEL_FLATTEN, 0.8F, 0.85F + ThreadLocalRandom.current().nextFloat() * 0.2F);
    }, null);
    if (!started) {
      for (BlockRef cell : cells) {
        cell.setState(path, false);
      }
      fx(player.location(), FxPriority.TRANSITION, FxKind.AESTHETIC, player).sound(Sounds.ITEM_SHOVEL_FLATTEN, 1F, 0.9F);
    }
    return Outcome.INSTANT;
  }

  private static List<Point> guide(PlayerRef player) {
    WandData wand = ArchitectChalkLine.plannedWand(player);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    return wand == null || chalk == null ? null : ArchitectChalkFill.path(wand.mode(), wand.plan(), chalk.arcRadiusLimit());
  }

  private static boolean onGuide(List<Point> guide, BlockRef clicked) {
    for (Point point : guide) {
      if (point.x() == clicked.x() && point.z() == clicked.z() && Math.abs(point.y() - clicked.y()) <= 1) {
        return true;
      }
    }
    return false;
  }

  /** Grass or dirt at the guide point, or just under it, with air above; null when there is none. */
  private static BlockRef ground(WorldRef world, Point point) {
    for (int dy = 0; dy >= -1; dy--) {
      BlockRef cell = world.blockAt(point.x(), point.y() + dy, point.z());
      if (Digging.is(cell.type(), "grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium")
          && cell.relative(0, 1, 0).isAir()) {
        return cell;
      }
    }
    return null;
  }

  private boolean wear(PlayerRef player, ItemRef shovel) {
    if (shovel.isUnbreakable()) {
      return true;
    }
    int max = AdaptApi.platform().host().items().maxDurability(shovel.type());
    int next = shovel.damage() + getConfig().durabilityPerBlock;
    if (max > 0 && next >= max) {
      return false;
    }
    shovel.setDamage(next);
    player.inventory().setMainHand(shovel);
    return true;
  }

  private record Guide(List<Point> points) {
  }

  @ConfigDescription("Right-clicking a chalk guide with a shovel presses the whole guide into path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most path blocks one press makes at levels 1, 2 and 3.", impact = "Higher values press longer guides.")
    int[] blocksByLevel = {16, 32, 64};
    @ConfigDoc(value = "Shovel durability per path block.", impact = "Higher values wear the shovel faster.")
    int durabilityPerBlock = 1;
  }
}
