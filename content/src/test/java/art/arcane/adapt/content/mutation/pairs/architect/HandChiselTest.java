package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Unarmed, third ability: Hand Chisel carves your placed stone in place. */
class HandChiselTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "unarmed", SkillUnarmed.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void punchingYourStoneTurnsItIntoBricksAndNoFurtherAtTheFirstLevel() {
    rig.learn(AbilitySlot.THIRD, 1, HandChisel.class);
    BlockRef block = rig.place(0, SignatureBench.Y, 2, "stone");
    rig.bench.player.holding(FakeItem.empty());

    punch(block);
    punch(block);

    assertThat(block.type()).isEqualTo(Id.minecraft("stone_bricks"));
  }

  @Test
  void theTopLevelCarvesDeeper() {
    rig.learn(AbilitySlot.THIRD, 3, HandChisel.class);
    BlockRef block = rig.place(0, SignatureBench.Y, 2, "stone");
    rig.bench.player.holding(FakeItem.empty());

    punch(block);
    punch(block);

    assertThat(block.type()).isEqualTo(Id.minecraft("chiseled_stone_bricks"));
  }

  @Test
  void stoneYouDidNotPlaceStays() {
    rig.learn(AbilitySlot.THIRD, 3, HandChisel.class);
    BlockRef block = rig.block(0, SignatureBench.Y, 2, "stone");
    rig.bench.player.holding(FakeItem.empty());

    punch(block);

    assertThat(block.type()).isEqualTo(Id.minecraft("stone"));
  }

  private void punch(BlockRef block) {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        FakeItem.empty(), block, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
