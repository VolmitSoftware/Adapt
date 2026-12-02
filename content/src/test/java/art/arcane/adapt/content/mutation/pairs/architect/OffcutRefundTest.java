package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Crafting, third ability: Offcut Refund returns your older shapes to the inventory. */
class OffcutRefundTest {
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
  void anOldStairComesBackToTheInventory() {
    OffcutRefund refund = rig.learn(AbilitySlot.THIRD, 1, OffcutRefund.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    refund.getConfig().eraserWindowMillis = -1L;
    BlockRef stair = rig.place(0, SignatureBench.Y, 2, "stone_brick_stairs");

    BlockBreakEvent broken = rig.bench.breakBlock(stair);

    assertThat(broken.dropItems()).isFalse();
    assertThat(rig.bench.count(Id.minecraft("stone_brick_stairs"))).isEqualTo(1);
  }

  @Test
  void anOldDoubleSlabGivesBackBothSlabs() {
    OffcutRefund refund = rig.learn(AbilitySlot.THIRD, 1, OffcutRefund.class);
    refund.getConfig().eraserWindowMillis = -1L;
    BlockRef slab = rig.place(0, SignatureBench.Y, 2, "stone_slab");
    rig.bench.world.set(slab.pos(), FakeBlockState.of("stone_slab").with("type", "double"));
    rig.bench.upgrade("architect", WreckingHand.class, 3);

    BlockBreakEvent broken = rig.bench.breakBlock(slab);

    assertThat(broken.dropItems()).isFalse();
    assertThat(rig.bench.count(Id.minecraft("stone_slab"))).isEqualTo(2);
  }

  @Test
  void withoutMasonsEraserTheBlockDropsAsUsual() {
    OffcutRefund refund = rig.learn(AbilitySlot.THIRD, 3, OffcutRefund.class);
    refund.getConfig().eraserWindowMillis = -1L;
    BlockRef stair = rig.place(0, SignatureBench.Y, 2, "stone_brick_stairs");

    assertThat(rig.bench.breakBlock(stair).dropItems()).isTrue();
  }
}
