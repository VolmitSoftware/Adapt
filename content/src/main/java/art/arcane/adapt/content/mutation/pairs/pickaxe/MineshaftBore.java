package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeBore;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pickaxes leading Axes, second ability: Tunnel Bore clears an old mineshaft's planks and fences, then its rails and
 * cobwebs, as it bores, with the wood sent to your inventory. Chests are always left standing.
 */
public final class MineshaftBore extends PairAbility<MineshaftBore.Config> {
  private static final Set<Id> CHESTS = Set.of(Id.minecraft("chest"), Id.minecraft("trapped_chest"), Id.minecraft("barrel"));
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final Rgb CHEST_OUTLINE = new Rgb(200, 150, 70);
  private static final int CHEST_OUTLINE_TICKS = 200;
  private static final Set<Id> RAILS_AND_WEBS = Set.of(Id.minecraft("rail"), Id.minecraft("powered_rail"),
      Id.minecraft("detector_rail"), Id.minecraft("activator_rail"), Id.minecraft("cobweb"));

  public MineshaftBore(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_fence"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, 2 + (level >= getConfig().railsLevel ? RAILS_AND_WEBS.size() : 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (BonusBreaks.isActive(player) || !stance(player) || getActiveLevel(player) <= 0
        || !ItemKinds.isPickaxe(player.inventory().mainHand())
        || PickaxeSignals.active(PickaxeSignals.TUNNEL_BORE, player) == null) {
      return;
    }
    Id type = e.block().type();
    if (!PickaxeSignals.boreStone(type) && !wood(type)) {
      return;
    }
    fire(player, null, e.block().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    if (use.at() == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    int boreLevel = PickaxeSignals.level(PickaxeSignals.TUNNEL_BORE, player);
    BlockRef origin = player.world().blockAt(use.at());
    Predicate<Id> clears = (Id type) -> wood(type) || (level >= getConfig().railsLevel && RAILS_AND_WEBS.contains(type));
    List<BlockRef> cells = PickaxeBore.plane(this, player, origin, boreLevel >= 2 ? 3 : 1, boreLevel >= 3 ? 3 : 2, clears);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      SoftVeins.harvest(player, cells, clears);
      outlineChests(player, cells);
    }, 1);
    return Outcome.INSTANT;
  }

  /** Planks and fences of any wood. */
  static boolean wood(Id type) {
    String path = type.path();
    return type.isMinecraft() && (path.endsWith("_planks") || (path.endsWith("_fence") && !path.startsWith("nether_brick")));
  }

  /** Chests the bore left standing beside its cells get an outline for the player who bored past them. */
  private void outlineChests(PlayerRef player, List<BlockRef> cells) {
    Set<Long> seen = new HashSet<>();
    for (BlockRef cell : cells) {
      for (BlockFace face : SIDES) {
        BlockRef side = cell.relative(face);
        if (CHESTS.contains(side.type()) && seen.add(side.pos().asLong())) {
          PickaxeQuarrySense.showOre(this, player, side.location(), side.type(), CHEST_OUTLINE, CHEST_OUTLINE_TICKS);
        }
      }
    }
  }

  @ConfigDescription("Tunnel Bore clears mineshaft planks, fences, rails and cobwebs, sending the wood to you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which rails and cobwebs are cleared too.", impact = "Lower values clear more of a mineshaft sooner.")
    int railsLevel = 2;
  }

  private static boolean stance(PlayerRef player) {
    return BindingRoute.vanilla(player, PickaxesDeclarations.Bindings.MINING_STANCE) ? player.isSneaking() : BindingRoute.down(player, PickaxesDeclarations.Bindings.MINING_STANCE);
  }
}
