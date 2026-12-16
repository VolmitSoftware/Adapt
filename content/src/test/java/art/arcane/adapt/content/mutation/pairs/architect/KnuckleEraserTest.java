package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Architect leading Unarmed, first ability: Knuckle Eraser punches out your recent blocks. */
class KnuckleEraserTest {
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
  void aSneakingPunchTakesYourBlockBack() {
    rig.learn(AbilitySlot.FIRST, 1, KnuckleEraser.class);
    BlockRef block = rig.place(0, SignatureBench.Y, 2, "stone");
    rig.bench.player.holding(FakeItem.empty());
    rig.bench.player.setSneaking(true);

    rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, block, FakeItem.empty(), false));

    assertThat(block.isAir()).isTrue();
    assertThat(rig.bench.count(Id.minecraft("stone"))).isEqualTo(1);
  }

  @Test
  void aCakeWithSlicesMissingCannotBeReclaimedWhole() {
    rig.learn(AbilitySlot.FIRST, 1, KnuckleEraser.class);
    BlockRef cake = rig.place(0, SignatureBench.Y, 2, "cake");
    rig.bench.world.set(cake.pos(), FakeBlockState.of("cake").with("bites", "6"));
    rig.bench.player.holding(FakeItem.empty());
    rig.bench.player.setSneaking(true);

    rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, cake, FakeItem.empty(), false));

    assertThat(cake.isAir()).isFalse();
    assertThat(rig.bench.count(Id.minecraft("cake"))).isZero();
  }

  @Test
  void aFilledChestIsNotPunchedAway() {
    rig.learn(AbilitySlot.FIRST, 1, KnuckleEraser.class);
    BlockRef chest = rig.place(0, SignatureBench.Y, 2, "chest");
    chest.container().setItem(0, FakeItem.of("diamond"));
    rig.bench.player.holding(FakeItem.empty());
    rig.bench.player.setSneaking(true);

    rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, chest, FakeItem.empty(), false));

    assertThat(chest.type()).isEqualTo(Id.minecraft("chest"));
    assertThat(chest.container().item(0).type()).isEqualTo(Id.minecraft("diamond"));
  }

  @Test
  void clearingBuildsComboChainStacks() {
    rig.learn(AbilitySlot.FIRST, 3, KnuckleEraser.class);
    UnbrokenCombo chain = rig.bench.upgrade("unarmed", UnbrokenCombo.class, 3);
    rig.bench.player.holding(FakeItem.empty());
    rig.bench.player.setSneaking(true);
    for (int x = 0; x < 2; x++) {
      BlockRef block = rig.place(x, SignatureBench.Y, 2, "stone");
      rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, block, FakeItem.empty(), false));
      rig.bench.advance(1);
    }

    assertThat(chain.combo.stacks(rig.bench.player, chain.getComboWindowMillis(3), System.currentTimeMillis())).isEqualTo(1);
  }

  @Test
  void aPlainPunchLeavesTheBlock() {
    rig.learn(AbilitySlot.FIRST, 1, KnuckleEraser.class);
    BlockRef block = rig.place(0, SignatureBench.Y, 2, "stone");
    rig.bench.player.holding(FakeItem.empty());

    rig.bench.adapt.post(new BlockDamageEvent(rig.bench.player, block, FakeItem.empty(), false));

    assertThat(block.isAir()).isFalse();
  }
}
