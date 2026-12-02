package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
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

/** Architect leading Excavation, second ability: Wide Eraser takes touching placements with the erased one. */
class WideEraserTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void erasingOneBlockTakesTheTouchingPlacementsUpToTheLevel() {
    rig.learn(AbilitySlot.SECOND, 1, WideEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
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
  void aFilledChestTouchingTheErasedOneStaysWithItsContents() {
    rig.learn(AbilitySlot.SECOND, 3, WideEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef first = rig.place(0, SignatureBench.Y, 3, "chest");
    BlockRef second = rig.place(1, SignatureBench.Y, 3, "chest");
    second.container().setItem(0, FakeItem.of("diamond"));

    rig.bench.breakBlock(first);

    assertThat(second.type()).isEqualTo(Id.minecraft("chest"));
    assertThat(second.container().item(0).type()).isEqualTo(Id.minecraft("diamond"));
  }

  @Test
  void aTouchingDoubleSlabComesBackAsTwoSlabs() {
    rig.learn(AbilitySlot.SECOND, 3, WideEraser.class);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    BlockRef first = rig.place(0, SignatureBench.Y, 3, "stone_slab");
    BlockRef second = rig.place(1, SignatureBench.Y, 3, "stone_slab");
    rig.bench.world.set(second.pos(), FakeBlockState.of("stone_slab").with("type", "double"));

    rig.bench.breakBlock(first);

    assertThat(second.isAir()).isTrue();
    assertThat(rig.bench.count(Id.minecraft("stone_slab"))).isEqualTo(3);
  }

  @Test
  void withoutMasonsEraserOnlyTheOneBlockBreaks() {
    rig.learn(AbilitySlot.SECOND, 3, WideEraser.class);
    BlockRef first = rig.place(0, SignatureBench.Y, 3, "stone");
    BlockRef second = rig.place(1, SignatureBench.Y, 3, "stone");

    rig.bench.breakBlock(first);

    assertThat(second.isAir()).isFalse();
  }
}
