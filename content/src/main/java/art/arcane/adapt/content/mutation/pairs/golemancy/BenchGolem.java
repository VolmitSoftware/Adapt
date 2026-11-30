package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.GolemTaskDoneEvent;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Golemancy leading Crafting, first ability: a Sorter golem working beside a crafting table compacts its home chest as
 * Compactor does: full stacks of a supported item become blocks.
 */
public final class BenchGolem extends PairAbility<BenchGolem.Config> {
  private static final Id CRAFTING_TABLE = Id.minecraft("crafting_table");
  private static final Map<Id, Id> COMPACTS = compacts();

  public BenchGolem(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stonecutter"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().stacksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (Golems.runs(e.golem(), GolemCoreType.SORTER) && getActiveLevel(e.owner()) > 0) {
      fire(e.owner(), null, e.at(), false, e.golem());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    InventoryRef chest = golem == null ? null : Golems.homeChest(golem);
    if (chest == null || !besideTable(golem.entity().location())) {
      return Outcome.MISSED;
    }
    int left = byLevel(getConfig().stacksByLevel, use.level());
    int compacted = 0;
    for (Map.Entry<Id, Id> compact : COMPACTS.entrySet()) {
      while (compacted < left && chest.contains(compact.getKey(), 64)) {
        chest.removeItem(compact.getKey(), 63);
        chest.addItem(AdaptApi.platform().host().items().create(compact.getValue(), 7));
        compacted++;
      }
    }
    return compacted > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private boolean besideTable(Loc at) {
    WorldRef world = at.world();
    int r = getConfig().tableReach;
    for (int dy = -1; dy <= 1; dy++) {
      for (int dx = -r; dx <= r; dx++) {
        for (int dz = -r; dz <= r; dz++) {
          if (world != null && CRAFTING_TABLE.equals(world.blockAt(at.blockX() + dx, at.blockY() + dy, at.blockZ() + dz).type())) {
            return true;
          }
        }
      }
    }
    return false;
  }

  private static Map<Id, Id> compacts() {
    Map<Id, Id> compacts = new LinkedHashMap<>();
    for (String[] pair : new String[][]{{"iron_ingot", "iron_block"}, {"gold_ingot", "gold_block"}, {"copper_ingot", "copper_block"},
        {"diamond", "diamond_block"}, {"emerald", "emerald_block"}, {"lapis_lazuli", "lapis_block"}, {"redstone", "redstone_block"},
        {"coal", "coal_block"}, {"wheat", "hay_block"}, {"raw_iron", "raw_iron_block"}, {"raw_gold", "raw_gold_block"},
        {"raw_copper", "raw_copper_block"}, {"iron_nugget", "iron_ingot"}, {"gold_nugget", "gold_ingot"}, {"slime_ball", "slime_block"},
        {"bone_meal", "bone_block"}, {"dried_kelp", "dried_kelp_block"}}) {
      compacts.put(Id.minecraft(pair[0]), Id.minecraft(pair[1]));
    }
    return compacts;
  }

  @ConfigDescription("Sorter golems beside a crafting table compact full stacks in their home chest into blocks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most stacks compacted after each job at levels 1, 2 and 3.", impact = "Higher values compact faster.")
    int[] stacksByLevel = {1, 2, 4};
    @ConfigDoc(value = "Blocks from the golem a crafting table may stand.", impact = "Higher values accept tables farther away.")
    int tableReach = 3;
  }
}
