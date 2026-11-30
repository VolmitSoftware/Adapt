package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

/** The steps the Herbalism ability tests share: learning a parent, planting crops, clicking and eating. */
final class HerbalismG1Fixtures {
  private HerbalismG1Fixtures() {
  }

  /** Sets the player's level in the ordinary adaptation {@code type} of {@code skill}. */
  static <A extends Adaptation<?>> A parent(SignatureBench bench, String skill, Class<A> type, int level) {
    for (Adaptation<?> adaptation : bench.registry.getSkill(skill).getAdaptations()) {
      if (type.isInstance(adaptation)) {
        bench.profile.getData().getSkillLine(skill).setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No " + type.getSimpleName() + " in " + skill);
  }

  /** A wheat crop at {@code age} on farmland. */
  static BlockRef wheat(SignatureBench bench, int x, int y, int z, int age) {
    bench.world.set(new BlockPos(x, y - 1, z), FakeBlockState.of("farmland"));
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
    return bench.world.blockAt(x, y, z);
  }

  /** A right click on {@code block} with the main hand. */
  static PlayerInteractEvent click(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  /** The player finishes eating one {@code food}. */
  static PlayerItemConsumeEvent eat(SignatureBench bench, String food) {
    return bench.adapt.post(new PlayerItemConsumeEvent(bench.player, new FakeItem(Id.minecraft(food), 1), Hand.MAIN_HAND,
        FakeItem.empty()));
  }
}
