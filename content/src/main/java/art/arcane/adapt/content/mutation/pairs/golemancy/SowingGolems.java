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
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.LinkedHashMap;
import java.util.Map;

/** Golemancy leading Herbalism, second ability: Harvester golems plant empty farmland near their work with seeds from home. */
public final class SowingGolems extends PairAbility<SowingGolems.Config> {
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Map<Id, Id> CROPS = seeds();
  private static final int SOW_TICKS = 6;

  public SowingGolems(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wheat_seeds"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().tilesByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(GolemTaskDoneEvent e) {
    if (Golems.runs(e.golem(), GolemCoreType.HARVESTER) && getActiveLevel(e.owner()) > 0) {
      BlockRef worked = GolemWork.target(e.golem(), e.task());
      if (worked != null) {
        fire(e.owner(), null, worked.center(), false, e.golem());
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    InventoryRef chest = golem == null ? null : Golems.homeChest(golem);
    WorldRef world = golem == null ? null : golem.entity().world();
    if (chest == null || world == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    int left = byLevel(getConfig().tilesByLevel, use.level());
    int r = getConfig().reach;
    int planted = 0;
    int cx = use.center().blockX();
    int cy = use.center().blockY();
    int cz = use.center().blockZ();
    for (int dy = -1; dy <= 1 && planted < left; dy++) {
      for (int dx = -r; dx <= r && planted < left; dx++) {
        for (int dz = -r; dz <= r && planted < left; dz++) {
          BlockRef soil = world.blockAt(cx + dx, cy + dy, cz + dz);
          if (!FARMLAND.equals(soil.type())) {
            continue;
          }
          BlockRef above = world.blockAt(soil.x(), soil.y() + 1, soil.z());
          if (above.isAir() && canBlockPlace(owner, above.location()) && plant(golem.entity(), chest, above, planted)) {
            planted++;
          }
        }
      }
    }
    return planted > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  /**
   * Takes a seed from the chest and plants it; where clients draw golem layers the golem plants it seed in hand,
   * {@code order} work beats after the first.
   */
  private static boolean plant(MobRef golem, InventoryRef chest, BlockRef spot, int order) {
    for (Map.Entry<Id, Id> seed : CROPS.entrySet()) {
      if (chest.removeItem(seed.getKey(), 1) != 1) {
        continue;
      }
      if (!GolemHands.available()) {
        spot.setType(seed.getValue(), true);
        return true;
      }
      ItemRef held = AdaptApi.platform().host().items().create(seed.getKey());
      Runnable sow = () -> {
        golem.lookAt(spot.center());
        GolemHands.hold(golem, held, SOW_TICKS);
        if (spot.isAir()) {
          spot.setType(seed.getValue(), true);
        } else {
          chest.addItem(held);
        }
      };
      if (!AdaptApi.scheduler().runEntity(golem, sow, (long) order * SOW_TICKS, () -> chest.addItem(held))) {
        chest.addItem(held);
      }
      return true;
    }
    return false;
  }

  private static Map<Id, Id> seeds() {
    Map<Id, Id> crops = new LinkedHashMap<>();
    crops.put(Id.minecraft("wheat_seeds"), Id.minecraft("wheat"));
    crops.put(Id.minecraft("carrot"), Id.minecraft("carrots"));
    crops.put(Id.minecraft("potato"), Id.minecraft("potatoes"));
    crops.put(Id.minecraft("beetroot_seeds"), Id.minecraft("beetroots"));
    return crops;
  }

  @ConfigDescription("Harvester golems plant empty farmland near their work with seeds from their home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most farmland tiles planted after each task at levels 1, 2 and 3.", impact = "Higher values replant fields faster.")
    int[] tilesByLevel = {8, 12, 16};
    @ConfigDoc(value = "Blocks around the worked crop searched for empty farmland.", impact = "Higher values plant wider areas.")
    int reach = 4;
  }
}
