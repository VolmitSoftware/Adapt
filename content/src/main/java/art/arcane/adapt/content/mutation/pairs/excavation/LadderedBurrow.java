package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Excavation leading Architect, second ability: a Burrow shaft is lined with ladders from your inventory up one wall,
 * and at the top level a trapdoor from your inventory caps it.
 */
public final class LadderedBurrow extends PairAbility<LadderedBurrow.Config> {
  private static final int LADDER_TICKS = 2;
  private static final Id LADDER = Id.minecraft("ladder");
  private static final List<BlockFace> WALLS = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);

  public LadderedBurrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ladder"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().laddersByLevel, level), 1);
    statLore(v, level >= getConfig().trapdoorLevel ? "1" : "0", 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> fire(player, null, start.location(), false, shaft));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    PlayerRef player = use.player();
    if (shaft == null || shaft.depth() < 2 || !player.world().uid().equals(shaft.world())) {
      return Outcome.MISSED;
    }
    WorldRef world = player.world();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef trapdoor = use.level() >= getConfig().trapdoorLevel ? trapdoor(inventory) : null;
    int lineTop = trapdoor == null ? shaft.topY() : shaft.topY() - 1;
    BlockFace wall = wall(world, shaft, lineTop);
    int ladders = Math.min(byLevel(getConfig().laddersByLevel, use.level()), count(inventory, LADDER));
    int placed = 0;
    if (wall != null && ladders > 0) {
      BlockStateRef state = AdaptApi.platform().host().items().blockState(LADDER).with("facing", wall.opposite().name().toLowerCase(Locale.ROOT));
      for (int y = shaft.bottomY(); y <= lineTop && placed < ladders; y++) {
        BlockRef cell = world.blockAt(shaft.x(), y, shaft.z());
        if (!cell.isAir() || !cell.relative(wall).isSolid() || !canBlockPlace(player, cell.location())) {
          break;
        }
        if (ExcavationFidelity.waves()) {
          long delay = (long) (lineTop - y) * LADDER_TICKS;
          AdaptApi.scheduler().runAt(cell.location(), () -> {
            if (cell.isAir()) {
              cell.setState(state, false);
            } else {
              world.dropItemNaturally(cell.center().position(), AdaptApi.platform().host().items().create(LADDER));
            }
          }, Math.max(1L, delay));
        } else {
          cell.setState(state, false);
        }
        placed++;
      }
      inventory.removeItem(LADDER, placed);
    }
    boolean capped = trapdoor != null && cap(player, shaft.top(world), trapdoor);
    if (placed <= 0 && !capped) {
      return Outcome.MISSED;
    }
    fx(shaft.top(world).center(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .sound(Sounds.BLOCK_LADDER_STEP, 0.8F, 1F);
    return Outcome.INSTANT;
  }

  private boolean cap(PlayerRef player, BlockRef top, ItemRef trapdoor) {
    if (!top.isAir() || !canBlockPlace(player, top.location())) {
      return false;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(trapdoor.type()).with("half", "top")
        .with("open", "false");
    top.setState(state, false);
    player.inventory().removeItem(trapdoor.type(), 1);
    return true;
  }

  /** The first wall side that is solid beside the shaft's bottom cell. */
  private static @Nullable BlockFace wall(WorldRef world, Burrows.Shaft shaft, int lineTop) {
    BlockRef bottom = world.blockAt(shaft.x(), shaft.bottomY(), shaft.z());
    for (BlockFace face : WALLS) {
      if (bottom.relative(face).isSolid() && world.blockAt(shaft.x(), lineTop, shaft.z()).relative(face).isSolid()) {
        return face;
      }
    }
    for (BlockFace face : WALLS) {
      if (bottom.relative(face).isSolid()) {
        return face;
      }
    }
    return null;
  }

  private static @Nullable ItemRef trapdoor(PlayerInventoryRef inventory) {
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && item.type().isMinecraft() && item.type().path().endsWith("_trapdoor")
          && !item.type().path().equals("iron_trapdoor")) {
        return item;
      }
    }
    return null;
  }

  private static int count(PlayerInventoryRef inventory, Id type) {
    int count = 0;
    for (ItemRef item : inventory.contents()) {
      if (item != null && !item.isEmpty() && type.equals(item.type())) {
        count += item.amount();
      }
    }
    return count;
  }

  @ConfigDescription("Burrow shafts are lined with ladders from your inventory, and capped with a trapdoor at the top level.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most ladders placed up one shaft at levels 1, 2 and 3.", impact = "Higher values line deeper shafts all the way up.")
    int[] laddersByLevel = {4, 8, 12};
    @ConfigDoc(value = "Level from which a trapdoor from your inventory caps the shaft.", impact = "Lower values cap shafts sooner; above 3 turns the cap off.")
    int trapdoorLevel = 3;
  }
}
