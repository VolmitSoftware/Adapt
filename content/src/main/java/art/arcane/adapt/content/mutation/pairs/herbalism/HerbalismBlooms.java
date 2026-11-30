package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismSporeBloom;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.function.Consumer;

/** Telling when Spore Bloom started a bloom, for the abilities that add to it. */
final class HerbalismBlooms {
  private static final Set<Id> SPORES = Set.of(Id.minecraft("red_mushroom"), Id.minecraft("brown_mushroom"));
  private static final Set<Id> FLOORS = Set.of(Id.minecraft("mycelium"), Id.minecraft("podzol"));

  private HerbalismBlooms() {
  }

  /**
   * When this placement is one Spore Bloom may turn into a bloom, waits a tick and hands {@code then} the bloom's floor
   * block if Spore Bloom took the placement. Call it before Spore Bloom's monitor handler, at a priority under
   * {@code MONITOR}.
   */
  static void whenBloomed(BlockPlaceEvent e, Consumer<BlockRef> then) {
    PlayerRef player = e.player();
    ItemRef item = e.itemInHand();
    BlockRef floor = e.block().relative(0, -1, 0);
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || item.isEmpty() || !SPORES.contains(item.type())
        || !FLOORS.contains(floor.type()) || HerbalismParts.level(HerbalismSporeBloom.ID, player) <= 0) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (e.dispatchCancelled()) {
        then.accept(floor);
      }
    }, 1L);
  }
}
