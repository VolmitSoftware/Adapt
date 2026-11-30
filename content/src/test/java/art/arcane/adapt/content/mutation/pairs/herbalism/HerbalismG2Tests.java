package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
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
final class HerbalismG2Tests {
  /** A crop whose fake drop is its own seed, so Harvest &amp; Replant replants it at age 0. */
  static final String CROP = "nether_wart";

  private HerbalismG2Tests() {
  }

  static void learn(SignatureBench bench, String skill, Id adaptation, int level) {
    bench.profile.getData().getSkillLine(skill).setAdaptation(bench.kit.registry().getAdaptation(adaptation), level);
  }

  /** Learns Harvest Moon, which stands in for Harvest &amp; Replant on a mutated Herbalism, and holds a hoe. */
  static void learnReplant(SignatureBench bench) {
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
  }

  static BlockRef crop(SignatureBench bench, int x, int z, int age) {
    bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("soul_sand"));
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of(CROP).with("age", Integer.toString(age)));
    return bench.world.blockAt(x, SignatureBench.Y, z);
  }

  static PlayerInteractEvent click(SignatureBench bench, BlockRef block) {
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
