package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthPulses;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/** Grow from the selected row outwards. Only changed crops count against the budget. */
public final class CropGrowth {
  private CropGrowth() {
  }

  public static int spread(PairAbility<?> ability, PlayerRef player, Loc origin, int radius, int limit, int stages) {
    WorldRef world = origin.world();
    if (world == null || stages <= 0 || limit <= 0 || radius < 0 || !player.location().sameWorld(origin)) {
      return 0;
    }
    int reach = Math.min(radius, 16);
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().ownsArea(origin, reach, reach)) {
      return 0;
    }
    int grown = 0;
    for (int ring = 0; ring <= reach; ring++) {
      for (int dx = -ring; dx <= ring; dx++) {
        int stride = Math.abs(dx) == ring ? 1 : ring * 2;
        for (int dz = -ring; dz <= ring; dz += stride) {
          int x = origin.blockX() + dx;
          int z = origin.blockZ() + dz;
          if (!world.isChunkLoaded(x >> 4, z >> 4)) {
            continue;
          }
          for (int dy = -1; dy <= 1; dy++) {
            BlockRef crop = world.blockAt(x, origin.blockY() + dy, z);
            if (grow(ability, player, crop, stages)) {
              if (++grown == limit) {
                return grown;
              }
              break;
            }
          }
        }
      }
    }
    return grown;
  }

  public static boolean grow(PairAbility<?> ability, PlayerRef player, BlockRef crop, int stages) {
    if (stages <= 0 || !HerbalismGrowables.isCrop(crop.type())) {
      return false;
    }
    BlockStateRef state = crop.state();
    int age = state.age();
    if (age < 0 || age >= state.maxAge() || !HerbalismGrowthPulses.mayGrow(ability, player, crop)) {
      return false;
    }
    int next = age + Math.min(stages, state.maxAge() - age);
    crop.setState(state.with("age", Integer.toString(next)), true);
    XpProvenance.recordBonemeal(crop);
    return true;
  }

  /** A wild kill away from a farm can feed the next field the player visits. */
  public static final class Reserve {
    private final Map<UUID, Integer> stored;

    public Reserve(Map<UUID, Integer> stored) {
      this.stored = stored;
    }

    public void save(PlayerRef player, int limit) {
      if (limit > 0) {
        stored.merge(player.uuid(), 1, (Integer count, Integer added) -> Math.min(limit, count + added));
      }
    }

    public void spend(PlayerInteractEvent event, BooleanSupplier grow) {
      PlayerRef player = event.player();
      if (event.action() != InteractAction.RIGHT_CLICK_BLOCK || event.hand() != Hand.MAIN_HAND || event.isUseDenied()
          || !player.isSneaking() || event.clickedBlock() == null || !HerbalismGrowables.isCrop(event.clickedBlock().type())) {
        return;
      }
      UUID id = player.uuid();
      if (stored.containsKey(id) && grow.getAsBoolean()) {
        stored.computeIfPresent(id, (UUID key, Integer count) -> count > 1 ? count - 1 : null);
        event.setCancelled(true);
      }
    }
  }
}
