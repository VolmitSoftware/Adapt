package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.Tool;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, second ability: Row Sowing plants seeds along a chalk guide. */
class RowSowingTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillArchitect.class));
    for (int x = 2; x <= 40; x++) {
      bench.world.set(new BlockPos(x, 60, 3), FakeBlockState.of("farmland"));
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakSowingPlantsSixteenTilesAlongTheGuideAtTheFirstLevel() {
    learn(1);
    assertThat(bench.handler("herbalism", "architect", AbilitySlot.SECOND, RowSowing.class)).isNotNull();

    sow();

    assertThat(planted()).isEqualTo(16);
    assertThat(bench.count(Id.minecraft("wheat_seeds"))).isEqualTo(64 - 16);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelSowsTheWholeGuide() {
    learn(3);

    sow();

    assertThat(planted()).isEqualTo(39);
  }

  @Test
  void withoutAGuideNothingIsSown() {
    bench.ability("herbalism", "architect", AbilitySlot.SECOND, 3);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    bench.player.holding(new FakeItem(Id.minecraft("wheat_seeds"), 64));

    sow();

    assertThat(planted()).isZero();
  }

  /** Learns the pair and drafts a guide as a player does: clicked on top of the row, one block above the soil. */
  private void learn(int level) {
    bench.ability("herbalism", "architect", AbilitySlot.SECOND, level);
    bench.upgrade("herbalism", Wildgrowth.class, 1);
    ItemRef wand = ChalkWandItem.create(Tool.STRAIGHTEDGE);
    ChalkWandItem.writePlan(wand, new Plan(bench.world.uid(), List.of(new Point(2, 61, 3), new Point(40, 61, 3)), Plane.XZ));
    bench.player.inventory().setItem(2, wand);
    bench.player.holding(new FakeItem(Id.minecraft("wheat_seeds"), 64));
  }

  private void sow() {
    bench.player.setSneaking(true);
    BlockRef clicked = bench.world.blockAt(2, 60, 3);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), clicked, BlockFace.UP, clicked.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private int planted() {
    int planted = 0;
    for (int x = 2; x <= 40; x++) {
      planted += bench.world.blockAt(x, 61, 3).type().equals(WHEAT) ? 1 : 0;
    }
    return planted;
  }
}
