package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Rift, second ability: Pocket Wand tops up a short wand stack from the ender chest. */
class PocketWandTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aShortStackIsToppedUpFromTheEnderChest() {
    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "stone");
    }
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));
    rig.bench.advance(1);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(3);
    assertThat(rig.bench.player.enderChest().item(0).amount()).isEqualTo(8);
  }

  @Test
  void theHeldStackIsToppedUpOnceAfterThePlacement() {
    rig.learn(AbilitySlot.SECOND, 1, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.bench.player.setSneaking(true);
    for (int x = -1; x <= 1; x++) {
      rig.block(x, SignatureBench.Y, 3, "stone");
    }
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));

    assertThat(hand.amount()).isEqualTo(1);
    hand.setAmount(0);
    rig.bench.advance(1);
    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(2);
    assertThat(rig.bench.player.enderChest().item(0).amount()).isEqualTo(8);
  }

  @Test
  void withoutTheWandReadyNothingIsPulled() {
    rig.learn(AbilitySlot.SECOND, 3, PocketWand.class);
    rig.bench.upgrade("architect", MasterBuilder.class, 3);
    rig.block(0, SignatureBench.Y, 3, "stone");
    FakeItem stored = FakeItem.of("stone");
    stored.setAmount(10);
    rig.bench.player.enderChest().setItem(0, stored);
    FakeItem hand = FakeItem.of("stone");
    rig.bench.player.holding(hand);

    rig.block(0, SignatureBench.Y, 4, "stone");
    rig.bench.adapt.post(new BlockPlaceEvent(rig.bench.player, rig.bench.world.blockAt(0, SignatureBench.Y, 4), FakeBlockState.of("air"),
        rig.bench.world.blockAt(0, SignatureBench.Y, 3), hand, Hand.MAIN_HAND));
    rig.bench.advance(1);

    assertThat(rig.bench.player.inventory().mainHand().amount()).isEqualTo(1);
  }
}
