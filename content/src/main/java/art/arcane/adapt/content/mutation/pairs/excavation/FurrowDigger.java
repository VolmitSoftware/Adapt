package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Herbalism, first ability: shovel digs in dirt and grass leave the floor below as farmland, a few
 * cells per swing. From level 2 they plant seeds from your inventory as Seed Sower does, and at level 3 the farmland
 * starts watered.
 */
public final class FurrowDigger extends PairAbility<FurrowDigger.Config> {
  private static final Map<Id, Id> SEEDS = Map.of(
      Id.minecraft("wheat_seeds"), Id.minecraft("wheat"),
      Id.minecraft("beetroot_seeds"), Id.minecraft("beetroots"),
      Id.minecraft("carrot"), Id.minecraft("carrots"),
      Id.minecraft("potato"), Id.minecraft("potatoes"));
  private static final long SWING_MILLIS = 50L;
  private final Map<UUID, Swing> swings = new ConcurrentHashMap<>();

  private record Swing(long at, int tilled) {
  }

  public FurrowDigger(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_hoe"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().cellsByLevel, level), 1);
    statLore(v, level >= getConfig().seedLevel ? "1" : "0", 2);
    statLore(v, level >= getConfig().wetLevel ? "1" : "0", 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || !ItemKinds.isShovel(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !Digging.is(e.block().type(), "dirt", "grass_block", "coarse_dirt", "rooted_dirt", "dirt_path")) {
      return;
    }
    BlockRef floor = e.block().relative(BlockFace.DOWN);
    if (Digging.is(floor.type(), "dirt", "grass_block", "coarse_dirt", "rooted_dirt", "dirt_path")) {
      fire(player, null, floor.location(), Mutations.farmed(floor), e.block());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef dug = context(BlockRef.class);
    PlayerRef player = use.player();
    if (dug == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Swing swing = swings.get(player.uuid());
    int tilled = swing != null && now - swing.at() <= SWING_MILLIS ? swing.tilled() : 0;
    if (tilled >= byLevel(getConfig().cellsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    swings.put(player.uuid(), new Swing(swing != null && tilled > 0 ? swing.at() : now, tilled + 1));
    BlockRef floor = dug.relative(BlockFace.DOWN);
    BlockStateRef farmland = AdaptApi.platform().host().items().blockState(Id.minecraft("farmland"))
        .with("moisture", use.level() >= getConfig().wetLevel ? "7" : "0");
    floor.setState(farmland, false);
    if (use.level() >= getConfig().seedLevel) {
      AdaptApi.scheduler().runAt(dug.location(), () -> {
        if (dug.isAir() && Digging.is(floor.type(), "farmland")) {
          plant(player, dug);
        }
      }, 1L);
    }
    return Outcome.INSTANT;
  }

  private void plant(PlayerRef player, BlockRef cell) {
    for (Map.Entry<Id, Id> seed : SEEDS.entrySet()) {
      if (player.inventory().removeItem(seed.getKey(), 1) > 0) {
        cell.setState(AdaptApi.platform().host().items().blockState(seed.getValue()), false);
        return;
      }
    }
  }

  @ConfigDescription("Shovel digs in dirt till the floor below, plant seeds from level 2 and water it at level 3.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Cells tilled per swing at levels 1, 2 and 3.", impact = "Higher values till more of a Tunneler plane.")
    int[] cellsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Level from which tilled cells are planted from your inventory.", impact = "Lower values plant sooner; above 3 turns it off.")
    int seedLevel = 2;
    @ConfigDoc(value = "Level from which the farmland starts watered.", impact = "Lower values water sooner; above 3 turns it off.")
    int wetLevel = 3;
  }
}
