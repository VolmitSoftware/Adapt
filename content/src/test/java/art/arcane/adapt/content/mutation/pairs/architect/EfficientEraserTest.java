package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Enchanting, third ability: Efficient Eraser erases touching placements with Efficiency. */
class EfficientEraserTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "enchanting", SkillEnchanting.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void anEfficiencyToolTakesTheTouchingPlacements() {
    rig.learn(AbilitySlot.THIRD, 1, EfficientEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    rig.bench.player.holding(FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 1));
    BlockRef first = rig.place(0, SignatureBench.Y, 3, "stone");
    BlockRef second = rig.place(1, SignatureBench.Y, 3, "stone");
    BlockRef third = rig.place(2, SignatureBench.Y, 3, "stone");
    BlockRef fourth = rig.place(3, SignatureBench.Y, 3, "stone");

    rig.bench.breakBlock(first);

    assertThat(second.isAir()).isTrue();
    assertThat(third.isAir()).isTrue();
    assertThat(fourth.isAir()).isFalse();
  }

  @Test
  void aPlainToolErasesOneBlock() {
    rig.learn(AbilitySlot.THIRD, 1, EfficientEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    rig.bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    BlockRef first = rig.place(0, SignatureBench.Y, 3, "stone");
    BlockRef second = rig.place(1, SignatureBench.Y, 3, "stone");

    rig.bench.breakBlock(first);

    assertThat(second.isAir()).isFalse();
  }
}
