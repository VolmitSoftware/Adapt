package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

/** Steps the Herbalism ability tests share. */
final class HerbalismG4Tests {
  private HerbalismG4Tests() {
  }

  static void learn(SignatureBench bench, String skill, Id adaptation, int level) {
    bench.profile.getData().getSkillLine(skill).setAdaptation(bench.kit.registry().getAdaptation(adaptation), level);
  }

  static PlayerInteractEvent click(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  /** A composter beside the player, sneaking with an empty hand, ready for a Compost Cascade click. */
  static BlockRef composter(SignatureBench bench, int level) {
    bench.world.set(new BlockPos(2, SignatureBench.Y, 0), FakeBlockState.of("composter").with("level", Integer.toString(level)));
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("stick"), 1));
    return bench.world.blockAt(2, SignatureBench.Y, 0);
  }
}
