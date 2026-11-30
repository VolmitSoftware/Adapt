package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;

/** Steps the second group's Herbalism ability tests share. */
final class HerbalismG3Tests {
  private HerbalismG3Tests() {
  }

  static void learn(SignatureBench bench, String skill, Id adaptation, int level) {
    bench.profile.getData().getSkillLine(skill).setAdaptation(bench.kit.registry().getAdaptation(adaptation), level);
  }

  static PlayerInteractEvent click(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  /** Eats {@code food} and, as the game would after the event, gives {@code restored} food points. */
  static void eat(SignatureBench bench, String food, int restored) {
    bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft(food), 1), Hand.MAIN_HAND, null));
    bench.player.setFoodLevel(Math.min(20, bench.player.foodLevel() + restored));
    bench.advance(4);
  }
}
