package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemOps;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Discovery leading Architect, second ability: Experimental Resistance can take building blocks from your inventory
 * in place of vanilla levels when it saves you.
 */
public final class RubblePayment extends ResistPayingAbility<RubblePayment.Config> {
  public RubblePayment(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, blocksPerLevel(level), 1);
  }

  @Override
  protected boolean covers(PlayerRef player, int level, int levels) {
    int owed = levels * blocksPerLevel(level);
    int held = 0;
    for (int amount : buildingBlocks(player).values()) {
      held += amount;
    }
    return held >= owed;
  }

  @Override
  protected boolean pay(PlayerRef player, int level, int levels) {
    int owed = levels * blocksPerLevel(level);
    for (Map.Entry<Id, Integer> blocks : buildingBlocks(player).entrySet()) {
      if (owed <= 0) {
        break;
      }
      owed -= player.inventory().removeItem(blocks.getKey(), Math.min(owed, blocks.getValue()));
    }
    fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("cobblestone"))),
            16, 0.4D, 0.2D, 0.4D, 0.02D, 0D);
    return owed <= 0;
  }

  /** Full, solid blocks with no block entity in the player's inventory, by type, in inventory order. */
  static Map<Id, Integer> buildingBlocks(PlayerRef player) {
    ItemOps items = AdaptApi.platform().host().items();
    Map<Id, Integer> blocks = new LinkedHashMap<>();
    for (ItemRef item : player.inventory().contents()) {
      if (item == null || item.isEmpty()) {
        continue;
      }
      Id type = item.type();
      if (blocks.containsKey(type)) {
        blocks.merge(type, item.amount(), Integer::sum);
      } else if (items.isBlock(type) && !items.hasBlockEntity(type) && items.blockState(type).isSolid()) {
        blocks.put(type, item.amount());
      }
    }
    return blocks;
  }

  int blocksPerLevel(int level) {
    return Math.max(1, byLevel(getConfig().blocksPerLevelByLevel, level));
  }

  @ConfigDescription("Experimental Resistance can take building blocks from your inventory in place of levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Building blocks taken for each level the save costs, at levels 1, 2 and 3.", impact = "Lower values make block payments cheaper.")
    int[] blocksPerLevelByLevel = {16, 12, 8};
  }
}
