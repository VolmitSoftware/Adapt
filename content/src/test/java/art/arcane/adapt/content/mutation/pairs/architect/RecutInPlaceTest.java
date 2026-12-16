package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Crafting, second ability: Recut in Place swaps a cut shape where it stands. */
class RecutInPlaceTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aSlabBecomesStairsForOneMoreSlab() {
    rig.learn(AbilitySlot.SECOND, 1, RecutInPlace.class);
    BlockRef slab = rig.block(0, SignatureBench.Y, 2, "stone_brick_slab");
    rig.bench.player.holding(FakeItem.of("stone_bricks"));
    rig.bench.player.inventory().setItem(4, FakeItem.of("stone_brick_slab"));
    rig.bench.player.setSneaking(true);

    punch(slab);

    assertThat(slab.type()).isEqualTo(Id.minecraft("stone_brick_stairs"));
    assertThat(rig.bench.count(Id.minecraft("stone_brick_slab"))).isZero();
  }

  @Test
  void aDoubleSlabAlreadyPaysForBothHalvesOfTheStairs() {
    rig.learn(AbilitySlot.SECOND, 1, RecutInPlace.class);
    BlockRef slab = rig.block(0, SignatureBench.Y, 2, "stone_brick_slab");
    rig.bench.world.set(slab.pos(), FakeBlockState.of("stone_brick_slab").with("type", "double"));
    rig.bench.player.holding(FakeItem.of("stone_bricks"));
    rig.bench.player.setSneaking(true);

    punch(slab);

    assertThat(slab.type()).isEqualTo(Id.minecraft("stone_brick_stairs"));
    assertThat(rig.bench.count(Id.minecraft("stone_brick_slab"))).isZero();
  }

  @Test
  void woodNeedsTheSecondLevel() {
    Shapes.Cut oak = Shapes.of(Id.minecraft("oak_slab"));

    assertThat(RecutInPlace.allowed(oak, 1)).isFalse();
    assertThat(RecutInPlace.allowed(oak, 2)).isTrue();
  }

  private void punch(BlockRef block) {
    rig.bench.adapt.post(new PlayerInteractEvent(rig.bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND,
        rig.bench.player.inventory().mainHand(), block, BlockFace.NORTH, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }
}
