package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.engine.mutation.tool.MutationTools;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.recipe.RecipeSpec;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

/** What the Architect pair tests share: Grading Stakes in hand and the clicks they take. */
final class Stakes {
  private static final Id ID = Id.adapt("excavation/tool/grading_stakes");

  private Stakes() {
  }

  /** Puts fresh stakes in hotbar slot 0 and a shovel and pickaxe beside them, and holds the stakes. */
  static void hold(SignatureBench bench) {
    RecipeSpec recipe = MutationTools.find(ID).recipes().getFirst();
    bench.player.inventory().setItem(0, ((RecipeSpec.Shapeless) recipe).result().copyWithAmount(1));
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250));
    bench.player.inventory().setItem(2, FakeItem.tool("iron_pickaxe", 250));
    bench.player.inventory().setHeldSlot(0);
  }

  /** Right-clicks {@code block}'s {@code face} with the held stakes and lets the click settle. */
  static PlayerInteractEvent click(SignatureBench bench, BlockRef block, BlockFace face) {
    PlayerInteractEvent event = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), block, face, null, UseResult.DEFAULT, UseResult.DEFAULT));
    bench.advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    return event;
  }

  /** Right-clicks the air with the held stakes. */
  static PlayerInteractEvent air(SignatureBench bench) {
    PlayerInteractEvent event = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    return event;
  }
}
